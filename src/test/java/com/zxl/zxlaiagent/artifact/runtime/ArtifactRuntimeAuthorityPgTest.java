package com.zxl.zxlaiagent.artifact.runtime;
import com.zxl.zxlaiagent.artifact.*;
import com.zxl.zxlaiagent.security.*;
import com.zxl.zxlaiagent.security.execution.OperationBoundary;
import org.junit.jupiter.api.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.jupiter.api.Assertions.*;

/** Explicit dedicated PostgreSQL check. No Docker or model access. */
class ArtifactRuntimeAuthorityPgTest {
 SecurityDatabase db;AuthorizationService auth;ServiceCallAuthorizer tickets;ControlledArtifactService artifacts;ArtifactRuntimeAuthority runtime;ActorRef actor;UUID run;
 @BeforeEach void setup(){
  String url=System.getenv("LESSON12_DB_URL");if(!allowedTestDatabase(url,"true".equals(System.getenv("GITHUB_ACTIONS"))))throw new IllegalStateException("Dedicated artifact test database required");
  db=SecurityDatabase.fromEnvironment();auth=new AuthorizationService(db);tickets=new ServiceCallAuthorizer(db,auth);artifacts=new ControlledArtifactService(db,auth);runtime=new ArtifactRuntimeAuthority(db,auth,tickets,artifacts);String id="runtime-"+UUID.randomUUID(),session=UUID.randomUUID().toString();actor=new ActorRef(id,id,session,1);run=UUID.randomUUID();
  db.tx(c->{try(var s=SecurityDatabase.statement(c,"INSERT INTO tenant(tenant_id) VALUES (?)",id)){s.executeUpdate();}try(var s=SecurityDatabase.statement(c,"INSERT INTO subject(subject_id,login_name,password_hash) VALUES (?,?,'unusable-test-password')",id,id)){s.executeUpdate();}try(var s=SecurityDatabase.statement(c,"INSERT INTO membership(tenant_id,subject_id,role) VALUES (?,?,'employee')",id,id)){s.executeUpdate();}try(var s=SecurityDatabase.statement(c,"INSERT INTO authorization_epoch(tenant_id,subject_id) VALUES (?,?)",id,id)){s.executeUpdate();}try(var s=SecurityDatabase.statement(c,"INSERT INTO auth_session(session_id,credential_hash,subject_id,tenant_id,expires_at,csrf_hash) VALUES (?,?,?,?,clock_timestamp()+interval '1 hour',?)",session,ArtifactRuntimeProtocol.sha(UUID.randomUUID().toString().getBytes(StandardCharsets.UTF_8)),id,id,"a".repeat(64))){s.executeUpdate();}return null;});auth.registerResource(actor,new ResourceRef("run",run.toString()));
 }
 static boolean allowedTestDatabase(String url,boolean githubActions){return url!=null&&(url.matches("jdbc:postgresql://[^/]+/lesson18_artifacts(?:\\?.*)?")||githubActions&&url.matches("jdbc:postgresql://(?:127\\.0\\.0\\.1|localhost):5432/enterprise_ci(?:\\?.*)?"));}
 @AfterEach void cleanup(){if(db!=null){if(actor!=null)db.tx(c->{try(var s=SecurityDatabase.statement(c,"DELETE FROM tenant WHERE tenant_id=?",actor.tenantId())){s.executeUpdate();}try(var s=SecurityDatabase.statement(c,"DELETE FROM subject WHERE subject_id=?",actor.subjectId())){s.executeUpdate();}return null;});db.close();}}
 ArtifactRuntimeProtocol.Request request(){var input=artifacts.createInput(actor,run,"runtime fixture 😀".getBytes(StandardCharsets.UTF_8),OperationBoundary.unrestricted());var execution=artifacts.beginExecution(actor,run,input.id(),OperationBoundary.unrestricted()).execution();return new ArtifactRuntimeProtocol.Request(execution.id(),run,input.id(),input.sha256(),"s".repeat(43),1000);}
 String ticket(ArtifactRuntimeProtocol.Request request,UUID resource)throws Exception{return tickets.issue(actor,"artifact-runtime","artifact.executeOwn",new ResourceRef("artifact",resource.toString()),ServiceCallAuthorizer.requestHash("POST",ArtifactRuntimeProtocol.PATH,ArtifactRuntimeProtocol.JSON.writeValueAsBytes(request)));}
 @Test void durableOnceClaimSurvivesNewWorkerAndNewTicketAndCleanupIsOnlyMonotonicFact()throws Exception{
  var request=request();byte[] body=ArtifactRuntimeProtocol.JSON.writeValueAsBytes(request);var admitted=runtime.admit(ticket(request,request.inputId()),body,request);assertEquals(actor,admitted.actor());assertTrue(admitted.input().length>0);
  var restarted=new ArtifactRuntimeAuthority(db,auth,tickets,artifacts);assertThrows(SecurityFailure.class,()->restarted.admit(ticket(request,request.inputId()),body,request));assertEquals("UNKNOWN",cleanupStatus(request));runtime.confirmCleanup(request);assertEquals("CONFIRMED",cleanupStatus(request));runtime.confirmCleanup(request);assertEquals("RUNNING",artifacts.execution(actor,run,request.executionId()).status());
 }
 @Test void revokeAfterActualQueuePreventsGoButCleanupMayBeConfirmedWithoutActor()throws Exception{
  var request=request();runtime.admit(ticket(request,request.inputId()),ArtifactRuntimeProtocol.JSON.writeValueAsBytes(request),request);auth.setMembershipActive(actor,false);var started=new AtomicBoolean();assertThrows(SecurityFailure.class,()->runtime.dispatch(actor,request,()->started.set(true)));assertFalse(started.get());runtime.confirmCleanup(request);assertEquals("CONFIRMED",cleanupStatus(request));assertThrows(SecurityFailure.class,()->runtime.checkPublish(actor,request));
 }
 @Test void ticketResourceCannotBeSwappedEvenWhenBothArtifactsAreOwned()throws Exception{
  var request=request();var another=artifacts.createInput(actor,run,"other".getBytes(StandardCharsets.UTF_8),OperationBoundary.unrestricted());assertThrows(SecurityFailure.class,()->runtime.admit(ticket(request,another.id()),ArtifactRuntimeProtocol.JSON.writeValueAsBytes(request),request));assertEquals(0,countClaims(request));
 }
 @Test void mismatchedRunOrShaNeverClaims()throws Exception{
  var request=request();var wrong=new ArtifactRuntimeProtocol.Request(request.executionId(),request.runId(),request.inputId(),"0".repeat(64),request.cancelSecret(),1000);assertThrows(SecurityFailure.class,()->runtime.admit(ticket(wrong,wrong.inputId()),ArtifactRuntimeProtocol.JSON.writeValueAsBytes(wrong),wrong));assertEquals(0,countClaims(request));
 }
 @Test void expiredInputCannotBePurgedWhileTrustedDispatchCleanupIsUnknown()throws Exception{
  var request=request();runtime.admit(ticket(request,request.inputId()),ArtifactRuntimeProtocol.JSON.writeValueAsBytes(request),request);
  artifacts.failExecution(actor,run,request.executionId(),ControlledArtifactService.Failure.WORKER_FAILED,ControlledArtifactService.CleanupStatus.CONFIRMED);
  db.tx(c->{try(var s=SecurityDatabase.statement(c,"UPDATE controlled_artifact SET expires_at=clock_timestamp()-interval '1 second' WHERE artifact_id=?",request.inputId())){s.executeUpdate();}return null;});
  assertEquals(0,artifacts.purgeExpired(actor,run));assertEquals("UNKNOWN",cleanupStatus(request));
  runtime.confirmCleanup(request);assertEquals(1,artifacts.purgeExpired(actor,run));
 }
 String cleanupStatus(ArtifactRuntimeProtocol.Request request){return db.tx(c->{try(var s=SecurityDatabase.statement(c,"SELECT cleanup_status FROM artifact_runtime_dispatch WHERE execution_id=?",request.executionId());var r=s.executeQuery()){assertTrue(r.next());return r.getString(1);}});}
 int countClaims(ArtifactRuntimeProtocol.Request request){return db.tx(c->{try(var s=SecurityDatabase.statement(c,"SELECT count(*) FROM artifact_runtime_dispatch WHERE execution_id=?",request.executionId());var r=s.executeQuery()){r.next();return r.getInt(1);}});}
 @Test void mainFailureThenWorkerCleanupReconcilesAfterRevocationWithoutPublishing()throws Exception{
  var r=request();runtime.admit(ticket(r,r.inputId()),ArtifactRuntimeProtocol.JSON.writeValueAsBytes(r),r);artifacts.failExecution(actor,run,r.executionId(),ControlledArtifactService.Failure.CANCELLED,ControlledArtifactService.CleanupStatus.UNCONFIRMED);auth.setMembershipActive(actor,false);runtime.confirmCleanup(r);assertTerminal(r,"CANCELLED","CANCELLED","CONFIRMED",null);assertEquals("CONFIRMED",cleanupStatus(r));assertThrows(SecurityFailure.class,()->artifacts.read(actor,run,r.inputId()));
 }
 @Test void workerCleanupBeforeMainFailureCannotBeDowngraded()throws Exception{
  var r=request();runtime.admit(ticket(r,r.inputId()),ArtifactRuntimeProtocol.JSON.writeValueAsBytes(r),r);runtime.confirmCleanup(r);artifacts.failExecution(actor,run,r.executionId(),ControlledArtifactService.Failure.TIMED_OUT,ControlledArtifactService.CleanupStatus.UNCONFIRMED);assertTerminal(r,"FAILED","TIMED_OUT","CONFIRMED",null);
 }
 @Test void noClaimWrongShaAndMismatchedPersistentOwnerCannotAdvanceCleanup()throws Exception{
  var r=request();runtime.confirmCleanup(r);assertTerminal(r,"RUNNING",null,"UNCONFIRMED",null);runtime.admit(ticket(r,r.inputId()),ArtifactRuntimeProtocol.JSON.writeValueAsBytes(r),r);
  runtime.confirmCleanup(new ArtifactRuntimeProtocol.Request(r.executionId(),r.runId(),r.inputId(),"0".repeat(64),r.cancelSecret(),1000));assertEquals("UNKNOWN",cleanupStatus(r));assertTerminal(r,"RUNNING",null,"UNCONFIRMED",null);
  db.tx(c->{try(var s=SecurityDatabase.statement(c,"UPDATE artifact_runtime_dispatch SET subject_id='synthetic-wrong-owner' WHERE execution_id=?",r.executionId())){s.executeUpdate();}return null;});runtime.confirmCleanup(r);assertEquals("UNKNOWN",cleanupStatus(r));assertTerminal(r,"RUNNING",null,"UNCONFIRMED",null);
 }
 @Test void cleanupConfirmationCannotChangeExistingSuccessfulResult()throws Exception{
  var r=request();runtime.admit(ticket(r,r.inputId()),ArtifactRuntimeProtocol.JSON.writeValueAsBytes(r),r);var saved=artifacts.complete(actor,run,r.executionId(),r.inputSha256(),"saved result".getBytes(StandardCharsets.UTF_8),ControlledArtifactService.CleanupStatus.CONFIRMED,OperationBoundary.unrestricted());runtime.confirmCleanup(r);runtime.confirmCleanup(r);assertTerminal(r,"SUCCEEDED",null,"CONFIRMED",saved.id());assertEquals("saved result",new String(artifacts.read(actor,run,saved.id()).content(),StandardCharsets.UTF_8));
 }
 void assertTerminal(ArtifactRuntimeProtocol.Request request,String status,String failure,String cleanup,UUID result){db.tx(c->{try(var s=SecurityDatabase.statement(c,"SELECT status,failure_code,cleanup_status,result_id FROM controlled_artifact_execution WHERE execution_id=?",request.executionId());var rows=s.executeQuery()){assertTrue(rows.next());assertEquals(status,rows.getString(1));assertEquals(failure,rows.getString(2));assertEquals(cleanup,rows.getString(3));assertEquals(result,rows.getObject(4,UUID.class));}try(var s=SecurityDatabase.statement(c,"SELECT count(*) FROM controlled_artifact WHERE run_id=? AND purpose='OUTPUT'",request.runId());var rows=s.executeQuery()){rows.next();assertEquals(result==null?0:1,rows.getInt(1));}return null;});}
}
