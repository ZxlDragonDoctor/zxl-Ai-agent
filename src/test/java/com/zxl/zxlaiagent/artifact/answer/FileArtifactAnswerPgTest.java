package com.zxl.zxlaiagent.artifact.answer;
import com.zxl.zxlaiagent.artifact.runtime.ArtifactRuntimeAuthority;
import com.zxl.zxlaiagent.artifact.runtime.ArtifactRuntimeProtocol;
import com.zxl.zxlaiagent.artifact.client.*;
import com.zxl.zxlaiagent.agent.stream.DashScopeAgentStreamer;
import com.zxl.zxlaiagent.usage.*;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.*;
import java.time.*;
import java.util.function.Consumer;
import static org.mockito.Mockito.*;
import com.zxl.zxlaiagent.artifact.*;
import com.zxl.zxlaiagent.security.*;
import com.zxl.zxlaiagent.security.execution.OperationBoundary;
import org.junit.jupiter.api.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.jupiter.api.Assertions.*;

/** Explicit dedicated PostgreSQL check. No Docker or model access. */
class FileArtifactAnswerPgTest {
 SecurityDatabase db;AuthorizationService auth;ServiceCallAuthorizer tickets;ControlledArtifactService artifacts;ArtifactRuntimeAuthority runtime;ActorRef actor;UUID run;
 @BeforeEach void setup(){
  String url=System.getenv("LESSON12_DB_URL");if(!allowedTestDatabase(url,"true".equals(System.getenv("GITHUB_ACTIONS"))))throw new IllegalStateException("Dedicated artifact test database required");
  db=SecurityDatabase.fromEnvironment();auth=new AuthorizationService(db);tickets=new ServiceCallAuthorizer(db,auth);artifacts=new ControlledArtifactService(db,auth);runtime=new ArtifactRuntimeAuthority(db,auth,tickets,artifacts);String id="runtime-"+UUID.randomUUID(),session=UUID.randomUUID().toString();actor=new ActorRef(id,id,session,1);run=UUID.randomUUID();
  db.tx(c->{try(var s=SecurityDatabase.statement(c,"INSERT INTO tenant(tenant_id) VALUES (?)",id)){s.executeUpdate();}try(var s=SecurityDatabase.statement(c,"INSERT INTO subject(subject_id,login_name,password_hash) VALUES (?,?,'unusable-test-password')",id,id)){s.executeUpdate();}try(var s=SecurityDatabase.statement(c,"INSERT INTO membership(tenant_id,subject_id,role) VALUES (?,?,'employee')",id,id)){s.executeUpdate();}try(var s=SecurityDatabase.statement(c,"INSERT INTO authorization_epoch(tenant_id,subject_id) VALUES (?,?)",id,id)){s.executeUpdate();}try(var s=SecurityDatabase.statement(c,"INSERT INTO auth_session(session_id,credential_hash,subject_id,tenant_id,expires_at,csrf_hash) VALUES (?,?,?,?,clock_timestamp()+interval '1 hour',?)",session,ArtifactRuntimeProtocol.sha(UUID.randomUUID().toString().getBytes(StandardCharsets.UTF_8)),id,id,"a".repeat(64))){s.executeUpdate();}return null;});auth.registerResource(actor,new ResourceRef("run",run.toString()));
 }
 static boolean allowedTestDatabase(String url,boolean githubActions){return url!=null&&(url.matches("jdbc:postgresql://[^/]+/lesson18_artifacts(?:\\?.*)?")||githubActions&&url.matches("jdbc:postgresql://(?:127\\.0\\.0\\.1|localhost):5432/enterprise_ci(?:\\?.*)?"));}
 @AfterEach void cleanup(){if(db!=null){if(actor!=null)db.tx(c->{try(var s=SecurityDatabase.statement(c,"DELETE FROM tenant WHERE tenant_id=?",actor.tenantId())){s.executeUpdate();}try(var s=SecurityDatabase.statement(c,"DELETE FROM subject WHERE subject_id=?",actor.subjectId())){s.executeUpdate();}return null;});db.close();}}

 @Test void realOwnerBudgetAndArtifactTransactionsCompleteWithoutNestedAuthorityReads(){execute(false);}
 @Test void revocationAfterModelRejectsFinalAuthorizedRead(){execute(true);}
 void execute(boolean revoke){
  ArtifactGateway gateway=mock(ArtifactGateway.class);
  when(gateway.execute(any(),any(),any(),any(),any())).thenAnswer(call->{ArtifactGateway.Work work=call.getArgument(1);Consumer<ArtifactGateway.Stage> stages=call.getArgument(4);stages.accept(ArtifactGateway.Stage.QUEUED);stages.accept(ArtifactGateway.Stage.DISPATCHED);return new ArtifactGateway.Reply("policy",false,true);});
  var streamer=mock(DashScopeAgentStreamer.class);var budgets=new ScopedModelBudgetFactory(db,new ScopedModelBudgetFactory.Policy(true,1000,2,20));
  when(streamer.stream(anyString(),anyList(),any(ToolCallback[].class),any(),any(),any(),any(ModelCallBudget.class))).thenAnswer(call->{ModelCallBudget budget=call.getArgument(6);var reservation=budget.reserve();reservation.dispatch();reservation.finish(5L);if(revoke)auth.setMembershipActive(actor,false);return new ChatResponse(List.of(new Generation(new AssistantMessage("Pending [F1]"))));});
  UUID conversation=UUID.randomUUID();auth.registerResource(actor,new ResourceRef("conversation",conversation.toString()));
  var factory=new FileArtifactAnswerFactory(new ArtifactCoordinator(artifacts,gateway),artifacts,auth,streamer,budgets);var runner=factory.create(actor,conversation,run,OperationBoundary.unrestricted(),()->false);
  if(revoke)assertThrows(SecurityFailure.class,()->runner.answer("question",new FileArtifactInput("policy"),Duration.ofSeconds(5),event->{}));
  else assertEquals("Pending [F1]",runner.answer("question",new FileArtifactInput("policy"),Duration.ofSeconds(5),event->{}));
  assertEquals(2,(int)db.tx(c->{try(var statement=SecurityDatabase.statement(c,"SELECT count(*) FROM controlled_artifact WHERE tenant_id=? AND run_id=?",actor.tenantId(),run);var rows=statement.executeQuery()){rows.next();return rows.getInt(1);}}));
 }
}
