package com.zxl.zxlaiagent.usage;

import com.zxl.zxlaiagent.security.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

/** Real PG and abruptly terminated child JVMs. No supplier request or real billing reconciliation. */
class TokenBudgetProcessRecoveryPgTest {
 @TempDir Path scratch;
 @Test void dispatchedReservationSurvivesProcessDeathUntilExplicitControlledSettlement()throws Exception{exercise("DISPATCHED");}
 @Test void unknownReservationSurvivesProcessDeathAndCannotBeRefundedOrSettled()throws Exception{exercise("UNKNOWN");}
 private void exercise(String state)throws Exception{
  try(var db=SecurityDatabase.fromEnvironment()){
   String tenant="process-budget-"+UUID.randomUUID(),run=UUID.randomUUID().toString();
   db.tx(c->{try(var s=SecurityDatabase.statement(c,"INSERT INTO tenant(tenant_id) VALUES (?)",tenant)){s.executeUpdate();}return null;});
   Process producer=null,consumer=null;
   try{
    Path ready=scratch.resolve("committed.marker"),report=scratch.resolve("verified.marker");
    producer=launch("hold",tenant,run,state,ready,"producer");
    long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(20);
    while(!Files.exists(ready)&&System.nanoTime()<end){assertTrue(producer.isAlive(),"producer exited before PG commit marker; inspect target process log");Thread.sleep(20);}
    assertTrue(Files.exists(ready),"producer must commit PG state before termination");assertEquals(state,Files.readString(ready));
    long originalPid=producer.pid();terminate(producer);assertFalse(producer.isAlive());
    consumer=launch("verify",tenant,run,state,report,"consumer");
    assertNotEquals(originalPid,consumer.pid());assertTrue(consumer.waitFor(20,TimeUnit.SECONDS),"fresh JVM must finish bounded recovery verification");
    assertEquals(0,consumer.exitValue(),"fresh JVM recovery assertions failed; inspect target process log");
    assertEquals(state+":verified",Files.readString(report));
   }finally{
    terminate(consumer);terminate(producer);
    db.tx(c->{try(var s=SecurityDatabase.statement(c,"DELETE FROM tenant WHERE tenant_id=?",tenant)){s.executeUpdate();}return null;});
   }
  }
 }
 private Process launch(String mode,String tenant,String run,String state,Path marker,String phase)throws Exception{
  return new ProcessBuilder(Path.of(System.getProperty("java.home"),"bin","java").toString(),"-cp",System.getProperty("surefire.test.class.path",System.getProperty("java.class.path")),Child.class.getName(),mode,tenant,run,state,marker.toAbsolutePath().toString())
      .redirectErrorStream(true).redirectOutput(Path.of("target/lesson26-budget-process-"+state.toLowerCase(Locale.ROOT)+"-"+phase+".log").toFile()).start();
 }
 private static void terminate(Process p)throws Exception{if(p!=null&&p.isAlive()){p.destroyForcibly();assertTrue(p.waitFor(5,TimeUnit.SECONDS),"only test-owned child must terminate");}}
 public static class Child {
  public static void main(String[] args)throws Exception{
   String mode=args[0],tenant=args[1],run=args[2],state=args[3];Path marker=Path.of(args[4]);
   try(var db=SecurityDatabase.fromEnvironment()){
    var actor=new ActorRef("fixture",tenant,"fixture",1);
    var clock=Clock.fixed(Instant.parse("2026-11-26T00:00:00Z"),ZoneOffset.UTC);
    var factory=new ScopedModelBudgetFactory(db,new ScopedModelBudgetFactory.Policy(true,100,8,80,100,8),null,clock);
    var ledger=new TokenBudgetLedger(db,tenant);factory.initialize(actor,run);
    if(mode.equals("hold")){
     ledger.reserve(run,"call",80);assertTrue(ledger.dispatch(run,"call"));if(state.equals("UNKNOWN"))ledger.unknown(run,"call");
     // All operations above return only after PG commit. No finally refunds after abrupt death.
     assertState(db,tenant,run,state);Files.writeString(marker,state,StandardOpenOption.CREATE_NEW);
     new CountDownLatch(1).await();return;
    }
    assertEquals("verify",mode);assertState(db,tenant,run,state);
    assertEquals(80,ledger.account(run).reserved());assertEquals(0,ledger.account(run).spent());assertEquals(1,ledger.account(run).calls());
    assertEquals(80,ledger.period(run).reserved());assertEquals(0,ledger.period(run).spent());assertEquals(1,ledger.period(run).calls());
    var before=ledger.account(run);var periodBefore=ledger.period(run);
    assertEquals("TENANT_BUDGET_EXHAUSTED",assertThrows(IllegalStateException.class,()->ledger.reserve(run,"old-over-budget",21)).getMessage());
    String fresh=UUID.randomUUID().toString();factory.initialize(actor,fresh);
    assertEquals("TENANT_BUDGET_EXHAUSTED",assertThrows(IllegalStateException.class,()->ledger.reserve(fresh,"new-over-budget",21)).getMessage());
    assertEquals(0,ledger.account(fresh).calls());assertEquals(before,ledger.account(run));assertEquals(periodBefore,ledger.period(run));
    assertEquals("INVALID_BUDGET_TRANSITION",assertThrows(IllegalStateException.class,()->ledger.releaseUnsent(run,"call")).getMessage());
    if(state.equals("UNKNOWN")){
     assertEquals("INVALID_BUDGET_TRANSITION",assertThrows(IllegalStateException.class,()->ledger.settle(run,"call",40)).getMessage());
     assertEquals("INVALID_BUDGET_TRANSITION",assertThrows(IllegalStateException.class,()->ledger.dispatch(run,"call")).getMessage());
     assertEquals(before,ledger.account(run));assertEquals(periodBefore,ledger.period(run));assertState(db,tenant,run,"UNKNOWN");
    }else{
     assertFalse(ledger.dispatch(run,"call"),"same call cannot dispatch again after restart");
     ledger.settle(run,"call",40);ledger.settle(run,"call",40); // Explicit controlled usage, not supplier billing evidence.
     assertEquals("USAGE_REPLAY_MISMATCH",assertThrows(IllegalStateException.class,()->ledger.settle(run,"call",41)).getMessage());
     assertEquals(0,ledger.account(run).reserved());assertEquals(40,ledger.account(run).spent());assertEquals(40,ledger.period(run).spent());assertEquals(0,ledger.period(run).reserved());
     assertState(db,tenant,run,"SETTLED");ledger.reserve(fresh,"allowed-after-settle",60);assertEquals(60,ledger.period(run).reserved());ledger.releaseUnsent(fresh,"allowed-after-settle");assertEquals(0,ledger.period(run).reserved());assertEquals(40,ledger.period(run).spent());
    }
    Files.writeString(marker,state+":verified",StandardOpenOption.CREATE_NEW);
   }
  }
  private static void assertState(SecurityDatabase db,String tenant,String run,String state){
   db.tx(c->{try(var s=SecurityDatabase.statement(c,"SELECT state FROM token_budget_call WHERE tenant_id=? AND account_id=? AND call_id='call'",tenant,run);var r=s.executeQuery()){assertTrue(r.next());assertEquals(state,r.getString(1));assertFalse(r.next());}return null;});
  }
 }
}
