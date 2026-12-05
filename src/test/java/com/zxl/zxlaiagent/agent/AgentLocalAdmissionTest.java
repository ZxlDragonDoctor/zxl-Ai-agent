package com.zxl.zxlaiagent.agent;

import com.zxl.zxlaiagent.security.Phase;
import com.zxl.zxlaiagent.security.execution.OperationBoundary;
import org.junit.jupiter.api.Test;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class AgentLocalAdmissionTest {
 static final class Agent extends BaseAgent {
  public String step(){return "unused";}
  OperationBoundary local(){return localExecutionBoundary();}
 }
 @Test void abandonedPreparedStreamCannotAdmitArtifactPersistence(){
  var agent=new Agent();var stream=agent.prepareStream("input");stream.abandon();var writes=new AtomicInteger();
  assertThrows(CancellationException.class,()->agent.local().start(Phase.PERSIST,()->writes.incrementAndGet()));
  assertEquals(0,writes.get());assertTrue(agent.isStreamClosed());
 }
 @Test void alreadyAdmittedShortCommitFinishesBeforeCloseSignal()throws Exception{
  var agent=new Agent();var stream=agent.prepareStream("input");var entered=new CountDownLatch(1);var release=new CountDownLatch(1);var committed=new AtomicInteger();
  var pool=Executors.newFixedThreadPool(2);
  try{
   var write=pool.submit(()->agent.local().start(Phase.PERSIST,()->{entered.countDown();try{if(!release.await(2,TimeUnit.SECONDS))throw new AssertionError();}catch(InterruptedException e){throw new AssertionError(e);}return committed.incrementAndGet();}));
   assertTrue(entered.await(1,TimeUnit.SECONDS));var stopping=new CountDownLatch(1);
   var closed=pool.submit(()->{stopping.countDown();stream.abandon();});assertTrue(stopping.await(1,TimeUnit.SECONDS));
   assertThrows(TimeoutException.class,()->closed.get(60,TimeUnit.MILLISECONDS));assertFalse(agent.isStreamClosed());
   release.countDown();assertEquals(1,write.get(2,TimeUnit.SECONDS));closed.get(2,TimeUnit.SECONDS);
   assertEquals(1,committed.get());assertTrue(agent.isStreamClosed());
   assertThrows(CancellationException.class,()->agent.local().start(Phase.RESULT_PERSIST,()->committed.incrementAndGet()));
   assertEquals(1,committed.get());
  }finally{release.countDown();pool.shutdownNow();}
 }
 @Test void localFailureDoesNotLeakTheMonitorToLaterWork(){
  var agent=new Agent();var expected=new IllegalStateException("fixture");
  assertSame(expected,assertThrows(IllegalStateException.class,()->agent.local().start(Phase.PERSIST,()->{throw expected;})));
  assertEquals("next",agent.local().start(Phase.PERSIST,()->"next"));
 }
}
