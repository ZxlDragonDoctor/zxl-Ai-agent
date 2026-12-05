package com.zxl.zxlaiagent.artifact;

import com.zxl.zxlaiagent.artifact.client.*;
import com.zxl.zxlaiagent.artifact.runtime.*;
import com.zxl.zxlaiagent.agent.model.AgentExecutionEvent;
import com.zxl.zxlaiagent.security.*;
import com.zxl.zxlaiagent.security.execution.OperationBoundary;
import org.junit.jupiter.api.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Opt-in real Docker + loopback worker + dedicated PostgreSQL; no synthetic Docker substitutes. */
class ArtifactExcerptIntegrationPgTest {
 SecurityDatabase db;AuthorizationService auth;ControlledArtifactService artifacts;ActorRef actor;UUID run;ArtifactRuntimeWorker worker;ArtifactRuntimeClient client;
 final OperationBoundary local=OperationBoundary.unrestricted();
 @BeforeEach void setup()throws Exception{
  if(!"true".equals(System.getenv("LESSON18_REAL_DOCKER_TEST")))throw new IllegalStateException("Explicit real Docker integration environment required; no skip or fallback");
  String url=System.getenv("LESSON12_DB_URL");boolean ci="true".equals(System.getenv("GITHUB_ACTIONS"));
  if(url==null||!(url.matches("jdbc:postgresql://127\\.0\\.0\\.1:15497/lesson18_artifacts(?:\\?.*)?")||ci&&url.matches("jdbc:postgresql://(?:127\\.0\\.0\\.1|localhost):5432/enterprise_ci(?:\\?.*)?")))throw new IllegalStateException("Dedicated artifact integration DB required");
  String control=System.getenv("LESSON18_RUNTIME_DB");if(control==null||!Path.of(control).isAbsolute())throw new IllegalStateException("Explicit isolated runtime database required");
  db=SecurityDatabase.fromEnvironment();auth=new AuthorizationService(db);artifacts=new ControlledArtifactService(db,auth);String id="excerpt-it-"+UUID.randomUUID(),session=UUID.randomUUID().toString();actor=new ActorRef(id,id,session,1);run=UUID.randomUUID();
  db.tx(c->{for(String sql:List.of("INSERT INTO tenant(tenant_id) VALUES (?)","INSERT INTO subject(subject_id,login_name,password_hash) VALUES (?,?,'unusable-fixture-password')","INSERT INTO membership(tenant_id,subject_id,role) VALUES (?,?,'employee')","INSERT INTO authorization_epoch(tenant_id,subject_id) VALUES (?,?)")){try(var s=sql.contains("VALUES (?,?")?SecurityDatabase.statement(c,sql,id,id):SecurityDatabase.statement(c,sql,id)){s.executeUpdate();}}try(var s=SecurityDatabase.statement(c,"INSERT INTO auth_session(session_id,credential_hash,subject_id,tenant_id,expires_at,csrf_hash) VALUES (?,?,?,?,clock_timestamp()+interval '1 hour',?)",session,ArtifactRuntimeProtocol.sha(session.getBytes(StandardCharsets.UTF_8)),id,id,"a".repeat(64))){s.executeUpdate();}return null;});
  auth.registerResource(actor,new ResourceRef("run",run.toString()));byte[] random=new byte[48];new SecureRandom().nextBytes(random);String token=Base64.getUrlEncoder().withoutPadding().encodeToString(random);
  var tickets=new ServiceCallAuthorizer(db,auth);var directory=Path.of(Objects.requireNonNull(System.getenv("LESSON18_RUNTIME_DIRECTORY"))).toAbsolutePath();
  var supervisor=new ArtifactProcessSupervisor(directory,System.getenv().getOrDefault("AGENT_ARTIFACT_PYTHON","python"));worker=new ArtifactRuntimeWorker(new ArtifactRuntimeAuthority(db,auth,tickets,artifacts),supervisor,token);int port=worker.start(0);client=new ArtifactRuntimeClient(URI.create("http://127.0.0.1:"+port),token,tickets);
  assertFalse(ArtifactProcessSupervisor.childEnvironment(System.getenv()).containsKey("LESSON12_DB_PASSWORD"));
 }
 @AfterEach void cleanup(){if(worker!=null)worker.close();if(db!=null)try{if(actor!=null)db.tx(c->{try(var s=SecurityDatabase.statement(c,"DELETE FROM controlled_artifact_execution WHERE tenant_id=?",actor.tenantId())){s.executeUpdate();}try(var s=SecurityDatabase.statement(c,"DELETE FROM tenant WHERE tenant_id=?",actor.tenantId())){s.executeUpdate();}try(var s=SecurityDatabase.statement(c,"DELETE FROM subject WHERE subject_id=?",actor.subjectId())){s.executeUpdate();}return null;});}finally{db.close();}}
 @Test void realDockerExcerptIsSavedReadDeletedAndRevocationStillDeniesRead(){
  String text="真实Docker😀".repeat(40);var events=new ArrayList<AgentExecutionEvent>();var result=new ArtifactCoordinator(artifacts,client).execute(actor,run,text.getBytes(StandardCharsets.UTF_8),Duration.ofSeconds(30),local,()->false,events::add);
  assertEquals(ArtifactCoordinator.Status.SUCCEEDED,result.status(),result.code());assertNotNull(result.output());assertEquals("OUTPUT",result.output().purpose());
  String expected=text.substring(0,text.offsetByCodePoints(0,240));assertEquals(expected,new String(artifacts.read(actor,run,result.output().artifactId()).content(),StandardCharsets.UTF_8));
  assertEquals(List.of("TOOL_REQUESTED","TOOL_QUEUED","TOOL_STARTED","TOOL_COMPLETED"),events.stream().map(AgentExecutionEvent::type).toList());assertFalse(events.toString().contains("真实Docker"));assertCleanupConfirmed();
  artifacts.delete(actor,run,result.input().artifactId());assertThrows(SecurityFailure.class,()->artifacts.read(actor,run,result.input().artifactId()));new AuthenticationService(db).revoke(actor);assertThrows(SecurityFailure.class,()->artifacts.read(actor,run,result.output().artifactId()));
 }
 @Test void revocationAtActualDispatchProducesNoOutputAndRetainsConfirmedCleanup(){
  var events=new ArrayList<AgentExecutionEvent>();
  var result=new ArtifactCoordinator(artifacts,client).execute(actor,run,"真实拒绝摘录".getBytes(StandardCharsets.UTF_8),Duration.ofSeconds(30),local,()->false,event->{events.add(event);if("TOOL_STARTED".equals(event.type()))auth.setMembershipActive(actor,false);});
  assertEquals(ArtifactCoordinator.Status.FAILED,result.status());assertNull(result.output());
  assertFalse(events.stream().anyMatch(e->"TOOL_COMPLETED".equals(e.type())));
  assertEquals(0,db.<Integer>tx(c->{try(var s=SecurityDatabase.statement(c,"SELECT count(*) FROM controlled_artifact WHERE tenant_id=? AND purpose='OUTPUT'",actor.tenantId());var r=s.executeQuery()){r.next();return r.getInt(1);}}));
  assertCleanupConfirmed();
 }
 void assertCleanupConfirmed(){db.tx(c->{try(var s=SecurityDatabase.statement(c,"SELECT e.status,e.cleanup_status,d.cleanup_status FROM controlled_artifact_execution e JOIN artifact_runtime_dispatch d USING(execution_id) WHERE e.tenant_id=? AND e.run_id=?",actor.tenantId(),run);var r=s.executeQuery()){assertTrue(r.next());assertNotEquals("RUNNING",r.getString(1));assertEquals("CONFIRMED",r.getString(2));assertEquals("CONFIRMED",r.getString(3));assertFalse(r.next());}return null;});}
}
