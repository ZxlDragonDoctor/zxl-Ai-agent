package com.zxl.zxlaiagent.research;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.zxl.zxlaiagent.agent.stream.DashScopeAgentStreamer;
import com.zxl.zxlaiagent.agent.model.AgentExecutionEvent;
import com.zxl.zxlaiagent.knowledge.mcp.FormalKnowledgeMcpProtocol;
import com.zxl.zxlaiagent.security.*;
import com.zxl.zxlaiagent.security.execution.OperationBoundary;
import com.zxl.zxlaiagent.tools.model.ToolResult;
import com.zxl.zxlaiagent.tools.support.ToolResults;
import com.zxl.zxlaiagent.usage.*;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.tool.ToolCallback;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;

/** Real model HTTP/SSE + PG accounting; fixed read-only tool fixture, not an MCP/vendor/final authorization test. */
class ModelTransportRecoveryPgTest {
 @Test void dispatchedSilentStreamExpiresAndSameModelRecovers()throws Exception{exercise("deadline");}
 @Test void dispatchedSilentStreamCancellationKeepsUnknownAndSameModelRecovers()throws Exception{exercise("cancel");}
 @Test void truncatedSseWithoutCompletionCannotPublishSuccessAndSameModelRecovers()throws Exception{exercise("truncated");}
 private void exercise(String mode)throws Exception{
  try(var db=SecurityDatabase.fromEnvironment()){
   String tenant="transport-"+UUID.randomUUID();
   db.tx(c->{try(var s=SecurityDatabase.statement(c,"INSERT INTO tenant(tenant_id) VALUES (?)",tenant)){s.executeUpdate();}return null;});
   var actor=new ActorRef("fixture",tenant,"fixture",1);var factory=new ScopedModelBudgetFactory(db,new ScopedModelBudgetFactory.Policy(true,100,8,20,100,16));
   var ledger=new TokenBudgetLedger(db,tenant);String failedRun=UUID.randomUUID().toString();var activeRun=new AtomicReference<>(failedRun);factory.initialize(actor,failedRun);
   var entered=new CountDownLatch(1);var release=new CountDownLatch(1);var handlerDone=new CountDownLatch(1);
   var requests=new AtomicInteger();var tools=new AtomicInteger();var cancelled=new AtomicBoolean();
   var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);var httpWorkers=Executors.newFixedThreadPool(2);server.setExecutor(httpWorkers);
   server.createContext("/chat/completions",exchange->{int index=requests.incrementAndGet();try{
    exchange.getRequestBody().readAllBytes();exchange.getResponseHeaders().set("Content-Type","text/event-stream");exchange.sendResponseHeaders(200,0);
    if(index==1){
     if(mode.equals("truncated")){exchange.getResponseBody().write("data: {\"choices\":[{\"delta\":{\"content\":\"partial-must-not-succeed\"}}]}\n\n".getBytes(StandardCharsets.UTF_8));exchange.getResponseBody().flush();entered.countDown();return;}
     exchange.getResponseBody().flush();entered.countDown();if(!release.await(10,TimeUnit.SECONDS))throw new AssertionError("test fault release timed out");
    }
    exchange.getResponseBody().write(healthy(index==3).getBytes(StandardCharsets.UTF_8));exchange.getResponseBody().flush();
   }catch(java.io.IOException disconnected){/* Local cancellation may close the test HTTP stream. */}
    catch(InterruptedException stopped){Thread.currentThread().interrupt();}
    finally{exchange.close();if(index==1)handlerDone.countDown();}
   });server.start();
   var callers=Executors.newSingleThreadExecutor();
   try{
    var streamer=new DashScopeAgentStreamer(new ObjectMapper(),"synthetic","http://127.0.0.1:"+server.getAddress().getPort(),"fixture",false,0);
    var boundary=OperationBoundary.unrestricted();var model=new StreamingResearchModel(streamer,boundary,()->factory.call(actor,activeRun.get()));
    var gateway=new ResearchRunner.Gateway(){
     public List<ResearchRunner.Tool> discover(Duration b,java.util.function.BooleanSupplier c){return List.of(new ResearchRunner.Tool(FormalKnowledgeMcpProtocol.EXPOSED_NAME,"fixed read-only fixture",ToolResults.json(FormalKnowledgeMcpProtocol.modelDefinition().inputSchema())));}
     public String call(String n,String input,Duration b,java.util.function.BooleanSupplier c){tools.incrementAndGet();return ToolResults.json(ToolResult.ok("fixture",Map.of("hits",List.of(Map.of("documentId","fixture","revisionId","v1","chunkId","chunk","startLine",1,"endLine",1,"text","The fixture policy is available.")))));}
    };
    var runner=ResearchRunner.authorized(gateway,model,(hits,b,c)->hits,boundary);var events=new CopyOnWriteArrayList<AgentExecutionEvent>();
    var failed=callers.submit(()->runner.run("fixture question",Duration.ofSeconds(3),cancelled::get,events::add));
    assertTrue(entered.await(5,TimeUnit.SECONDS),"actual HTTP dispatch must reach the fault before assertions");
    if(mode.equals("cancel"))cancelled.set(true);
    var thrown=assertThrows(ExecutionException.class,()->failed.get(6,TimeUnit.SECONDS));
    if(mode.equals("cancel"))assertInstanceOf(CancellationException.class,thrown.getCause());
    else assertEquals(mode.equals("deadline")?"RESEARCH_DEADLINE":"RESEARCH_MODEL_FAILED",thrown.getCause().getMessage());
    assertEquals(0,tools.get());assertTrue(events.isEmpty(),"failed model selection cannot publish a tool success");
    awaitUnknown(db,tenant,failedRun);assertEquals(20,ledger.account(failedRun).reserved());assertEquals(0,ledger.account(failedRun).spent());assertEquals(1,ledger.account(failedRun).calls());assertEquals(20,ledger.period(failedRun).reserved());
    String oldCall=callId(db,tenant,failedRun);assertThrows(IllegalStateException.class,()->ledger.releaseUnsent(failedRun,oldCall));
    var denied=assertThrows(IllegalStateException.class,()->streamer.stream("system",List.of(new UserMessage("must not dispatch")),new ToolCallback[0],(a,b)->{},()->false,boundary,new TokenCallBudget(ledger,failedRun,UUID.randomUUID().toString(),81)));
    assertEquals("TENANT_BUDGET_EXHAUSTED",denied.getMessage());assertEquals(1,requests.get());
    release.countDown();assertTrue(handlerDone.await(3,TimeUnit.SECONDS));assertTrue(events.isEmpty(),"late first response cannot publish a tool event");
    String healthyRun=UUID.randomUUID().toString();factory.initialize(actor,healthyRun);activeRun.set(healthyRun);cancelled.set(false);
    String answer=runner.run("fixture question",Duration.ofSeconds(10),cancelled::get,events::add);
    assertTrue(answer.contains("[C1]"));assertFalse(answer.contains("partial-must-not-succeed"));assertEquals(1,tools.get());assertEquals(3,requests.get());
    assertEquals(10,ledger.account(healthyRun).spent());assertEquals(0,ledger.account(healthyRun).reserved());assertEquals(2,ledger.account(healthyRun).calls());
    assertEquals(20,ledger.period(healthyRun).reserved());assertEquals(10,ledger.period(healthyRun).spent());assertEquals(3,ledger.period(healthyRun).calls());
    assertEquals("UNKNOWN",state(db,tenant,failedRun));assertEquals(2,settled(db,tenant,healthyRun));
   }finally{release.countDown();callers.shutdownNow();assertTrue(callers.awaitTermination(5,TimeUnit.SECONDS));server.stop(0);httpWorkers.shutdownNow();assertTrue(httpWorkers.awaitTermination(5,TimeUnit.SECONDS));db.tx(c->{try(var s=SecurityDatabase.statement(c,"DELETE FROM tenant WHERE tenant_id=?",tenant)){s.executeUpdate();}return null;});}
  }
 }
 private static String healthy(boolean answer){
  Object delta=answer?Map.of("content","The fixture policy is available [C1]."):Map.of("tool_calls",List.of(Map.of("index",0,"id","fixture-call","type","function","function",Map.of("name",FormalKnowledgeMcpProtocol.EXPOSED_NAME,"arguments","{\"query\":\"policy\"}"))));
  return "data: "+ToolResults.json(Map.of("choices",List.of(Map.of("delta",delta,"finish_reason",answer?"stop":"tool_calls")),"usage",Map.of("prompt_tokens",2,"completion_tokens",3,"total_tokens",5)))+"\n\ndata: [DONE]\n\n";
 }
 private static String callId(SecurityDatabase db,String tenant,String run){return db.tx(c->{try(var s=SecurityDatabase.statement(c,"SELECT call_id FROM token_budget_call WHERE tenant_id=? AND account_id=?",tenant,run);var r=s.executeQuery()){assertTrue(r.next());String id=r.getString(1);assertFalse(r.next());return id;}});}
 private static String state(SecurityDatabase db,String tenant,String run){return db.tx(c->{try(var s=SecurityDatabase.statement(c,"SELECT state FROM token_budget_call WHERE tenant_id=? AND account_id=?",tenant,run);var r=s.executeQuery()){assertTrue(r.next());String value=r.getString(1);assertFalse(r.next());return value;}});}
 private static int settled(SecurityDatabase db,String tenant,String run){return db.tx(c->{try(var s=SecurityDatabase.statement(c,"SELECT count(*) FROM token_budget_call WHERE tenant_id=? AND account_id=? AND state='SETTLED'",tenant,run);var r=s.executeQuery()){r.next();return r.getInt(1);}});}
 private static void awaitUnknown(SecurityDatabase db,String tenant,String run)throws Exception{
  long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);while(System.nanoTime()<end){if(state(db,tenant,run).equals("UNKNOWN"))return;Thread.sleep(20);}fail("actual stream accounting must finish UNKNOWN before recovery");
 }
}
