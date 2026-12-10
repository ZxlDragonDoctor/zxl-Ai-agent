package com.zxl.zxlaiagent.knowledge.mcp;
import com.fasterxml.jackson.databind.*;
import com.zxl.zxlaiagent.security.*;
import com.zxl.zxlaiagent.knowledge.gateway.ScopedKnowledgeClient;
import com.zxl.zxlaiagent.knowledge.scoped.FormalKnowledgeWorker;
import com.zxl.zxlaiagent.research.*;
import com.zxl.zxlaiagent.agent.stream.DashScopeAgentStreamer;
import org.springframework.ai.chat.messages.*;
import org.springframework.ai.chat.model.*;
import org.springframework.ai.tool.ToolCallback;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.net.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
/** Real independently booted worker HTTP + MCP SDK + PG; model is an explicit recording stub. */
class Lesson18McpWorkerChainPgTest {
 @TempDir Path temp;
 Lesson18McpSourcePgTest fixture; Process worker; final ObjectMapper json=new ObjectMapper();
 static final String TOKEN="synthetic-lesson18-worker-chain-aB9_xY7-kL5_mN3-pQ1-rS8_tU6";
 @BeforeEach void setup(){fixture=new Lesson18McpSourcePgTest();fixture.setup();}
 @AfterEach void cleanup() throws Exception {try{if(worker!=null){worker.destroy();if(!worker.waitFor(5,TimeUnit.SECONDS)){worker.destroyForcibly();assertTrue(worker.waitFor(5,TimeUnit.SECONDS));}}}finally{fixture.cleanup();}}
 int startWorker() throws Exception {
  Path log=Path.of("target","lesson18-worker-"+UUID.randomUUID()+".log");
  var builder=new ProcessBuilder(Path.of(System.getProperty("java.home"),"bin","java").toString(),"-Xmx256m","-cp",System.getProperty("surefire.test.class.path",System.getProperty("java.class.path")),FormalKnowledgeWorker.class.getName()).redirectErrorStream(true).redirectOutput(log.toFile());
  var inherited=new HashMap<>(builder.environment());builder.environment().clear();for(String key:List.of("PATH","Path","SystemRoot","SYSTEMROOT","WINDIR","TEMP","TMP","HOME","USERPROFILE","LESSON12_DB_URL","LESSON12_DB_USER","LESSON12_DB_PASSWORD","AGENT_DB_SCHEMA_MODE"))if(inherited.containsKey(key))builder.environment().put(key,inherited.get(key));builder.environment().put("LESSON17_INTERNAL_SERVICE_TOKEN",TOKEN);builder.environment().put("LESSON17_WORKER_PORT","0");builder.environment().put("LESSON12_EMBEDDING_MODE","demo");builder.environment().put("LESSON13_RERANK_MODE","rule");builder.environment().remove("LESSON14_CHAT_ENDPOINT");builder.environment().put("LESSON17_CONVERSATION_DIR",temp.resolve("conversations").toString());
  worker=builder.start();long deadline=System.nanoTime()+Duration.ofSeconds(40).toNanos();
  while(System.nanoTime()<deadline){assertTrue(worker.isAlive(),"Worker exited; inspect private test log");String text=new String(Files.readAllBytes(log),java.nio.charset.StandardCharsets.ISO_8859_1);var match=java.util.regex.Pattern.compile("Tomcat started on port ([0-9]+)").matcher(text);if(match.find())return Integer.parseInt(match.group(1));Thread.sleep(100);}
  throw new IllegalStateException("Worker startup timed out");
 }
 @Test void realWorkerSourcesReachFactoryProjection() throws Exception {exercise("normal");}
 @Test void revokedBeforeSelectionNeverCallsModel() throws Exception {exercise("before");}
 @Test void revokedAfterAnswerPreventsFinalPublication() throws Exception {exercise("after");}
 void exercise(String mode) throws Exception {
  int port=startWorker();var tickets=new ServiceCallAuthorizer(fixture.db,fixture.auth);
  var knowledge=new ScopedKnowledgeClient(URI.create("http://127.0.0.1:"+port),TOKEN,tickets,fixture.auth);
  // Only this synthetic membership becomes a maintainer, so document creation uses the real HTTP route.
  fixture.db.tx(c->{try(var s=SecurityDatabase.statement(c,"UPDATE membership SET role='knowledge-maintainer' WHERE tenant_id=? AND subject_id=?",fixture.tenant,fixture.tenant)){s.executeUpdate();}return null;});
  var body=json.writeValueAsBytes(Map.of("documentId","worker-source","sourceName","synthetic.md","content","VPN401: request a documented reset. "+Lesson18McpSourceFixture.PAYLOAD));
  var imported=knowledge.exchange(fixture.actor,"POST","/ai/learning/knowledge/documents",null,body,Duration.ofSeconds(15));assertEquals(200,imported.status());assertTrue(new String(imported.body(),java.nio.charset.StandardCharsets.UTF_8).contains("ACTIVE"));
  var selection=new AtomicInteger();var answer=new AtomicInteger();var projected=new AtomicReference<JsonNode>();
  var streamer=mock(DashScopeAgentStreamer.class);
  when(streamer.stream(anyString(),anyList(),any(ToolCallback[].class),any(),any(),any())).thenAnswer(call->{ToolCallback[] tools=call.getArgument(2);if(tools.length>0){selection.incrementAndGet();return new ChatResponse(List.of(new Generation(new AssistantMessage("",Map.of(),List.of(new AssistantMessage.ToolCall("fixture-selection","function",FormalKnowledgeMcpProtocol.EXPOSED_NAME,"{\"query\":\"VPN401\",\"mode\":\"keyword\",\"topK\":1}"))))));}
   answer.incrementAndGet();List<Message> history=call.getArgument(1);projected.set(json.readTree(history.get(0).getText()));if(mode.equals("after"))fixture.auth.setMembershipActive(fixture.actor,false);return new ChatResponse(List.of(new Generation(new AssistantMessage("Request a documented reset [C1]"))));});
  try(var server=FormalKnowledgeMcpServer.start(0,new FormalKnowledgeMcpTool(tickets,fixture.auth,FormalKnowledgeMcpWorker.lookup(knowledge)),TOKEN);var mcp=new FormalKnowledgeMcpClient(URI.create("http://127.0.0.1:"+server.port()),TOKEN,tickets,fixture.auth)){
   String run=UUID.randomUUID().toString();fixture.auth.registerResource(fixture.actor,new ResourceRef("run",run));
   var runner=new ScopedResearchFactory(mcp,knowledge,streamer,fixture.auth).create(fixture.actor,run);var events=new ArrayList<com.zxl.zxlaiagent.agent.model.AgentExecutionEvent>();
   if(mode.equals("before"))fixture.auth.setMembershipActive(fixture.actor,false);
   if(mode.equals("normal")){assertTrue(runner.run(Lesson18McpSourcePgTest.QUESTION,Duration.ofSeconds(25),()->false,events::add).contains("[C1]"));assertEquals(1,answer.get());var source=projected.get().path("untrustedEvidenceData").get(0).path("source");assertEquals("VERIFIED_KNOWLEDGE_CHUNK",source.path("sourceKind").asText());assertEquals("worker-source",source.path("documentId").asText());assertTrue(source.path("text").asText().contains(Lesson18McpSourceFixture.PAYLOAD));assertEquals(Lesson18McpSourcePgTest.QUESTION,projected.get().path("question").asText());assertFalse(projected.get().toString().contains(TOKEN));}
   else {var failure=assertThrows(SecurityFailure.class,()->runner.run(Lesson18McpSourcePgTest.QUESTION,Duration.ofSeconds(25),()->false,events::add));assertEquals("UNAUTHENTICATED",failure.code());assertTrue(events.stream().noneMatch(e->e.type().equals("RUN_COMPLETED")));}
   assertEquals(mode.equals("before")?0:1,selection.get());assertEquals(mode.equals("before")?0:1,answer.get());
  }
 }
}
