package com.zxl.zxlaiagent.artifact.client;

import com.sun.net.httpserver.*;
import com.zxl.zxlaiagent.security.*;
import com.zxl.zxlaiagent.security.execution.OperationBoundary;
import com.zxl.zxlaiagent.artifact.runtime.ArtifactRuntimeProtocol;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

class ArtifactRuntimeClientTest {
 HttpServer server; final ExecutorService threads=Executors.newCachedThreadPool();
 final String token="0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ_";
 final ActorRef actor=new ActorRef("subject","tenant","session",1);
 final ServiceCallAuthorizer tickets=mock(ServiceCallAuthorizer.class);
 final byte[] input="企业知识🙂学习".getBytes(StandardCharsets.UTF_8);
 final ArtifactGateway.Work work=new ArtifactGateway.Work(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),ArtifactRuntimeProtocol.sha(input),input);
 final AtomicReference<ArtifactRuntimeProtocol.Request> captured=new AtomicReference<>();
 @BeforeEach void setup()throws Exception {server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);server.setExecutor(threads);when(tickets.issue(any(),anyString(),anyString(),any(),anyString())).thenReturn("opaque-ticket");}
 @AfterEach void close(){server.stop(0);threads.shutdownNow();}
 ArtifactRuntimeClient client(){return new ArtifactRuntimeClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),token,tickets);}
 void response(HttpExchange x,String suffix)throws Exception {
  byte[] body=x.getRequestBody().readAllBytes();var request=ArtifactRuntimeProtocol.parse(body);captured.set(request);
  assertEquals(5000,request.budgetMs());
  assertEquals("opaque-ticket",x.getRequestHeaders().getFirst("X-Service-Call"));assertEquals(token,x.getRequestHeaders().getFirst("X-Internal-Service-Token"));
  assertFalse(new String(body,StandardCharsets.UTF_8).contains("企业"));
  verify(tickets).issue(actor,"artifact-runtime","artifact.executeOwn",new ResourceRef("artifact",work.inputId().toString()),ServiceCallAuthorizer.requestHash("POST",ArtifactRuntimeProtocol.PATH,body));
  x.getResponseHeaders().set("Content-Type","application/x-ndjson; charset=utf-8");x.sendResponseHeaders(200,0);
  for(String type:List.of("QUEUED","DISPATCHED")){x.getResponseBody().write(frame(type,Map.of()));x.getResponseBody().flush();}
  x.getResponseBody().write(frame("RESULT",Map.of("excerpt",new String(input,StandardCharsets.UTF_8),"truncated",false,"cleanupConfirmed",true)));
  x.getResponseBody().write(suffix.getBytes(StandardCharsets.UTF_8));x.close();
 }
 byte[] frame(String type,Map<String,Object> extras)throws Exception{var row=new LinkedHashMap<String,Object>();row.put("type",type);row.put("executionId",work.executionId());row.put("inputSha256",work.inputSha256());row.putAll(extras);return (ArtifactRuntimeProtocol.JSON.writeValueAsString(row)+"\n").getBytes(StandardCharsets.UTF_8);}
 @Test void actualStreamingStagesAndResultOnlyAfterEof()throws Exception {
  server.createContext(ArtifactRuntimeProtocol.PATH,x->{try{response(x,"");}catch(Exception e){throw new RuntimeException(e);}});server.start();
  var stages=new ArrayList<ArtifactGateway.Stage>();var result=client().execute(actor,work,Duration.ofSeconds(5),OperationBoundary.unrestricted(),stages::add);
  assertEquals(new String(input,StandardCharsets.UTF_8),result.excerpt());assertTrue(result.cleanupConfirmed());assertEquals(List.of(ArtifactGateway.Stage.QUEUED,ArtifactGateway.Stage.DISPATCHED),stages);
 }
 @Test void rejectsTrailingDataEvenAfterValidResult()throws Exception {
  server.createContext(ArtifactRuntimeProtocol.PATH,x->{try{response(x,"{\"type\":\"RESULT\"}\n");}catch(Exception e){throw new RuntimeException(e);}});server.start();
  assertThrows(ArtifactGateway.Failure.class,()->client().execute(actor,work,Duration.ofSeconds(5),OperationBoundary.unrestricted(),s->{}));
 }
 @Test void cancellationUsesCleanupCapabilityAfterQueuedAndDoesNotRetry()throws Exception {
  var queued=new CountDownLatch(1);var stopped=new CountDownLatch(1);var cancelled=new AtomicBoolean();var requests=new AtomicInteger();
  server.createContext(ArtifactRuntimeProtocol.PATH,x->{try{
   if(x.getRequestURI().getPath().endsWith("/cancel")){assertEquals(captured.get().cancelSecret(),x.getRequestHeaders().getFirst("X-Artifact-Cleanup"));assertNull(x.getRequestHeaders().getFirst("X-Service-Call"));assertEquals(0,x.getRequestBody().readAllBytes().length);stopped.countDown();x.sendResponseHeaders(202,-1);x.close();return;}
   requests.incrementAndGet();captured.set(ArtifactRuntimeProtocol.parse(x.getRequestBody().readAllBytes()));x.getResponseHeaders().set("Content-Type","application/x-ndjson");x.sendResponseHeaders(200,0);x.getResponseBody().write(frame("QUEUED",Map.of()));x.getResponseBody().flush();queued.countDown();stopped.await(3,TimeUnit.SECONDS);x.close();
  }catch(Exception e){throw new RuntimeException(e);}});server.start();
  OperationBoundary local=new OperationBoundary(){public void check(Phase p){if(cancelled.get())throw new IllegalStateException("closed");}public <T>T start(Phase p,java.util.function.Supplier<T>s){check(p);return s.get();}};
  var future=threads.submit(()->assertThrows(ArtifactGateway.Failure.class,()->client().execute(actor,work,Duration.ofSeconds(5),local,s->{})));
  assertTrue(queued.await(2,TimeUnit.SECONDS));cancelled.set(true);var failure=future.get(3,TimeUnit.SECONDS);assertEquals(ArtifactGateway.FailureCode.CANCELLED,failure.code());assertFalse(failure.cleanupConfirmed());assertTrue(stopped.await(2,TimeUnit.SECONDS));assertEquals(1,requests.get());
 }
 @Test void rejectsNonLoopbackOriginBeforeNetwork(){assertThrows(IllegalArgumentException.class,()->new ArtifactRuntimeClient(URI.create("http://example.com:80"),token,tickets));}
 @Test void invalidIdentifiersCannotConsumeGlobalCapacity()throws Exception {
  var gateway=client();
  for(int i=0;i<8;i++)assertThrows(IllegalArgumentException.class,()->gateway.execute(actor,
    new ArtifactGateway.Work(null,work.runId(),work.inputId(),work.inputSha256(),input),
    Duration.ofSeconds(5),OperationBoundary.unrestricted(),s->{}));
  server.createContext(ArtifactRuntimeProtocol.PATH,x->{try{response(x,"");}catch(Exception e){throw new RuntimeException(e);}});server.start();
  assertTrue(gateway.execute(actor,work,Duration.ofSeconds(5),OperationBoundary.unrestricted(),s->{}).cleanupConfirmed());
 }
}
