package com.zxl.zxlaiagent.artifact;

import com.zxl.zxlaiagent.security.*;
import com.zxl.zxlaiagent.security.execution.OperationBoundary;
import org.junit.jupiter.api.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;
import static org.junit.jupiter.api.Assertions.*;

class ControlledArtifactPgTest {
 SecurityDatabase db;AuthorizationService auth;ControlledArtifactService service;ActorRef actor,other,cross;UUID run,anotherRun;
 final OperationBoundary live=OperationBoundary.unrestricted();
 @BeforeEach void setup(){
  String url=System.getenv("LESSON12_DB_URL");if(!allowedTestDatabase(url,"true".equals(System.getenv("GITHUB_ACTIONS"))))throw new IllegalStateException("Dedicated artifact test database required");
  db=SecurityDatabase.fromEnvironment();auth=new AuthorizationService(db);actor=actor("artifact-"+UUID.randomUUID(),null);other=actor(null,actor.tenantId());cross=actor(null,null);run=UUID.randomUUID();anotherRun=UUID.randomUUID();auth.registerResource(actor,new ResourceRef("run",run.toString()));auth.registerResource(actor,new ResourceRef("run",anotherRun.toString()));service=new ControlledArtifactService(db,auth);
 }
 static boolean allowedTestDatabase(String url,boolean githubActions){return url!=null&&(url.matches("jdbc:postgresql://[^/]+/lesson18_artifacts(?:\\?.*)?")||githubActions&&url.matches("jdbc:postgresql://(?:127\\.0\\.0\\.1|localhost):5432/enterprise_ci(?:\\?.*)?"));}
 ActorRef actor(String id,String tenant){String subject=id==null?"artifact-"+UUID.randomUUID():id;String t=tenant==null?"artifact-"+UUID.randomUUID():tenant;String session=UUID.randomUUID().toString();db.tx(c->{
  try(var s=SecurityDatabase.statement(c,"INSERT INTO tenant(tenant_id) VALUES (?) ON CONFLICT DO NOTHING",t)){s.executeUpdate();}
  try(var s=SecurityDatabase.statement(c,"INSERT INTO subject(subject_id,login_name,password_hash) VALUES (?,?,'unusable-test-password')",subject,subject)){s.executeUpdate();}
  try(var s=SecurityDatabase.statement(c,"INSERT INTO membership(tenant_id,subject_id,role) VALUES (?,?,'employee')",t,subject)){s.executeUpdate();}
  try(var s=SecurityDatabase.statement(c,"INSERT INTO authorization_epoch(tenant_id,subject_id) VALUES (?,?)",t,subject)){s.executeUpdate();}
  try(var s=SecurityDatabase.statement(c,"INSERT INTO auth_session(session_id,credential_hash,subject_id,tenant_id,expires_at,csrf_hash) VALUES (?,?,?, ?,clock_timestamp()+interval '1 hour',?)",session,UUID.randomUUID().toString().replace("-","")+UUID.randomUUID().toString().replace("-",""),subject,t,"a".repeat(64))){s.executeUpdate();}return null;});return new ActorRef(subject,t,session,1);}
 @AfterEach void cleanup(){if(db!=null)try{db.tx(c->{try{for(ActorRef a:Arrays.asList(actor,other,cross)){if(a==null)continue;try(var s=SecurityDatabase.statement(c,"DELETE FROM controlled_artifact_execution WHERE tenant_id=?",a.tenantId())){s.executeUpdate();}try(var s=SecurityDatabase.statement(c,"DELETE FROM tenant WHERE tenant_id=?",a.tenantId())){s.executeUpdate();}try(var s=SecurityDatabase.statement(c,"DELETE FROM subject WHERE subject_id=?",a.subjectId())){s.executeUpdate();}}return null;}catch(java.sql.SQLException failure){throw new IllegalStateException("ARTIFACT_FIXTURE_CLEANUP_SQLSTATE_"+failure.getSQLState());}});}finally{db.close();}}
 byte[] text(String value){return value.getBytes(StandardCharsets.UTF_8);}
 @Test void ownContentSurvivesNewRepositoryAndCrossRunCannotReadOrExecute(){
  var input=service.createInput(actor,run,text("甲😀原文"),live);assertEquals(ControlledArtifact.Purpose.INPUT,input.purpose());assertArrayEquals(text("甲😀原文"),new ControlledArtifactService(db,auth).read(actor,run,input.id()).content());
  assertThrows(RuntimeException.class,()->service.read(actor,anotherRun,input.id()));assertThrows(RuntimeException.class,()->service.beginExecution(actor,anotherRun,input.id(),live));
  for(var stranger:List.of(other,cross)){assertThrows(SecurityFailure.class,()->service.read(stranger,run,input.id()));}
  assertEquals(0,count("controlled_artifact_execution"));assertTrue(db.<Boolean>tx(c->{try(var s=SecurityDatabase.statement(c,"SELECT count(*) FROM authorization_audit WHERE resource_id=? AND NOT allowed",input.id().toString());var r=s.executeQuery()){r.next();return r.getInt(1)>0;}}));
 }
 @Test void ownershipAndPayloadRollbackTogetherButDecisionAuditCommits(){
  db.tx(c->{try(var s=c.createStatement()){s.execute("ALTER TABLE controlled_artifact ADD CONSTRAINT artifact_fixture_failure CHECK (content IS NULL OR content <> decode('70726976617465','hex'))");}return null;});
  try{
  assertThrows(IllegalStateException.class,()->service.createInput(actor,run,text("private"),live));assertEquals(0,count("controlled_artifact"));assertEquals(0,db.<Integer>tx(c->{try(var s=SecurityDatabase.statement(c,"SELECT count(*) FROM resource_owner WHERE resource_type='artifact' AND tenant_id=?",actor.tenantId());var r=s.executeQuery()){r.next();return r.getInt(1);}}));
  assertTrue(db.<Boolean>tx(c->{try(var s=SecurityDatabase.statement(c,"SELECT count(*) FROM authorization_audit WHERE tenant_id=? AND action='artifact.create'",actor.tenantId());var r=s.executeQuery()){r.next();return r.getInt(1)>0;}}));
  }finally{db.tx(c->{try(var s=c.createStatement()){s.execute("ALTER TABLE controlled_artifact DROP CONSTRAINT artifact_fixture_failure");}return null;});}
 }
 @Test void duplicateCompletionHasOneOutputAndConflictingReplayRejected()throws Exception{
  var in=service.createInput(actor,run,text("source"),live);var admission=service.beginExecution(actor,run,in.id(),live);assertTrue(admission.created());assertFalse(service.beginExecution(actor,run,in.id(),live).created());
  var pool=Executors.newFixedThreadPool(2);try{var jobs=new ArrayList<Future<ControlledArtifact>>();for(int i=0;i<2;i++)jobs.add(pool.submit(()->service.complete(actor,run,admission.execution().id(),admission.execution().inputSha256(),text("result"),ControlledArtifactService.CleanupStatus.CONFIRMED,live)));assertEquals(jobs.get(0).get(8,TimeUnit.SECONDS).id(),jobs.get(1).get(8,TimeUnit.SECONDS).id());}finally{pool.shutdownNow();}
  assertEquals(2,count("controlled_artifact"));assertThrows(RuntimeException.class,()->service.complete(actor,run,admission.execution().id(),admission.execution().inputSha256(),text("different"),ControlledArtifactService.CleanupStatus.CONFIRMED,live));
 }
 @Test void cleanupUnconfirmedAndCancelledExecutionsCannotPublishLater(){
  for(boolean cancel:List.of(false,true)){
   var in=service.createInput(actor,run,text("source"),live);var ex=service.beginExecution(actor,run,in.id(),live).execution();
   if(cancel)service.failExecution(actor,run,ex.id(),ControlledArtifactService.Failure.CANCELLED,ControlledArtifactService.CleanupStatus.CONFIRMED);
   else assertThrows(RuntimeException.class,()->service.complete(actor,run,ex.id(),ex.inputSha256(),text("secret"),ControlledArtifactService.CleanupStatus.UNCONFIRMED,live));
   assertThrows(RuntimeException.class,()->service.complete(actor,run,ex.id(),ex.inputSha256(),text("late"),ControlledArtifactService.CleanupStatus.CONFIRMED,live));assertNotEquals("RUNNING",service.execution(actor,run,ex.id()).status());
  }assertEquals(2,count("controlled_artifact"));
 }
 @Test void explicitCleanupRetryCanConfirmRemovalWithoutChangingOriginalFailure(){
  var in=service.createInput(actor,run,text("source"),live);var ex=service.beginExecution(actor,run,in.id(),live).execution();
  assertThrows(RuntimeException.class,()->service.complete(actor,run,ex.id(),ex.inputSha256(),text("blocked"),ControlledArtifactService.CleanupStatus.UNCONFIRMED,live));
  var failed=service.failExecution(actor,run,ex.id(),ControlledArtifactService.Failure.WORKER_FAILED,ControlledArtifactService.CleanupStatus.CONFIRMED);
  assertEquals("FAILED",failed.status());assertEquals("CLEANUP_REQUIRED",failed.failureCode());assertEquals(ControlledArtifactService.CleanupStatus.CONFIRMED,failed.cleanupStatus());assertNull(failed.resultId());
  assertThrows(RuntimeException.class,()->service.complete(actor,run,ex.id(),ex.inputSha256(),text("late"),ControlledArtifactService.CleanupStatus.CONFIRMED,live));assertEquals(1,count("controlled_artifact"));
 }
 @Test void revokedSessionCannotSaveOrReadAndCancelledBoundaryCannotSave(){
  var in=service.createInput(actor,run,text("source"),live);var ex=service.beginExecution(actor,run,in.id(),live).execution();OperationBoundary cancelled=new OperationBoundary(){public void check(Phase p){throw new CancellationException();}public <T>T start(Phase p,Supplier<T> op){check(p);return op.get();}};
  assertThrows(CancellationException.class,()->service.complete(actor,run,ex.id(),ex.inputSha256(),text("late"),ControlledArtifactService.CleanupStatus.CONFIRMED,cancelled));new AuthenticationService(db).revoke(actor);assertThrows(SecurityFailure.class,()->service.complete(actor,run,ex.id(),ex.inputSha256(),text("revoked"),ControlledArtifactService.CleanupStatus.CONFIRMED,live));assertThrows(SecurityFailure.class,()->service.read(actor,run,in.id()));assertEquals(1,count("controlled_artifact"));
 }
 @Test void ttlDeletionHashAndPurposeAreRechecked(){
  var in=service.createInput(actor,run,text("source"),live);var ex=service.beginExecution(actor,run,in.id(),live).execution();assertThrows(RuntimeException.class,()->service.complete(actor,run,ex.id(),"0".repeat(64),text("wrong"),ControlledArtifactService.CleanupStatus.CONFIRMED,live));
  var out=service.complete(actor,run,ex.id(),ex.inputSha256(),text("ok"),ControlledArtifactService.CleanupStatus.CONFIRMED,live);assertThrows(RuntimeException.class,()->service.beginExecution(actor,run,out.id(),live));service.delete(actor,run,out.id());assertThrows(RuntimeException.class,()->service.read(actor,run,out.id()));
  db.tx(c->{try(var s=SecurityDatabase.statement(c,"UPDATE controlled_artifact SET expires_at=clock_timestamp()-interval '1 second' WHERE artifact_id=?",in.id())){s.executeUpdate();}return null;});assertThrows(RuntimeException.class,()->service.read(actor,run,in.id()));
 }
 @Test void concurrentQuotaIsAtomicAcrossSubjectAndTenant()throws Exception{
  service=new ControlledArtifactService(db,auth,new ControlledArtifactService.Policy(8192,8192,8,8,Duration.ofMinutes(15)));
  var otherRun=UUID.randomUUID();auth.registerResource(other,new ResourceRef("run",otherRun.toString()));var pool=Executors.newFixedThreadPool(2);try{var start=new CountDownLatch(1);var a=pool.submit(()->{start.await();return attempt(actor,run);});var b=pool.submit(()->{start.await();return attempt(other,otherRun);});start.countDown();assertEquals(1,(a.get(8,TimeUnit.SECONDS)?1:0)+(b.get(8,TimeUnit.SECONDS)?1:0));}finally{pool.shutdownNow();}assertEquals(1,count("controlled_artifact"));
 }
 @Test void subjectQuotaAlsoSerializesSameOwnerDifferentRuns()throws Exception{
  service=new ControlledArtifactService(db,auth,new ControlledArtifactService.Policy(8192,16384,8,8,Duration.ofMinutes(15)));var pool=Executors.newFixedThreadPool(2);
  try{var a=pool.submit(()->attempt(actor,run));var b=pool.submit(()->attempt(actor,anotherRun));assertEquals(1,(a.get(8,TimeUnit.SECONDS)?1:0)+(b.get(8,TimeUnit.SECONDS)?1:0));}finally{pool.shutdownNow();}assertEquals(1,count("controlled_artifact"));
 }
 @Test void localAdmissionEnclosesDatabaseCommitAndRejectsPgBoundary(){
  var observed=new java.util.concurrent.atomic.AtomicBoolean();
  OperationBoundary local=new OperationBoundary(){public void check(Phase p){}public <T>T start(Phase p,Supplier<T> work){T value=work.get();assertEquals(1,count("controlled_artifact"));observed.set(true);return value;}};
  service.createInput(actor,run,text("committed"),local);assertTrue(observed.get());
  assertThrows(IllegalArgumentException.class,()->service.createInput(actor,run,text("nested"),new com.zxl.zxlaiagent.security.execution.ActorBoundary(auth,actor,List.of(new AuthorizationService.Permission("run.writeOwn",new ResourceRef("run",run.toString()))),run.toString())));
 }
 @Test void oneConnectionPoolDoesNotNestAuthorizationAndFreshConnectionReadsPersistedBytes(){
  ControlledArtifact saved;
  try(var pooled=SecurityDatabase.pooled(System.getenv("LESSON12_DB_URL"),System.getenv("LESSON12_DB_USER"),System.getenv("LESSON12_DB_PASSWORD"),1,250)){
   saved=new ControlledArtifactService(pooled,new AuthorizationService(pooled)).createInput(actor,run,text("durable bytes"),live);
  }
  try(var reopened=SecurityDatabase.fromEnvironment()){
   assertArrayEquals(text("durable bytes"),new ControlledArtifactService(reopened,new AuthorizationService(reopened)).read(actor,run,saved.id()).content());
  }
 }
 @Test void boundedExpiryPurgeReclaimsQuotaWithoutMakingOldExecutionReusable(){
  service=new ControlledArtifactService(db,auth,new ControlledArtifactService.Policy(8192,8192,2,2,Duration.ofMinutes(15)));
  var expired=service.createInput(actor,run,text("expired"),live);var ex=service.beginExecution(actor,run,expired.id(),live).execution();var kept=service.createInput(actor,run,text("keep"),live);
  assertThrows(IllegalStateException.class,()->service.createInput(actor,run,text("full"),live));
  db.tx(c->{try(var s=SecurityDatabase.statement(c,"UPDATE controlled_artifact SET expires_at=clock_timestamp()-interval '1 second' WHERE artifact_id=?",expired.id())){s.executeUpdate();}return null;});
  assertEquals(0,service.purgeExpired(actor,run)); // Running, unknown cleanup retains capacity.
  service.failExecution(actor,run,ex.id(),ControlledArtifactService.Failure.WORKER_FAILED,ControlledArtifactService.CleanupStatus.UNCONFIRMED);
  assertEquals(0,service.purgeExpired(actor,run));assertThrows(IllegalStateException.class,()->service.createInput(actor,run,text("still full"),live));
  service.failExecution(actor,run,ex.id(),ControlledArtifactService.Failure.WORKER_FAILED,ControlledArtifactService.CleanupStatus.CONFIRMED);
  assertEquals(1,service.purgeExpired(actor,run));assertArrayEquals(text("keep"),service.read(actor,run,kept.id()).content());service.createInput(actor,run,text("new"),live);
  assertThrows(RuntimeException.class,()->service.complete(actor,run,ex.id(),ex.inputSha256(),text("old"),ControlledArtifactService.CleanupStatus.CONFIRMED,live));assertEquals(2,count("controlled_artifact"));
 }
 @Test void unexpiredResultProtectsItsExpiredInputAndReferenceUntilBothExpire(){
  var in=service.createInput(actor,run,text("input"),live);var ex=service.beginExecution(actor,run,in.id(),live).execution();var out=service.complete(actor,run,ex.id(),ex.inputSha256(),text("output"),ControlledArtifactService.CleanupStatus.CONFIRMED,live);
  db.tx(c->{try(var s=SecurityDatabase.statement(c,"UPDATE controlled_artifact SET expires_at=clock_timestamp()-interval '1 second' WHERE artifact_id=?",in.id())){s.executeUpdate();}return null;});
  assertEquals(0,service.purgeExpired(actor,run));assertArrayEquals(text("output"),service.read(actor,run,out.id()).content());
  db.tx(c->{try(var s=SecurityDatabase.statement(c,"UPDATE controlled_artifact SET expires_at=clock_timestamp()-interval '1 second' WHERE artifact_id=?",out.id())){s.executeUpdate();}return null;});
  assertEquals(2,service.purgeExpired(actor,run));assertEquals(0,count("controlled_artifact"));assertEquals(0,count("controlled_artifact_execution"));
 }
 @Test void databaseByteLimitAndReadDigestAreBothEnforced(){
  var in=service.createInput(actor,run,text("source"),live);
  assertThrows(RuntimeException.class,()->db.tx(c->{try(var s=SecurityDatabase.statement(c,"UPDATE controlled_artifact SET size_bytes=8193,content=? WHERE artifact_id=?",new byte[8193],in.id())){s.executeUpdate();}return null;}));
  assertArrayEquals(text("source"),service.read(actor,run,in.id()).content());
  db.tx(c->{try(var s=SecurityDatabase.statement(c,"UPDATE controlled_artifact SET content=? WHERE artifact_id=?",text("tamper"),in.id())){s.executeUpdate();}return null;});
  assertThrows(SecurityFailure.class,()->service.read(actor,run,in.id()));assertThrows(SecurityFailure.class,()->service.beginExecution(actor,run,in.id(),live));assertEquals(0,count("controlled_artifact_execution"));
 }
 @Test void revokedCapturedAdmissionMayOnlyCloseNeutrallyAndConfirmActualCleanup(){
  var in=service.createInput(actor,run,text("private input"),live);var admission=service.beginExecution(actor,run,in.id(),live);var ex=admission.execution();new AuthenticationService(db).revoke(actor);
  assertThrows(SecurityFailure.class,()->service.failExecution(actor,run,ex.id(),ControlledArtifactService.Failure.CANCELLED,ControlledArtifactService.CleanupStatus.UNCONFIRMED));
  var closed=service.neutralFailureAfterAdmission(actor,run,admission,ControlledArtifactService.Failure.CANCELLED,ControlledArtifactService.CleanupStatus.UNCONFIRMED);
  assertEquals("CANCELLED",closed.status());assertEquals("CANCELLED",closed.failureCode());assertEquals(ControlledArtifactService.CleanupStatus.UNCONFIRMED,closed.cleanupStatus());assertNull(closed.resultId());
  var cleaned=service.neutralFailureAfterAdmission(actor,run,admission,ControlledArtifactService.Failure.WORKER_FAILED,ControlledArtifactService.CleanupStatus.CONFIRMED);assertEquals("CANCELLED",cleaned.failureCode());assertEquals(ControlledArtifactService.CleanupStatus.CONFIRMED,cleaned.cleanupStatus());
  assertThrows(SecurityFailure.class,()->service.read(actor,run,in.id()));assertEquals(1,count("controlled_artifact"));
 }
 @Test void neutralRecoveryRejectsReplaysAndOtherOwnerAndNeverDemotesSuccess(){
  var in=service.createInput(actor,run,text("input"),live);var admission=service.beginExecution(actor,run,in.id(),live);var ex=admission.execution();
  assertThrows(IllegalArgumentException.class,()->service.neutralFailureAfterAdmission(actor,run,new ControlledArtifactService.ExecutionAdmission(ex,false),ControlledArtifactService.Failure.CANCELLED,ControlledArtifactService.CleanupStatus.UNCONFIRMED));
  assertThrows(SecurityFailure.class,()->service.neutralFailureAfterAdmission(other,run,admission,ControlledArtifactService.Failure.CANCELLED,ControlledArtifactService.CleanupStatus.UNCONFIRMED));
  assertThrows(IllegalArgumentException.class,()->service.neutralFailureAfterAdmission(actor,anotherRun,admission,ControlledArtifactService.Failure.CANCELLED,ControlledArtifactService.CleanupStatus.UNCONFIRMED));
  var saved=service.complete(actor,run,ex.id(),ex.inputSha256(),text("output"),ControlledArtifactService.CleanupStatus.CONFIRMED,live);new AuthenticationService(db).revoke(actor);
  assertThrows(IllegalStateException.class,()->service.neutralFailureAfterAdmission(actor,run,admission,ControlledArtifactService.Failure.CANCELLED,ControlledArtifactService.CleanupStatus.UNCONFIRMED));assertEquals(2,count("controlled_artifact"));
  assertEquals(saved.id(),db.tx(c->{try(var s=SecurityDatabase.statement(c,"SELECT result_id FROM controlled_artifact_execution WHERE execution_id=?",ex.id());var r=s.executeQuery()){r.next();return r.getObject(1,UUID.class);}}));
 }
 boolean attempt(ActorRef a,UUID r){try{service.createInput(a,r,text("x".repeat(8192)),live);return true;}catch(IllegalStateException quota){assertEquals("ARTIFACT_QUOTA",quota.getMessage());return false;}}
 int count(String table){return db.tx(c->{try(var s=SecurityDatabase.statement(c,"SELECT count(*) FROM "+table+" WHERE tenant_id=?",actor.tenantId());var r=s.executeQuery()){r.next();return r.getInt(1);}});}
}
