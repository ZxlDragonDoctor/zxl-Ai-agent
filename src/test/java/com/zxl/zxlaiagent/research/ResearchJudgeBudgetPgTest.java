package com.zxl.zxlaiagent.research;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.zxl.zxlaiagent.agent.stream.DashScopeAgentStreamer;
import com.zxl.zxlaiagent.security.*;
import com.zxl.zxlaiagent.security.execution.OperationBoundary;
import com.zxl.zxlaiagent.usage.*;
import com.zxl.zxlaiagent.tools.support.ToolResults;
import org.junit.jupiter.api.Test;
import java.net.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;
/** Real local HTTP/SSE + PG ledger, not a vendor quality or MCP test. */
class ResearchJudgeBudgetPgTest {
 @Test void thirdJudgeSettlesOnSameRunAndPeriod()throws Exception{exercise(false);}
 @Test void truncatedDispatchedJudgeKeepsUnknownReservation()throws Exception{exercise(true);}
 @Test void exhaustedCallBudgetPreventsJudgeFromSendingHttp()throws Exception{exercise(false,2);}
 private void exercise(boolean truncate)throws Exception{
  exercise(truncate,8);
 }
 private void exercise(boolean truncate,int callLimit)throws Exception{
  try(var db=SecurityDatabase.fromEnvironment()){
   String tenant="judge-"+UUID.randomUUID(),run=UUID.randomUUID().toString();
   db.tx(c->{try(var s=SecurityDatabase.statement(c,"INSERT INTO tenant(tenant_id) VALUES (?)",tenant)){s.executeUpdate();}return null;});
   var actor=new ActorRef("fixture",tenant,"fixture",1);var factory=new ScopedModelBudgetFactory(db,new ScopedModelBudgetFactory.Policy(true,100,callLimit,20,100,16));factory.initialize(actor,run);
   var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);var requests=new AtomicInteger();var models=Collections.synchronizedList(new ArrayList<String>());
   server.createContext("/chat/completions",e->{int n=requests.incrementAndGet();models.add(new ObjectMapper().readTree(e.getRequestBody().readAllBytes()).path("model").asText());e.getResponseHeaders().set("Content-Type","text/event-stream");e.sendResponseHeaders(200,0);
    String content=n==3?(truncate?"{":"{\"assessments\":[{\"id\":\"S1\",\"support\":\"SUPPORTED\",\"reason\":\"fixture verdict\"}]}"):"answer [C1]";
    String finish=n==3&&truncate?"":"stop";
    var payload=new HashMap<String,Object>();payload.put("choices",List.of(Map.of("delta",Map.of("content",content),"finish_reason",finish)));if(!finish.isEmpty())payload.put("usage",Map.of("prompt_tokens",2,"completion_tokens",3,"total_tokens",5));
    e.getResponseBody().write(("data: "+ToolResults.json(payload)+"\n\n"+(finish.isEmpty()?"":"data: [DONE]\n\n")).getBytes(java.nio.charset.StandardCharsets.UTF_8));e.close();
   });server.start();
   try{
    var streamer=new DashScopeAgentStreamer(new ObjectMapper(),"synthetic","http://127.0.0.1:"+server.getAddress().getPort(),"fixture",false,0);
    var model=new StreamingResearchModel(streamer,OperationBoundary.unrestricted(),()->factory.call(actor,run)).forSkillAdvice();
    var judge=new StreamingResearchModel(streamer,OperationBoundary.unrestricted(),()->factory.call(actor,run),new BoundedModelRouter("fixture-review",null));
    assertThrows(IllegalStateException.class,()->model.select("q",List.of(),Duration.ofSeconds(2),()->false));
    assertEquals("answer [C1]",model.answer("q",List.of(),Duration.ofSeconds(2),()->false));
    if(callLimit==2){
     assertThrows(RuntimeException.class,()->judge.verifyCandidate("q","answer [C1]",List.of(),Duration.ofSeconds(2),()->false));
     var ledger=new TokenBudgetLedger(db,tenant);assertEquals(2,requests.get());assertEquals(2,ledger.account(run).calls());assertEquals(10,ledger.account(run).spent());assertEquals(0,ledger.account(run).reserved());
     assertEquals(List.of("fixture","fixture"),models);
     return;
    }
    if(truncate)assertThrows(IllegalStateException.class,()->judge.verifyCandidate("q","answer [C1]",List.of(),Duration.ofSeconds(2),()->false));else judge.verifyCandidate("q","answer [C1]",List.of(),Duration.ofSeconds(2),()->false);
    assertEquals(List.of("fixture","fixture","fixture-review"),models);
    var ledger=new TokenBudgetLedger(db,tenant);assertEquals(3,requests.get());assertEquals(3,ledger.account(run).calls());assertEquals(truncate?10:15,ledger.account(run).spent());assertEquals(truncate?20:0,ledger.account(run).reserved());assertEquals(ledger.account(run).reserved(),ledger.period(run).reserved());
    db.tx(c->{try(var s=SecurityDatabase.statement(c,"SELECT state,count(*) FROM token_budget_call WHERE tenant_id=? AND account_id=? GROUP BY state",tenant,run);var r=s.executeQuery()){var states=new HashMap<String,Integer>();while(r.next())states.put(r.getString(1),r.getInt(2));assertEquals(truncate?Map.of("SETTLED",2,"UNKNOWN",1):Map.of("SETTLED",3),states);}return null;});
   }finally{server.stop(0);db.tx(c->{try(var s=SecurityDatabase.statement(c,"DELETE FROM tenant WHERE tenant_id=?",tenant)){s.executeUpdate();}return null;});}
  }
 }
}
