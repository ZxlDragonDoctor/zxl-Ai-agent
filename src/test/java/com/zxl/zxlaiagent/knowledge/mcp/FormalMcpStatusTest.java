package com.zxl.zxlaiagent.knowledge.mcp;
import com.zxl.zxlaiagent.security.*;
import org.junit.jupiter.api.Test;
import java.net.*;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class FormalMcpStatusTest {
 @Test void oldDiscoveryFailureCannotOverwriteLaterReadySession()throws Exception{staleFailure(false,false);}
 @Test void oldDiscoveryFailureCannotOverwriteClosedState()throws Exception{staleFailure(true,false);}
 @Test void oldRefreshFailureCannotOverwriteLaterReadySession()throws Exception{staleFailure(false,true);}
 @Test void oldRefreshFailureCannotOverwriteClosedState()throws Exception{staleFailure(true,true);}
 private void staleFailure(boolean closeBeforeRelease,boolean refresh)throws Exception{
  String token="synthetic-not-production-token-aB9_xY7-kL5_mN3-pQ1-rS8";
  var tickets=mock(ServiceCallAuthorizer.class);var authority=mock(AuthorizationService.class);
  var caller=new AtomicReference<Thread>();var outerHeld=new CountDownLatch(1);var release=new CountDownLatch(1);
  var executor=Executors.newSingleThreadExecutor();
  try(var server=FormalKnowledgeMcpServer.start(0,new FormalKnowledgeMcpTool(tickets,authority,(a,r)->Map.of()),token);
      var client=new FormalKnowledgeMcpClient(URI.create("http://127.0.0.1:"+server.port()),token,tickets,authority)){
   var old=executor.submit(()->{caller.set(Thread.currentThread());java.util.function.BooleanSupplier cancelled=()->{
    if(Thread.currentThread()==caller.get()&&client.status().state().equals("READY")){
     outerHeld.countDown();try{assertTrue(release.await(10,TimeUnit.SECONDS));}catch(InterruptedException e){Thread.currentThread().interrupt();throw new AssertionError(e);}
     return true;
    }return false;
   };return refresh?client.refresh(Duration.ofSeconds(10),cancelled):client.discover(Duration.ofSeconds(10),cancelled);});
   assertTrue(outerHeld.await(5,TimeUnit.SECONDS));
   // Old caller pauses at its final cancellation check, after handshake success. Replace that session first.
    assertEquals("READY",client.refresh(Duration.ofSeconds(5),()->false).state());
    if(closeBeforeRelease)client.close();
    release.countDown();var error=assertThrows(ExecutionException.class,()->old.get(3,TimeUnit.SECONDS));assertInstanceOf(FormalKnowledgeMcpClient.Failure.class,error.getCause());
    assertEquals(closeBeforeRelease?"CLOSED":"READY",client.status().state());
    if(closeBeforeRelease)assertEquals("MCP_CLOSED",client.status().lastError());
    else{assertNull(client.status().lastError());assertEquals(1,client.status().toolCount());}
  }finally{release.countDown();executor.shutdownNow();assertTrue(executor.awaitTermination(5,TimeUnit.SECONDS));}
 }
 @Test void passiveInitialReadIsNewRealFailureIsUnavailableAndCloseIsClosed()throws Exception{
  int port;try(var socket=new ServerSocket(0)){port=socket.getLocalPort();}
  var tickets=mock(ServiceCallAuthorizer.class);var authority=mock(AuthorizationService.class);
  var client=new FormalKnowledgeMcpClient(URI.create("http://127.0.0.1:"+port),"synthetic-not-production-token-aB9_xY7-kL5_mN3-pQ1-rS8",tickets,authority);
  try{
   for(int i=0;i<2;i++){assertEquals("NEW",client.status().state());assertEquals("NOT_DISCOVERED",client.status().lastError());assertEquals(0,client.status().toolCount());assertEquals(0,client.status().active());}
   verifyNoInteractions(tickets,authority);
   assertThrows(FormalKnowledgeMcpClient.Failure.class,()->client.discover(Duration.ofMillis(500),()->false));
   assertEquals("UNAVAILABLE",client.status().state());assertNotEquals("NOT_DISCOVERED",client.status().lastError());
  }finally{client.close();}
  assertEquals("CLOSED",client.status().state());assertEquals("MCP_CLOSED",client.status().lastError());
 }
}
