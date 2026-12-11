package com.zxl.zxlaiagent.knowledge.gateway;
import com.sun.net.httpserver.HttpServer;
import com.zxl.zxlaiagent.security.*;
import org.junit.jupiter.api.Test;
import java.net.*;
import java.time.*;
import java.util.concurrent.atomic.*;
import java.util.function.Supplier;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class ScopedKnowledgePublicationDeadlineTest {
 @Test void completedResultCannotReturnAfterGateCommitExceedsDeadline()throws Exception{exercise(false);}
 @Test void completedResultCannotReturnAfterCancellationAtGateCommit()throws Exception{exercise(true);}
 void exercise(boolean cancel)throws Exception{
  var calls=new AtomicInteger();var gateReached=new AtomicBoolean();var cancelled=new AtomicBoolean();var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);server.createContext("/ai/learning/knowledge/documents",e->{calls.incrementAndGet();e.sendResponseHeaders(200,2);e.getResponseBody().write("{}".getBytes());e.close();});server.start();
  try{var auth=mock(AuthorizationService.class);var tickets=mock(ServiceCallAuthorizer.class);when(tickets.issue(any(),anyString(),anyString(),isNull(),anyString())).thenReturn("opaque-synthetic-ticket");
   when(auth.gateAll(any(),anyList(),any(),isNull(),any())).thenAnswer(call->{Object value=((Supplier<?>)call.getArgument(4)).get();if(call.getArgument(2)==Phase.RESULT_PUBLISH){gateReached.set(true);if(cancel)cancelled.set(true);else {long end=System.nanoTime()+Duration.ofMillis(3500).toNanos();while(System.nanoTime()<end)java.util.concurrent.locks.LockSupport.parkNanos(1_000_000);}}return value;});
   var client=new ScopedKnowledgeClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),"synthetic-worker-budget-aB9_xY7-kL5_mN3-pQ1-rS8_tU6",tickets,auth);
   var failure=assertThrows(SecurityFailure.class,()->client.exchange(new ActorRef("subject","tenant","session",1),"GET","/ai/learning/knowledge/documents",null,new byte[0],Duration.ofSeconds(3),cancelled::get,java.util.List.of(),null));
   assertTrue(gateReached.get());assertEquals(1,calls.get());assertEquals(cancel?"KNOWLEDGE_CANCELLED":"KNOWLEDGE_WORKER_TIMEOUT",failure.code());
  }finally{server.stop(0);}
 }
}
