package com.zxl.zxlaiagent.multiagent.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.zxl.zxlaiagent.agent.stream.DashScopeAgentStreamer;
import com.zxl.zxlaiagent.multiagent.agents.PlannerAgent;
import com.zxl.zxlaiagent.multiagent.bus.AgentMessageBus;
import com.zxl.zxlaiagent.multiagent.orchestration.OrchestratorAgent;
import com.zxl.zxlaiagent.multiagent.runtime.RuntimeSettings;
import com.zxl.zxlaiagent.security.*;
import com.zxl.zxlaiagent.usage.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.chat.model.ChatModel;
import java.nio.file.*;
import java.net.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Real formal service/journal/recovery, HTTP transport, PG and killed producer JVM; no supplier invocation. */
class InflightProcessRecoveryPgTest {
 @TempDir Path scratch;
 @Test void dispatchedProducerDeathRecoversToInterruptedWithoutRefundOrRedispatch()throws Exception{
  var entered=new CountDownLatch(1);var release=new CountDownLatch(1);var requests=new AtomicInteger();
  var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);var handlers=Executors.newSingleThreadExecutor();server.setExecutor(handlers);
  server.createContext("/chat/completions",e->{try{requests.incrementAndGet();e.getRequestBody().readAllBytes();e.getResponseHeaders().set("Content-Type","text/event-stream");e.sendResponseHeaders(200,0);e.getResponseBody().flush();entered.countDown();release.await(40,TimeUnit.SECONDS);}catch(InterruptedException x){Thread.currentThread().interrupt();}finally{e.close();}});server.start();
  Process producer=null,consumer=null;
  try(var db=SecurityDatabase.fromEnvironment()){
   String tenant="inflight-"+UUID.randomUUID();var auth=new AuthenticationService(db);auth.provision(tenant,tenant,"synthetic-password",tenant,"employee");var actor=auth.login(tenant,"synthetic-password",tenant).actor().ref();
   try{
    var mapper=new ObjectMapper();Path input=scratch.resolve("input.json"),ready=scratch.resolve("ready.json"),verified=scratch.resolve("verified.marker");
    mapper.writeValue(input.toFile(),Map.of("actor",actor,"endpoint","http://127.0.0.1:"+server.getAddress().getPort()));
    producer=launch("produce",input,ready);long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(25);
    while(!Files.exists(ready)&&System.nanoTime()<end){assertTrue(producer.isAlive(),"producer exited; inspect private process log");Thread.sleep(20);}
    assertTrue(Files.exists(ready));assertTrue(entered.await(3,TimeUnit.SECONDS));
    var first=mapper.readTree(ready.toFile());String run=first.path("runId").asText();assertEquals("planning",first.path("status").asText());assertTrue(first.path("leaseRemainingMs").asLong()>0);
    assertEquals(1,requests.get());long originalPid=producer.pid();terminate(producer);release.countDown();
    var ledger=new TokenBudgetLedger(db,tenant);assertEquals(80,ledger.account(run).reserved());assertEquals(0,ledger.account(run).spent());
    consumer=launch("recover",input,ready);assertNotEquals(originalPid,consumer.pid());assertTrue(consumer.waitFor(40,TimeUnit.SECONDS),"real 20s publication lease and default 5s recovery cadence must complete");assertEquals(0,consumer.exitValue(),"fresh JVM recovery assertions failed; inspect private process log");
    assertEquals("interrupted-with-reservation",Files.readString(verified));assertEquals(1,requests.get(),"recovery must never redispatch the model");
    assertEquals(80,ledger.account(run).reserved());assertEquals(80,ledger.period(run).reserved());assertEquals(0,ledger.account(run).spent());assertEquals(1,ledger.account(run).calls());
   }finally{terminate(consumer);terminate(producer);release.countDown();db.tx(c->{try(var s=SecurityDatabase.statement(c,"DELETE FROM tenant WHERE tenant_id=?",tenant)){s.executeUpdate();}try(var s=SecurityDatabase.statement(c,"DELETE FROM subject WHERE subject_id=?",tenant)){s.executeUpdate();}return null;});}
  }finally{release.countDown();server.stop(0);handlers.shutdownNow();assertTrue(handlers.awaitTermination(5,TimeUnit.SECONDS));}
 }
 private Process launch(String mode,Path input,Path ready)throws Exception{return new ProcessBuilder(Path.of(System.getProperty("java.home"),"bin","java").toString(),"-cp",System.getProperty("surefire.test.class.path",System.getProperty("java.class.path")),Child.class.getName(),mode,input.toAbsolutePath().toString(),ready.toAbsolutePath().toString()).redirectErrorStream(true).redirectOutput(Path.of("target/lesson26-inflight-"+mode+".log").toFile()).start();}
 private static void terminate(Process p)throws Exception{if(p!=null&&p.isAlive()){p.destroyForcibly();assertTrue(p.waitFor(5,TimeUnit.SECONDS));}}
 public static class Child {
  public static void main(String[] args)throws Exception{
   var json=new ObjectMapper();var input=json.readTree(Path.of(args[1]).toFile());var actor=json.treeToValue(input.path("actor"),ActorRef.class);Path ready=Path.of(args[2]);
   try(var db=SecurityDatabase.fromEnvironment()){
    var authorization=new AuthorizationService(db);var model=mock(ChatModel.class);var orchestrator=new OrchestratorAgent(model,new RuntimeSettings(),System::nanoTime);
    var service=new ScopedMultiAgentService(orchestrator,authorization,db);var budgets=new ScopedModelBudgetFactory(db,new ScopedModelBudgetFactory.Policy(true,100,8,80,100,8));service.modelBudgets(budgets);
    if(args[0].equals("produce")){
     var streamer=new DashScopeAgentStreamer(json,"synthetic",input.path("endpoint").asText(),"fixture",false,0);var bus=mock(AgentMessageBus.class);orchestrator.init(bus);
     var planner=new PlannerAgent(model);planner.attachScopedStreamer(streamer);planner.attachModelBudgets(budgets);
     planner.attachMessageBus(bus);orchestrator.registerAgent(planner);
     String run=service.submit(actor,"Plan the synthetic policy question.",Map.of(),5000L);
     long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(4);boolean dispatched=false;
     while(System.nanoTime()<end){dispatched=db.tx(c->{try(var s=SecurityDatabase.statement(c,"SELECT EXISTS(SELECT 1 FROM token_budget_call WHERE tenant_id=? AND account_id=? AND state='DISPATCHED')",actor.tenantId(),run);var r=s.executeQuery()){r.next();return r.getBoolean(1);}});if(dispatched)break;Thread.sleep(10);}
     assertTrue(dispatched);var report=service.detail(actor,run).run().report();assertEquals("planning",report.status());
     long remaining=db.tx(c->{try(var s=SecurityDatabase.statement(c,"SELECT extract(epoch FROM publication_expires_at-clock_timestamp())*1000 FROM durable_agent_run WHERE tenant_id=? AND run_id=?::uuid",actor.tenantId(),run);var r=s.executeQuery()){assertTrue(r.next());return r.getLong(1);}});assertTrue(remaining>0);
     Path staged=ready.resolveSibling("ready-staged.json");json.writeValue(staged.toFile(),Map.of("runId",run,"sequence",report.sequence(),"status",report.status(),"leaseRemainingMs",remaining));Files.move(staged,ready,StandardCopyOption.ATOMIC_MOVE);new CountDownLatch(1).await();return;
    }
    assertEquals("recover",args[0]);var original=json.readTree(ready.toFile());String run=original.path("runId").asText();long sequence=original.path("sequence").asLong();
    assertEquals("planning",service.detail(actor,run).run().report().status());var recovery=new DurableRunRecovery(service);
    try{
     recovery.start();long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(32);boolean interrupted=false;
     while(System.nanoTime()<end){if(service.detail(actor,run).run().report().status().equals("interrupted")){interrupted=true;break;}Thread.sleep(100);}
     assertTrue(interrupted);var saved=service.detail(actor,run).run().report();assertEquals(sequence+1,saved.sequence());assertNull(saved.result());assertEquals("RUN_PUBLICATION_EXPIRED",saved.error().code());
     var events=service.eventsAfter(actor,run,sequence);assertTrue(events.terminal());assertEquals(1,events.events().size());assertEquals("interrupted",events.events().get(0).status());
     service.recoverExpiredRuns();service.recoverExpiredRuns();assertEquals(sequence+1,service.detail(actor,run).run().report().sequence());
     var ledger=new TokenBudgetLedger(db,actor.tenantId());assertEquals(80,ledger.account(run).reserved());assertEquals(80,ledger.period(run).reserved());assertEquals(0,ledger.account(run).spent());assertEquals(1,ledger.account(run).calls());
     db.tx(c->{try(var s=SecurityDatabase.statement(c,"SELECT state FROM token_budget_call WHERE tenant_id=? AND account_id=?",actor.tenantId(),run);var r=s.executeQuery()){assertTrue(r.next());assertEquals("DISPATCHED",r.getString(1));assertFalse(r.next());}return null;});
     verifyNoInteractions(model);Files.writeString(ready.resolveSibling("verified.marker"),"interrupted-with-reservation",StandardOpenOption.CREATE_NEW);
    }finally{recovery.close();orchestrator.shutdown();}
   }
  }
 }
}
