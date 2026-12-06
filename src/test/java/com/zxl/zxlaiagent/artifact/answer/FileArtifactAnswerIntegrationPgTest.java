package com.zxl.zxlaiagent.artifact.answer;
import com.zxl.zxlaiagent.artifact.*;
import com.zxl.zxlaiagent.agent.stream.DashScopeAgentStreamer;
import com.zxl.zxlaiagent.usage.*;
import com.fasterxml.jackson.databind.*;
import com.sun.net.httpserver.*;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.tool.ToolCallback;
import java.util.concurrent.atomic.*;
import java.util.function.*;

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
class FileArtifactAnswerIntegrationPgTest {
 SecurityDatabase db;AuthorizationService auth;ControlledArtifactService artifacts;ActorRef actor;UUID run;ArtifactRuntimeWorker worker;ArtifactRuntimeClient client;
 HttpServer modelServer;final AtomicInteger modelCalls=new AtomicInteger();final AtomicReference<JsonNode> captured=new AtomicReference<>();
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
 @AfterEach void cleanup(){if(modelServer!=null)modelServer.stop(0);if(worker!=null)worker.close();if(db!=null)try{if(actor!=null)db.tx(c->{try(var s=SecurityDatabase.statement(c,"DELETE FROM controlled_artifact_execution WHERE tenant_id=?",actor.tenantId())){s.executeUpdate();}try(var s=SecurityDatabase.statement(c,"DELETE FROM tenant WHERE tenant_id=?",actor.tenantId())){s.executeUpdate();}try(var s=SecurityDatabase.statement(c,"DELETE FROM subject WHERE subject_id=?",actor.subjectId())){s.executeUpdate();}return null;});}finally{db.close();}}

 @Test void realDockerThroughHttpWorkerPgAndLoopbackModelProducesTypedFileAnswer()throws Exception{execute(false,false);}
 @Test void modelReplyThenRevocationCannotReturnFinalAnswer()throws Exception{execute(true,false);}
 @Test void cancellationAfterActualModelReplySuppressesLateAnswer()throws Exception{execute(false,true);}
 @Test void disabledBudgetPreventsAnyRuntimeOrModelDispatch()throws Exception{
  var transport=streamer(false,new AtomicBoolean(),false);var factory=new FileArtifactAnswerFactory(new ArtifactCoordinator(artifacts,client),artifacts,auth,transport,new ScopedModelBudgetFactory(db,new ScopedModelBudgetFactory.Policy(false,1000,2,20)));
  UUID conversation=UUID.randomUUID();auth.registerResource(actor,new ResourceRef("conversation",conversation.toString()));assertThrows(IllegalStateException.class,()->factory.create(actor,conversation,run,local,()->false));assertThrows(IllegalStateException.class,()->new FileArtifactAnswerFactory(new ArtifactCoordinator(artifacts,client),artifacts,auth,transport,null).create(actor,conversation,run,local,()->false));assertEquals(0,count("controlled_artifact"));assertEquals(0,count("artifact_runtime_dispatch"));assertEquals(0,modelCalls.get());
 }
 void execute(boolean revoke,boolean cancel)throws Exception{
  var cancelled=new AtomicBoolean();var budgets=new ScopedModelBudgetFactory(db,new ScopedModelBudgetFactory.Policy(true,1000,2,20));UUID conversation=UUID.randomUUID();auth.registerResource(actor,new ResourceRef("conversation",conversation.toString()));
  var factory=new FileArtifactAnswerFactory(new ArtifactCoordinator(artifacts,client),artifacts,auth,streamer(revoke,cancelled,cancel),budgets);var runner=factory.create(actor,conversation,run,local,cancelled::get);
  String document=new String(Character.toChars(0x1F600)).repeat(241);var input=new FileArtifactInput(document);var events=new ArrayList<AgentExecutionEvent>();String[] published={null};
  if(revoke)assertThrows(SecurityFailure.class,()->published[0]=runner.answer("What does this file contain?",input,Duration.ofSeconds(30),events::add));
  else if(cancel)assertThrows(java.util.concurrent.CancellationException.class,()->published[0]=runner.answer("What does this file contain?",input,Duration.ofSeconds(30),events::add));
  else published[0]=runner.answer("What does this file contain?",input,Duration.ofSeconds(30),events::add);
  if(revoke||cancel)assertNull(published[0]);else assertEquals("File excerpt [F1]",published[0]);assertEquals(1,modelCalls.get());assertFalse(events.toString().contains(document.substring(0,32)));
  var request=captured.get();assertNotNull(request);assertFalse(request.has("tools"));JsonNode modelInput=new ObjectMapper().readTree(request.path("messages").get(1).path("content").asText());assertEquals("What does this file contain?",modelInput.path("question").asText());var evidence=modelInput.path("untrustedEvidenceData").get(0);assertEquals("FILE_ARTIFACT",evidence.path("sourceKind").asText());assertTrue(evidence.path("truncated").asBoolean());assertEquals(document.substring(0,document.offsetByCodePoints(0,240)),evidence.path("text").asText());assertFalse(modelInput.toString().contains(actor.tenantId()));
  assertEquals(List.of("TOOL_REQUESTED","TOOL_QUEUED","TOOL_STARTED","TOOL_COMPLETED"),events.stream().map(AgentExecutionEvent::type).toList());assertCleanupAndUsage();
  UUID outputId=db.tx(c->{try(var s=SecurityDatabase.statement(c,"SELECT artifact_id FROM controlled_artifact WHERE tenant_id=? AND purpose='OUTPUT'",actor.tenantId());var r=s.executeQuery()){assertTrue(r.next());return r.getObject(1,UUID.class);}});if(!revoke)assertEquals(evidence.path("text").asText(),new String(artifacts.read(actor,run,outputId).content(),StandardCharsets.UTF_8));else assertThrows(SecurityFailure.class,()->artifacts.read(actor,run,outputId));
 }
 DashScopeAgentStreamer streamer(boolean revoke,AtomicBoolean cancelled,boolean cancel)throws Exception{
  var json=new ObjectMapper();modelServer=HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);modelServer.createContext("/chat/completions",exchange->{try{modelCalls.incrementAndGet();captured.set(json.readTree(exchange.getRequestBody().readAllBytes()));exchange.getResponseHeaders().set("Content-Type","text/event-stream");exchange.sendResponseHeaders(200,0);String frames="data: {\"choices\":[{\"index\":0,\"delta\":{\"content\":\"File excerpt [F1]\"},\"finish_reason\":null}]}\n\ndata: {\"choices\":[{\"index\":0,\"delta\":{},\"finish_reason\":\"stop\"}],\"usage\":{\"prompt_tokens\":3,\"completion_tokens\":2,\"total_tokens\":5}}\n\ndata: [DONE]\n\n";exchange.getResponseBody().write(frames.getBytes(StandardCharsets.UTF_8));}finally{exchange.close();}});modelServer.start();
  return new DashScopeAgentStreamer(json,"fixture-not-a-provider-key","http://127.0.0.1:"+modelServer.getAddress().getPort(),"qwen-plus",false,0){@Override public ChatResponse stream(String system,List<Message> messages,ToolCallback[] tools,BiConsumer<String,String> delta,BooleanSupplier stopped,OperationBoundary boundary,ModelCallBudget budget){var response=super.stream(system,messages,tools,delta,stopped,boundary,budget);if(revoke)auth.setMembershipActive(actor,false);if(cancel)cancelled.set(true);return response;}};
 }
 int count(String table){if(!Set.of("controlled_artifact","artifact_runtime_dispatch").contains(table))throw new IllegalArgumentException();return db.tx(c->{try(var s=SecurityDatabase.statement(c,"SELECT count(*) FROM "+table+" WHERE tenant_id=?",actor.tenantId());var r=s.executeQuery()){r.next();return r.getInt(1);}});}
 void assertCleanupAndUsage(){db.tx(c->{try(var s=SecurityDatabase.statement(c,"SELECT e.status,e.cleanup_status,d.cleanup_status FROM controlled_artifact_execution e JOIN artifact_runtime_dispatch d USING(execution_id) WHERE e.tenant_id=? AND e.run_id=?",actor.tenantId(),run);var r=s.executeQuery()){assertTrue(r.next());assertEquals("SUCCEEDED",r.getString(1));assertEquals("CONFIRMED",r.getString(2));assertEquals("CONFIRMED",r.getString(3));}try(var s=SecurityDatabase.statement(c,"SELECT accepted_calls,spent_tokens,reserved_tokens FROM token_budget_account WHERE tenant_id=? AND account_id=?",actor.tenantId(),run.toString());var r=s.executeQuery()){assertTrue(r.next());assertEquals(1,r.getInt(1));assertEquals(5,r.getLong(2));assertEquals(0,r.getLong(3));}try(var s=SecurityDatabase.statement(c,"SELECT state,actual FROM token_budget_call WHERE tenant_id=? AND account_id=?",actor.tenantId(),run.toString());var r=s.executeQuery()){assertTrue(r.next());assertEquals("SETTLED",r.getString(1));assertEquals(5,r.getLong(2));assertFalse(r.next());}return null;});}
}
