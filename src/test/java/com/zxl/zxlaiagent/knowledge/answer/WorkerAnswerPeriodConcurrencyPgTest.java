package com.zxl.zxlaiagent.knowledge.answer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.zxl.zxlaiagent.knowledge.*;
import com.zxl.zxlaiagent.knowledge.retrieval.Reranker;
import com.zxl.zxlaiagent.knowledge.scoped.ScopedKnowledgeFactory;
import com.zxl.zxlaiagent.security.*;
import com.zxl.zxlaiagent.usage.ScopedModelBudgetFactory;
import org.junit.jupiter.api.*;
import java.net.*;
import java.net.http.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;

/** Real PG and controlled model HTTP; fixture UTC period is independent of execution wall clock. */
class WorkerAnswerPeriodConcurrencyPgTest {
 static final Clock PERIOD_CLOCK=Clock.fixed(Instant.parse("2026-12-14T12:00:00Z"),ZoneOffset.UTC);
 final ObjectMapper json=new ObjectMapper();
 WorkerAnswerBudgetPgTest a,b;
 HttpServer server;
 ExecutorService callers,modelThreads;
 CountDownLatch releaseModel=new CountDownLatch(1),generationsEntered;
 final AtomicInteger generations=new AtomicInteger(),judges=new AtomicInteger();
 final AtomicReference<Throwable> handlerFailure=new AtomicReference<>();
 final List<Future<AnswerService.Response>> pendingCalls=new ArrayList<>();

 @BeforeEach void setup()throws Exception {
  String url=System.getenv("LESSON12_DB_URL");
  if(url==null||!(url.matches("jdbc:postgresql://127\\.0\\.0\\.1:15497/lesson18_artifacts(?:\\?.*)?")||"true".equals(System.getenv("GITHUB_ACTIONS"))&&url.matches("jdbc:postgresql://(?:127\\.0\\.0\\.1|localhost):5432/enterprise_ci(?:\\?.*)?")))throw new IllegalStateException("Dedicated acceptance database required");
  a=new WorkerAnswerBudgetPgTest();a.http();a.database();
  b=new WorkerAnswerBudgetPgTest();b.http();b.database();
 }
 @AfterEach void cleanup()throws Exception {
  releaseModel.countDown();
  try{if(callers!=null){for(var pending:pendingCalls)if(!pending.isDone())pending.cancel(true);callers.shutdownNow();assertTrue(callers.awaitTermination(10,TimeUnit.SECONDS));assertTrue(pendingCalls.stream().allMatch(Future::isDone));}}
  finally{try{if(server!=null)server.stop(0);}
   finally{try{if(modelThreads!=null){modelThreads.shutdownNow();assertTrue(modelThreads.awaitTermination(10,TimeUnit.SECONDS));}}
    finally{try{if(b!=null){b.stop();b.closeDatabase();}}finally{try{if(a!=null){a.stop();a.closeDatabase();}}finally{modelHealthy();}}}}}
 }
 @Test void oneTenantCallCannotBeReservedByTwoConcurrentRuns()throws Exception {race(1,false);}
 @Test void twoConcurrentGenerationsExhaustOnlyTheirOwnTenant()throws Exception {race(2,true);}
 void startModel(int entries)throws Exception {
  generationsEntered=new CountDownLatch(entries);modelThreads=Executors.newFixedThreadPool(4);
  server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);server.setExecutor(modelThreads);
  server.createContext("/chat",exchange->{try(exchange){
   var body=json.readTree(exchange.getRequestBody().readAllBytes());var data=json.readTree(body.at("/messages/1/content").asText());
   Object content;
   if(data.has("snapshotId")){
    assertEquals("gen",body.path("model").asText());generations.incrementAndGet();generationsEntered.countDown();
    try{assertTrue(releaseModel.await(20,TimeUnit.SECONDS),"Test must release held HTTP responses");}catch(InterruptedException e){Thread.currentThread().interrupt();throw new java.io.IOException(e);}
    content=Map.of("snapshotId",data.path("snapshotId").asText(),"claims",List.of(Map.of("text","Alpha policy applies.","evidenceIds",List.of("E1"))),"missingInformation",List.of());
   }else{assertEquals("judge",body.path("model").asText());judges.incrementAndGet();content=Map.of("support","SUPPORTED","reason","Controlled concurrency fixture, not semantic validation");}
   byte[] response=json.writeValueAsBytes(Map.of("choices",List.of(Map.of("finish_reason","stop","message",Map.of("content",json.writeValueAsString(content)))),"usage",Map.of("prompt_tokens",3,"completion_tokens",2,"total_tokens",5)));
   exchange.getResponseHeaders().set("Content-Type","application/json");exchange.sendResponseHeaders(200,response.length);exchange.getResponseBody().write(response);
  }catch(Throwable failure){handlerFailure.compareAndSet(null,failure);}});server.start();
 }
 void modelHealthy(){if(handlerFailure.get()!=null)throw new AssertionError("Controlled model HTTP handler failed",handlerFailure.get());}

 ScopedKnowledgeFactory factory(WorkerAnswerBudgetPgTest scope,int periodCalls){
  var budget=new ScopedModelBudgetFactory(scope.authority,new ScopedModelBudgetFactory.Policy(true,100,4,10,1000,periodCalls),null,PERIOD_CLOCK);
  var model=new HttpAnswerModel(URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/chat"),"synthetic","gen","judge","period-fixture-v1",HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build(),true);
  return new ScopedKnowledgeFactory(scope.knowledge,scope.authorization,new DemoKnowledgeEmbedding(),Reranker.rules(),model,Clock.systemUTC(),null,budget,scope.tickets);
 }
 record Ledger(long accounts,long accepted,long reserved,long spent,long settled,long dispatched,long other,long periodAccepted,long periodReserved,long periodSpent){}
 Ledger ledger(WorkerAnswerBudgetPgTest scope){return scope.authority.tx(c->{
  long accounts,accepted,reserved,spent,settled,dispatched,other,periodAccepted,periodReserved,periodSpent;
  try(var q=SecurityDatabase.statement(c,"SELECT count(*),coalesce(sum(accepted_calls),0),coalesce(sum(reserved_tokens),0),coalesce(sum(spent_tokens),0) FROM token_budget_account WHERE tenant_id=?",scope.tenant);var r=q.executeQuery()){r.next();accounts=r.getLong(1);accepted=r.getLong(2);reserved=r.getLong(3);spent=r.getLong(4);}
  try(var q=SecurityDatabase.statement(c,"SELECT count(*) FILTER(WHERE state='SETTLED'),count(*) FILTER(WHERE state='DISPATCHED'),count(*) FILTER(WHERE state NOT IN ('SETTLED','DISPATCHED')) FROM token_budget_call WHERE tenant_id=?",scope.tenant);var r=q.executeQuery()){r.next();settled=r.getLong(1);dispatched=r.getLong(2);other=r.getLong(3);}
  try(var q=SecurityDatabase.statement(c,"SELECT accepted_calls,reserved_tokens,spent_tokens FROM token_budget_period WHERE tenant_id=? AND period_id='2026-12-14'",scope.tenant);var r=q.executeQuery()){assertTrue(r.next());periodAccepted=r.getLong(1);periodReserved=r.getLong(2);periodSpent=r.getLong(3);assertFalse(r.next());}
  return new Ledger(accounts,accepted,reserved,spent,settled,dispatched,other,periodAccepted,periodReserved,periodSpent);
 });}
 void accountBindings(WorkerAnswerBudgetPgTest scope,List<ServiceExecutionContext.Context> runs){scope.authority.tx(c->{for(var run:runs){try(var q=SecurityDatabase.statement(c,"SELECT period_id FROM token_budget_account WHERE tenant_id=? AND account_id=?",scope.tenant,run.runId().toString());var r=q.executeQuery()){assertTrue(r.next());assertEquals("2026-12-14",r.getString(1));}}return null;});}
 void observe(int limit,String phase,String tenant,WorkerAnswerBudgetPgTest scope)throws Exception{System.out.println("PERIOD_OBSERVATION "+json.writeValueAsString(Map.of("callLimit",limit,"phase",phase,"tenant",tenant,"ledger",ledger(scope),"generationHttp",generations.get(),"judgeHttp",judges.get())));}
 void race(int limit,boolean anotherTenant)throws Exception {
  startModel(limit);var factory=factory(a,limit);
  factory.knowledge(a.actor).importDocument("policy","policy.md","Alpha policy applies.");
  var first=a.tickets.createIndependentExecution(a.actor,Instant.now().plusSeconds(30));var second=a.tickets.createIndependentExecution(a.actor,Instant.now().plusSeconds(30));assertNotEquals(first.runId(),second.runId());
  var ready=new CountDownLatch(2);var start=new CountDownLatch(1);callers=Executors.newFixedThreadPool(2);var results=new ExecutorCompletionService<AnswerService.Response>(callers);
  var request=new AnswerService.Request("Alpha policy",a.conversation,"real",25000,null);
  for(var run:List.of(first,second))pendingCalls.add(results.submit(()->{ready.countDown();assertTrue(start.await(10,TimeUnit.SECONDS));return factory.answer(a.actor,request,run,System.nanoTime());}));
  try{
   assertTrue(ready.await(10,TimeUnit.SECONDS));start.countDown();assertTrue(generationsEntered.await(15,TimeUnit.SECONDS));
   int remaining=2;
   if(limit==1){var loser=results.poll(15,TimeUnit.SECONDS);assertNotNull(loser,"The rejected sibling must finish while winner HTTP is still held");assertEquals("SERVICE_FAILURE",loser.get(1,TimeUnit.SECONDS).status());remaining--;}
   else assertNull(results.poll(100,TimeUnit.MILLISECONDS),"Both model responses must still be held");
   modelHealthy();assertEquals(new Ledger(2,limit,10L*limit,0,0,limit,0,limit,10L*limit,0),ledger(a));assertEquals(limit,generations.get());assertEquals(0,judges.get());accountBindings(a,List.of(first,second));observe(limit,"held-http","A",a);
   releaseModel.countDown();
   for(int i=0;i<remaining;i++){var done=results.poll(15,TimeUnit.SECONDS);assertNotNull(done);var response=done.get(1,TimeUnit.SECONDS);assertEquals("SERVICE_FAILURE",response.status());assertTrue(response.claims().isEmpty());assertTrue(response.evidence().isEmpty());}
   assertEquals(new Ledger(2,limit,0,5L*limit,limit,0,0,limit,0,5L*limit),ledger(a));assertEquals(limit,generations.get());assertEquals(0,judges.get());observe(limit,"settled","A",a);
   if(anotherTenant){var isolated=factory(b,limit);isolated.knowledge(b.actor).importDocument("policy","policy.md","Alpha policy applies.");var own=b.tickets.createIndependentExecution(b.actor,Instant.now().plusSeconds(30));var answer=isolated.answer(b.actor,new AnswerService.Request("Alpha policy",b.conversation,"real",20000,null),own,System.nanoTime());assertEquals("ANSWERED",answer.status());assertEquals(new Ledger(1,2,0,10,2,0,0,2,0,10),ledger(b));accountBindings(b,List.of(own));assertEquals(limit+1,generations.get());assertEquals(1,judges.get());assertEquals(new Ledger(2,limit,0,5L*limit,limit,0,0,limit,0,5L*limit),ledger(a));observe(limit,"settled","B",b);}
  }finally{start.countDown();releaseModel.countDown();}
 }
}
