package com.zxl.zxlaiagent.security;

import com.zxl.zxlaiagent.usage.TokenBudgetLedger;
import org.junit.jupiter.api.Test;
import java.sql.*;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;

/** Terminates only a marked test-owned in-flight PG session, never a database/server or arbitrary pool session. */
class SecurityDatabaseConnectionRecoveryPgTest {
 @Test void killedInflightTransactionRollsBackAndSamePoolAndLedgerReconnect()throws Exception{
  String url=System.getenv("LESSON12_DB_URL"),user=System.getenv("LESSON12_DB_USER"),password=System.getenv("LESSON12_DB_PASSWORD");
  String tenant="connection-recovery-"+UUID.randomUUID(),marker="recovery-"+UUID.randomUUID();
  var held=new CountDownLatch(1);var resume=new CountDownLatch(1);var backend=new AtomicInteger();var attempts=new AtomicInteger();
  var executor=Executors.newSingleThreadExecutor();
  try(var db=SecurityDatabase.pooled(url,user,password,1,1000);var admin=DriverManager.getConnection(url,user,password)){
   db.tx(c->{try(var s=SecurityDatabase.statement(c,"INSERT INTO tenant(tenant_id) VALUES (?)",tenant)){s.executeUpdate();}return null;});
   var ledger=new TokenBudgetLedger(db,tenant);ledger.createAccount("old",100,8);
   try{
    var inFlight=executor.submit(()->db.tx(c->{
     attempts.incrementAndGet();
     try(var s=SecurityDatabase.statement(c,"SELECT set_config('application_name',?,false),pg_backend_pid()",marker);var r=s.executeQuery()){assertTrue(r.next());backend.set(r.getInt(2));}
     try(var s=SecurityDatabase.statement(c,"UPDATE token_budget_account SET token_limit=1 WHERE tenant_id=? AND account_id='old'",tenant)){assertEquals(1,s.executeUpdate());}
     try(var s=SecurityDatabase.statement(c,"INSERT INTO token_budget_account(tenant_id,account_id,token_limit,call_limit) VALUES (?,'partial',100,8)",tenant)){s.executeUpdate();}
     held.countDown();
     try{if(!resume.await(5,TimeUnit.SECONDS))throw new AssertionError("test termination release timed out");}catch(InterruptedException e){Thread.currentThread().interrupt();throw new AssertionError(e);}
     // Must touch the terminated connection: returning normally would test idle cleanup instead of an in-flight failure.
     try(var s=c.createStatement();var r=s.executeQuery("SELECT 1")){assertTrue(r.next());}
     return null;
    }));
    assertTrue(held.await(5,TimeUnit.SECONDS));assertTrue(backend.get()>0);
    try(var s=admin.prepareStatement("SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE pid=? AND datname=current_database() AND application_name=? AND state='idle in transaction' AND pid<>pg_backend_pid()")){
     s.setInt(1,backend.get());s.setString(2,marker);try(var r=s.executeQuery()){assertTrue(r.next(),"only the marked transaction may be terminated");assertTrue(r.getBoolean(1));assertFalse(r.next());}
    }
    resume.countDown();
    var error=assertThrows(ExecutionException.class,()->inFlight.get(5,TimeUnit.SECONDS));
    var failure=assertInstanceOf(SecurityFailure.class,error.getCause());assertEquals("AUTHORITY_UNAVAILABLE",failure.code());assertEquals(503,failure.status());assertEquals(1,attempts.get(),"failed business work must not be replayed");
    // Independent physical connection verifies server rollback before the old pooled object is used again.
    try(var s=admin.prepareStatement("SELECT account_id,token_limit,reserved_tokens,spent_tokens,accepted_calls FROM lesson17.token_budget_account WHERE tenant_id=? ORDER BY account_id")){
     s.setString(1,tenant);try(var r=s.executeQuery()){assertTrue(r.next());assertEquals("old",r.getString(1));assertEquals(100,r.getLong(2));assertEquals(0,r.getLong(3));assertEquals(0,r.getLong(4));assertEquals(0,r.getInt(5));assertFalse(r.next(),"partial insert must roll back");}
    }
    int replacement=db.tx(c->{try(var s=c.createStatement();var r=s.executeQuery("SELECT pg_backend_pid()")){r.next();return r.getInt(1);}});
    assertNotEquals(backend.get(),replacement);assertEquals(100,ledger.account("old").limit());assertEquals(0,ledger.account("old").calls());
    ledger.reserve("old","after-recovery",20);assertTrue(ledger.dispatch("old","after-recovery"));ledger.settle("old","after-recovery",7);
    assertEquals(0,ledger.account("old").reserved());assertEquals(7,ledger.account("old").spent());assertEquals(1,ledger.account("old").calls());
    try(var s=admin.prepareStatement("SELECT state,actual FROM lesson17.token_budget_call WHERE tenant_id=? AND account_id='old' AND call_id='after-recovery'")){
     s.setString(1,tenant);try(var r=s.executeQuery()){assertTrue(r.next());assertEquals("SETTLED",r.getString(1));assertEquals(7,r.getLong(2));assertFalse(r.next());}
    }
   }finally{
    resume.countDown();executor.shutdownNow();assertTrue(executor.awaitTermination(5,TimeUnit.SECONDS));
    try(var s=admin.prepareStatement("DELETE FROM lesson17.tenant WHERE tenant_id=?")){s.setString(1,tenant);s.executeUpdate();}
   }
  }finally{resume.countDown();executor.shutdownNow();}
 }
}
