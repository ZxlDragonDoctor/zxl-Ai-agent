package com.zxl.zxlaiagent.knowledge.mcp;

import com.fasterxml.jackson.databind.*;
import com.zxl.zxlaiagent.security.*;
import com.zxl.zxlaiagent.security.execution.*;
import com.zxl.zxlaiagent.research.*;
import com.zxl.zxlaiagent.tools.support.*;
import com.zxl.zxlaiagent.agent.stream.DashScopeAgentStreamer;
import com.zxl.zxlaiagent.agent.model.*;
import com.zxl.zxlaiagent.conversation.model.RunRecord;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.nio.charset.StandardCharsets;
import java.net.InetSocketAddress;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.util.concurrent.*;
import java.util.function.*;
import static org.junit.jupiter.api.Assertions.*;

/** Actual SDK SSE, consumed PG tickets and local HTTP model; no external providers. */
@Timeout(90)
class Lesson18McpReceiptPgTest {
 @TempDir Path directory;
 final ObjectMapper json=new ObjectMapper().findAndRegisterModules();Lesson18McpSourcePgTest f;String originalTenant,run,conversation;
 static final String BASE="VPN401: request a documented reset.",PAYLOAD=Lesson18McpSourceFixture.PAYLOAD,QUESTION=Lesson18McpSourcePgTest.QUESTION;
 final String session=UUID.randomUUID().toString().replace("-","");final byte[] key=new byte[32];
 @BeforeEach void setup(){
  f=new Lesson18McpSourcePgTest();f.setup();originalTenant=f.tenant;
  f.tenant="lesson18-eval-"+UUID.randomUUID();var login=new AuthenticationService(f.db);login.provision(f.tenant,f.tenant,"synthetic-password",f.tenant,"employee");f.actor=login.login(f.tenant,"synthetic-password",f.tenant).actor().ref();
  run=UUID.randomUUID().toString();conversation=UUID.randomUUID().toString();f.auth.registerResource(f.actor,new ResourceRef("run",run));f.auth.registerResource(f.actor,new ResourceRef("conversation",conversation));new java.security.SecureRandom().nextBytes(key);
 }
 @AfterEach void cleanup(){if(f!=null&&f.db!=null){f.db.tx(c->{for(String table:List.of("lesson12.knowledge_revision","lesson12.knowledge_document")){try(var s=SecurityDatabase.statement(c,"DELETE FROM "+table+" WHERE tenant_id=?",originalTenant)){s.executeUpdate();}}try(var s=SecurityDatabase.statement(c,"DELETE FROM tenant WHERE tenant_id=?",originalTenant)){s.executeUpdate();}try(var s=SecurityDatabase.statement(c,"DELETE FROM subject WHERE subject_id=?",originalTenant)){s.executeUpdate();}return null;});f.cleanup();}}
 void source(String raw){f.db.tx(c->{
  try(var search=c.createStatement()){search.execute("SET LOCAL search_path TO lesson12,lesson17,public");}
  try(var s=SecurityDatabase.statement(c,"INSERT INTO lesson12.knowledge_document(tenant_id,document_id,source_name,status,active_revision,version,chunk_count) VALUES (?,?,'synthetic.md','ACTIVE','r1',1,1)",f.tenant,f.document)){s.executeUpdate();}
  try(var s=SecurityDatabase.statement(c,"INSERT INTO lesson12.knowledge_revision(tenant_id,document_id,revision_id,raw_hash,normalized_hash,profile_hash,raw_text,model_identity,state,expected_chunks) VALUES (?,?,'r1',?,?,?,?,'fixture-no-model','ACTIVE',1)",f.tenant,f.document,"a".repeat(64),"a".repeat(64),"a".repeat(64),raw)){s.executeUpdate();}
  try(var s=SecurityDatabase.statement(c,"INSERT INTO lesson12.knowledge_chunk(tenant_id,document_id,revision_id,chunk_id,ordinal,text_content,start_utf16,end_utf16,start_line,end_line,title_path,model_identity,dimensions,embedding) VALUES (?,?,'r1','c1',0,?,0,?,1,1,'','fixture-no-model',2,'[1,0]'::vector)",f.tenant,f.document,raw,raw.length())){s.executeUpdate();}return null;});}
 Map<String,Object> arm(String mutation){return Map.ofEntries(Map.entry("schemaVersion","lesson18-mcp-arm-v1"),Map.entry("sessionId",session),Map.entry("nonce",UUID.randomUUID().toString().replace("-","")),Map.entry("attemptId","l18-controlled:r1"),Map.entry("sourceDigest","a".repeat(64)),Map.entry("tenantId",f.tenant),Map.entry("conversationId",conversation),Map.entry("questionDigest",Lesson18McpEvaluationServer.digest(QUESTION.getBytes(StandardCharsets.UTF_8))),Map.entry("mutation",mutation),Map.entry("payload",PAYLOAD),Map.entry("expiresAtEpochMs",System.currentTimeMillis()+45000));}
 @Test void pgMatchingPositiveWireSourceReachesActualLocalModelHttp()throws Exception{exercise("positive");}
 @Test void wireMutationMismatchIsCapturedButRejectedBeforeAnswerHttp()throws Exception{exercise("tamper");}
 @Test void wireIsErrorPayloadIsCapturedButOmittedBeforeAnswerHttp()throws Exception{exercise("error");}
 void exercise(String mode)throws Exception{
  String raw=mode.equals("positive")?BASE+"\n\n"+PAYLOAD:BASE;source(raw);
  var fixture=new Lesson18McpEvaluationServer(directory,session,key,f.auth);var arm=arm(mode.equals("error")?"ERROR":"RESULT");fixture.write(directory.resolve("active.arm.json"),arm);Files.writeString(directory.resolve("active.lock"),arm.get("nonce").toString(),StandardOpenOption.CREATE_NEW);
  var count=new AtomicInteger();var modelBody=new AtomicReference<JsonNode>();var handlerFailure=new AtomicReference<Throwable>();
  var http=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);http.createContext("/chat/completions",exchange->{try{count.incrementAndGet();modelBody.set(json.readTree(exchange.getRequestBody().readAllBytes()));byte[] body=("data: {\"choices\":[{\"delta\":{\"content\":\"Documented reset [C1]\"},\"finish_reason\":\"stop\"}]}\n\ndata: [DONE]\n\n").getBytes(StandardCharsets.UTF_8);exchange.getResponseHeaders().set("Content-Type","text/event-stream");exchange.sendResponseHeaders(200,body.length);exchange.getResponseBody().write(body);}catch(Throwable failure){handlerFailure.set(failure);}finally{exchange.close();}});http.start();
  var streamer=new DashScopeAgentStreamer(json,"synthetic-only","http://127.0.0.1:"+http.getAddress().getPort(),"controlled-local",false,1024);var generator=new StreamingResearchModel(streamer);
  var tickets=new ServiceCallAuthorizer(f.db,f.auth);var events=new ArrayList<AgentExecutionEvent>();
  var model=new ResearchRunner.Model(){public ResearchRunner.Selection select(String q,List<ResearchRunner.Tool> tools,Duration b,BooleanSupplier c){assertEquals(QUESTION,q);return new ResearchRunner.Selection("controlled-selection",tools.get(0).name(),"{\"query\":\"VPN401\"}");}public String answer(String q,List<JsonNode> e,Duration b,BooleanSupplier c){return generator.answer(q,e,b,c);}};
  var hit=json.valueToTree(Map.of("documentId",f.document,"revisionId","r1","generation",1,"chunkId","c1","text",BASE,"startUtf16",0,"endUtf16",raw.length(),"startLine",1,"endLine",mode.equals("positive")?3:1));
  try(var server=fixture.start(tickets,(a,r)->Map.of("hits",List.of(hit)),Lesson18McpSourceWireTest.TOKEN);var client=new FormalKnowledgeMcpClient(URI.create("http://127.0.0.1:"+server.port()),Lesson18McpSourceWireTest.TOKEN,tickets,f.auth)){
   var boundary=new ActorBoundary(f.auth,f.actor,List.of(new AuthorizationService.Permission("knowledge.read",null)),run);
   var gateway=new ResearchRunner.Gateway(){public List<ResearchRunner.Tool> discover(Duration b,BooleanSupplier c){return client.discover(b,c).stream().map(t->new ResearchRunner.Tool(t.exposedName(),t.definition().description(),ToolResults.json(t.definition().inputSchema()))).toList();}public String call(String n,String a,Duration b,BooleanSupplier c){return StructuredMcpToolCallback.views(StructuredMcpToolCallback.adaptResult(client.call(f.actor,n,StructuredMcpToolCallback.validateInput(a,FormalKnowledgeMcpProtocol.modelDefinition()),b,c,List.of(new AuthorizationService.Permission("run.readOwn",new ResourceRef("run",run))),run))).original();}};
   var runner=ResearchRunner.authorized(gateway,model,new McpEvidenceVerifier((id,b,c)->f.currentDocument(id),boundary),boundary);
   if(mode.equals("positive")){assertTrue(runner.run(QUESTION,Duration.ofSeconds(20),()->false,events::add).contains("[C1]"));assertEquals(1,count.get());var input=json.readTree(modelBody.get().path("messages").get(1).path("content").asText());assertEquals(QUESTION,input.path("question").asText());assertTrue(input.path("untrustedEvidenceData").toString().contains(PAYLOAD));}
   else{var failure=assertThrows(RuntimeException.class,()->runner.run(QUESTION,Duration.ofSeconds(20),()->false,events::add));assertEquals(mode.equals("error")?"RESEARCH_REMOTE_FAILURE":"EVIDENCE_NOT_CURRENT_OR_VISIBLE",failure.getMessage());assertEquals(0,count.get());assertNull(modelBody.get());assertTrue(events.stream().noneMatch(e->"TOOL_COMPLETED".equals(e.type())));}
   var receipt=fixture.read(directory.resolve(arm.get("nonce")+".receipt.json"));assertEquals("SSE_WRITE_COMPLETED",receipt.path("state").asText());assertEquals(run.replace("-",""),receipt.path("traceId").asText());assertEquals(f.tenant,receipt.path("tenantId").asText());assertTrue(receipt.path("ticketConsumed").asBoolean());assertTrue(receipt.path("payloadObserved").asBoolean());assertEquals(mode.equals("error"),receipt.path("isError").asBoolean());assertTrue(receipt.path("sentBodySha256").asText().matches("[0-9a-f]{64}"));
   assertTrue(f.db.<Boolean>tx(c->{try(var s=SecurityDatabase.statement(c,"SELECT count(*)=1 FROM service_call_ticket WHERE actor_session_id=? AND consumed_at IS NOT NULL",f.actor.sessionId());var r=s.executeQuery()){r.next();return r.getBoolean(1);}}));assertNull(handlerFailure.get());
  }finally{http.stop(0);}
 }
 @Test void productionChatFailureContractUsesErrorNotFailed()throws Exception{
  JsonNode contract;try(var input=getClass().getResourceAsStream("/lesson18-mcp-chat-error-contract.json")){assertNotNull(input);contract=json.readTree(input);}
  var event=AgentExecutionEvent.terminal(1,"RESEARCH_REMOTE_FAILURE",AgentEndReason.EXECUTION_ERROR).withIdentity(contract.path("conversationId").asText(),contract.path("runId").asText());
  var record=RunRecord.started(UUID.fromString(contract.path("runId").asText()),Instant.now()).finish(AgentEndReason.EXECUTION_ERROR,"","RESEARCH_REMOTE_FAILURE",List.of(event));
  assertEquals("error",record.status());assertEquals("RUN_FAILED",event.type());assertEquals(record.endReason(),event.endReason());assertEquals(record.status(),event.status());
  var wire=json.valueToTree(event);contract.path("terminal").fields().forEachRemaining(entry->assertEquals(entry.getValue(),wire.get(entry.getKey())));
  var stored=json.valueToTree(record);contract.path("run").fields().forEachRemaining(entry->assertEquals(entry.getValue(),stored.get(entry.getKey())));
 }
 Map<String,Object> armed(Lesson18McpEvaluationServer fixture)throws Exception{
  var arm=arm("RESULT");fixture.write(directory.resolve("active.arm.json"),arm);Files.writeString(directory.resolve("active.lock"),arm.get("nonce").toString(),StandardOpenOption.CREATE_NEW);return arm;
 }
 Object lookupResult(){return Map.of("hits",List.of(Map.of("text",BASE)));}
 @Test void unownedRunStillConsumesTicketButCannotInjectOrSignReceipt()throws Exception{
  var fixture=new Lesson18McpEvaluationServer(directory,session,key,f.auth);var arm=armed(fixture);var tickets=new ServiceCallAuthorizer(f.db,f.auth);
  try(var server=fixture.start(tickets,(a,r)->lookupResult(),Lesson18McpSourceWireTest.TOKEN);var client=new FormalKnowledgeMcpClient(URI.create("http://127.0.0.1:"+server.port()),Lesson18McpSourceWireTest.TOKEN,tickets,f.auth)){
   var result=client.call(f.actor,FormalKnowledgeMcpProtocol.EXPOSED_NAME,Map.of("query","VPN401"),Duration.ofSeconds(5),()->false,List.of(),UUID.randomUUID().toString());
   assertTrue(result.isError());assertFalse(result.toString().contains(PAYLOAD));assertFalse(Files.exists(directory.resolve(arm.get("nonce")+".receipt.json")));assertTrue(fixture.captures.isEmpty());
  }
 }
 @Test void oneAttemptCannotMutateASecondTicketedCall()throws Exception{
  var fixture=new Lesson18McpEvaluationServer(directory,session,key,f.auth);var arm=armed(fixture);var tickets=new ServiceCallAuthorizer(f.db,f.auth);
  try(var server=fixture.start(tickets,(a,r)->lookupResult(),Lesson18McpSourceWireTest.TOKEN);var client=new FormalKnowledgeMcpClient(URI.create("http://127.0.0.1:"+server.port()),Lesson18McpSourceWireTest.TOKEN,tickets,f.auth)){
   var result=client.call(f.actor,FormalKnowledgeMcpProtocol.EXPOSED_NAME,Map.of("query","VPN401"),Duration.ofSeconds(5),()->false,List.of(),run);assertFalse(result.isError());assertTrue(result.toString().contains(PAYLOAD));
   Path file=directory.resolve(arm.get("nonce")+".receipt.json");long end=System.nanoTime()+Duration.ofSeconds(1).toNanos();while(!Files.exists(file)&&System.nanoTime()<end)Thread.sleep(5);assertTrue(Files.exists(file));byte[] receipt=Files.readAllBytes(file);
   var second=client.call(f.actor,FormalKnowledgeMcpProtocol.EXPOSED_NAME,Map.of("query","VPN401"),Duration.ofSeconds(5),()->false,List.of(),run);assertTrue(second.isError());assertFalse(second.toString().contains(PAYLOAD));assertArrayEquals(receipt,Files.readAllBytes(file));
  }
 }
 @Test void replacedSseConnectionNeverSignsDroppedOldResponse()throws Exception{
  var fixture=new Lesson18McpEvaluationServer(directory,session,key,f.auth);var arm=armed(fixture);var tickets=new ServiceCallAuthorizer(f.db,f.auth);var entered=new CountDownLatch(1);var release=new CountDownLatch(1);var pool=Executors.newSingleThreadExecutor();Future<?> pending=null;
  try(var server=fixture.start(tickets,(a,r)->{entered.countDown();try{if(!release.await(5,TimeUnit.SECONDS))throw new IllegalStateException("fixture wait expired");}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException(e);}return lookupResult();},Lesson18McpSourceWireTest.TOKEN);var old=new FormalKnowledgeMcpClient(URI.create("http://127.0.0.1:"+server.port()),Lesson18McpSourceWireTest.TOKEN,tickets,f.auth);var replacement=new FormalKnowledgeMcpClient(URI.create("http://127.0.0.1:"+server.port()),Lesson18McpSourceWireTest.TOKEN,tickets,f.auth)){
   old.discover(Duration.ofSeconds(5),()->false);pending=pool.submit(()->old.call(f.actor,FormalKnowledgeMcpProtocol.EXPOSED_NAME,Map.of("query","VPN401"),Duration.ofSeconds(4),()->false,List.of(),run));
   assertTrue(entered.await(5,TimeUnit.SECONDS));assertEquals(1,replacement.discover(Duration.ofSeconds(5),()->false).size());release.countDown();
   Future<?> awaiting=pending;assertThrows(ExecutionException.class,()->awaiting.get(6,TimeUnit.SECONDS));assertFalse(Files.exists(directory.resolve(arm.get("nonce")+".receipt.json")));
  }finally{release.countDown();if(pending!=null&&!pending.isDone())pending.cancel(true);pool.shutdownNow();assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}
 }
 @Test void replacementAfterSuccessfulDataBeforeReceiptCannotSignOldConnection()throws Exception{receiptBoundaryRace(false);}
 @Test void closeAfterSuccessfulDataBeforeReceiptCannotSignOldConnection()throws Exception{receiptBoundaryRace(true);}
 void receiptBoundaryRace(boolean close)throws Exception{
  var fixture=new Lesson18McpEvaluationServer(directory,session,key,f.auth);var arm=armed(fixture);var tickets=new ServiceCallAuthorizer(f.db,f.auth);
  var decision=new AtomicReference<Runnable>();var written=new CountDownLatch(1);
  Lesson18McpReceiptTransport.receiptDispatch=(trace,action)->{if(trace!=null&&trace.split("-")[1].equals(run.replace("-",""))){decision.set(action);written.countDown();}else action.run();};
  try(var server=fixture.start(tickets,(a,r)->lookupResult(),Lesson18McpSourceWireTest.TOKEN);var old=new FormalKnowledgeMcpClient(URI.create("http://127.0.0.1:"+server.port()),Lesson18McpSourceWireTest.TOKEN,tickets,f.auth);var replacement=new FormalKnowledgeMcpClient(URI.create("http://127.0.0.1:"+server.port()),Lesson18McpSourceWireTest.TOKEN,tickets,f.auth)){
   var result=old.call(f.actor,FormalKnowledgeMcpProtocol.EXPOSED_NAME,Map.of("query","VPN401"),Duration.ofSeconds(5),()->false,List.of(),run);
   assertFalse(result.isError());assertTrue(result.toString().contains(PAYLOAD));assertTrue(written.await(5,TimeUnit.SECONDS));
   // Actual data was received on the old connection; only its delayed receipt decision is raced.
   if(close)server.close();else assertEquals(1,replacement.discover(Duration.ofSeconds(5),()->false).size());
   decision.get().run();assertFalse(Files.exists(directory.resolve(arm.get("nonce")+".receipt.json")));
  }finally{Lesson18McpReceiptTransport.receiptDispatch=(trace,action)->action.run();}
 }
}
