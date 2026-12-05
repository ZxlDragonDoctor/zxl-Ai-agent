package com.zxl.zxlaiagent.artifact.runtime;
import com.zxl.zxlaiagent.security.ActorRef;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ArtifactRuntimeWorkerTest {
 @TempDir Path directory;ArtifactRuntimeWorker worker;
 final String token="abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_";
 final HttpClient http=HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(2)).build();
 final ArtifactRuntimeAuthority authority=mock(ArtifactRuntimeAuthority.class);
 ArtifactRuntimeProtocol.Request request(){return new ArtifactRuntimeProtocol.Request(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),ArtifactRuntimeProtocol.sha("fixture".getBytes(StandardCharsets.UTF_8)),"c".repeat(43),3000);}
 URI start()throws Exception{
  Files.writeString(directory.resolve("artifact_bridge.py"),"import sys,json,os\nx=json.loads(sys.stdin.readline())\nassert not any(k in os.environ for k in ['LESSON12_DB_PASSWORD','SPRING_AI_DASHSCOPE_API_KEY','LESSON17_INTERNAL_SERVICE_TOKEN'])\nprint('{\"type\":\"QUEUED\"}',flush=True)\nprint('{\"type\":\"READY\"}',flush=True)\nc=json.loads(sys.stdin.readline())\nprint(json.dumps(dict(type='RESULT',excerpt='fixture',truncated=False,cleanupConfirmed=True) if c['type']=='GO' else dict(type='FAILED',code='CANCELLED',cleanupConfirmed=True)),flush=True)\n");
  worker=new ArtifactRuntimeWorker(authority,new ArtifactProcessSupervisor(directory,System.getenv().getOrDefault("PYTHON_TEST_EXECUTABLE","python")),token);return URI.create("http://127.0.0.1:"+worker.start(0)+ArtifactRuntimeProtocol.PATH);
 }
 HttpRequest post(URI uri,byte[] body){return HttpRequest.newBuilder(uri).timeout(java.time.Duration.ofSeconds(8)).header("X-Internal-Service-Token",token).header("X-Service-Call","test-ticket").POST(HttpRequest.BodyPublishers.ofByteArray(body)).build();}
 @AfterEach void stop(){if(worker!=null)worker.close();}
 @Test void realLoopbackStreamsBoundFramesOnlyAfterAuthorityAndExactCleanResult()throws Exception{
  var request=request();var actor=new ActorRef("subject","tenant","session",1);when(authority.admit(anyString(),any(),eq(request))).thenReturn(new ArtifactRuntimeAuthority.Admission(actor,"fixture".getBytes(StandardCharsets.UTF_8)));
  doAnswer(call->{((Runnable)call.getArgument(2)).run();return null;}).when(authority).dispatch(eq(actor),eq(request),any());
  var response=http.send(post(start(),ArtifactRuntimeProtocol.JSON.writeValueAsBytes(request)),HttpResponse.BodyHandlers.ofString());
  assertEquals(200,response.statusCode());var frames=response.body().lines().map(line->{try{return ArtifactRuntimeProtocol.JSON.readTree(line);}catch(Exception e){throw new AssertionError(e);}}).toList();
  assertEquals(List.of("QUEUED","DISPATCHED","RESULT"),frames.stream().map(n->n.path("type").asText()).toList());assertTrue(frames.get(2).path("cleanupConfirmed").asBoolean());for(var frame:frames){assertEquals(request.executionId().toString(),frame.path("executionId").asText());assertEquals(request.inputSha256(),frame.path("inputSha256").asText());assertFalse(frame.has("cancelSecret"));}
  verify(authority).confirmCleanup(request);verify(authority).checkPublish(actor,request);
 }
 @Test void cleanupCapabilityCancelsMatchingJobWithoutActorTicketAndCannotReadResult()throws Exception{
  var request=request();var actor=new ActorRef("subject","tenant","session",1);var ready=new CountDownLatch(1);var release=new CountDownLatch(1);
  when(authority.admit(anyString(),any(),eq(request))).thenReturn(new ArtifactRuntimeAuthority.Admission(actor,"fixture".getBytes(StandardCharsets.UTF_8)));
  doAnswer(call->{ready.countDown();assertTrue(release.await(3,TimeUnit.SECONDS));((Runnable)call.getArgument(2)).run();return null;}).when(authority).dispatch(eq(actor),eq(request),any());
  URI uri=start();var response=http.sendAsync(post(uri,ArtifactRuntimeProtocol.JSON.writeValueAsBytes(request)),HttpResponse.BodyHandlers.ofString());assertTrue(ready.await(3,TimeUnit.SECONDS));
  URI cancel=URI.create(uri+"/"+request.executionId()+"/cancel");
  var wrong=http.send(HttpRequest.newBuilder(cancel).header("X-Internal-Service-Token",token).header("X-Artifact-Cleanup","wrong").POST(HttpRequest.BodyPublishers.noBody()).build(),HttpResponse.BodyHandlers.ofString());assertEquals(404,wrong.statusCode());
  var stopped=http.send(HttpRequest.newBuilder(cancel).header("X-Internal-Service-Token",token).header("X-Artifact-Cleanup",request.cancelSecret()).POST(HttpRequest.BodyPublishers.noBody()).build(),HttpResponse.BodyHandlers.ofString());assertEquals(202,stopped.statusCode());assertEquals("",stopped.body());release.countDown();
  String body=response.get(5,TimeUnit.SECONDS).body();assertFalse(body.contains("\"type\":\"RESULT\""));assertTrue(body.contains("\"type\":\"FAILED\""));verify(authority,never()).checkPublish(any(),any());
 }
 @Test void missingInfrastructureHeaderAndExtraInputFieldsNeverReachAuthority()throws Exception{
  URI uri=start();var unauth=http.send(HttpRequest.newBuilder(uri).POST(HttpRequest.BodyPublishers.ofString("{}")).build(),HttpResponse.BodyHandlers.ofString());assertEquals(401,unauth.statusCode());
  var node=ArtifactRuntimeProtocol.JSON.valueToTree(request());((com.fasterxml.jackson.databind.node.ObjectNode)node).put("rawinput","never accepted");var response=http.send(post(uri,ArtifactRuntimeProtocol.JSON.writeValueAsBytes(node)),HttpResponse.BodyHandlers.ofString());assertEquals(400,response.statusCode());verifyNoInteractions(authority);
 }
 @Test void revokedPublishKeepsAlreadyConfirmedCleanupButNeverResultBody()throws Exception{
  var request=request();var actor=new ActorRef("subject","tenant","session",1);when(authority.admit(anyString(),any(),eq(request))).thenReturn(new ArtifactRuntimeAuthority.Admission(actor,"fixture".getBytes(StandardCharsets.UTF_8)));doAnswer(c->{((Runnable)c.getArgument(2)).run();return null;}).when(authority).dispatch(eq(actor),eq(request),any());doThrow(new com.zxl.zxlaiagent.security.SecurityFailure("ACTION_DENIED",403)).when(authority).checkPublish(actor,request);
  String response=http.send(post(start(),ArtifactRuntimeProtocol.JSON.writeValueAsBytes(request)),HttpResponse.BodyHandlers.ofString()).body();var last=ArtifactRuntimeProtocol.JSON.readTree(response.lines().reduce((a,b)->b).orElseThrow());assertEquals("FAILED",last.path("type").asText());assertTrue(last.path("cleanupConfirmed").asBoolean());assertFalse(response.contains("fixture"));verify(authority).confirmCleanup(request);
 }
 @Test void failedCleanupPersistenceDoesNotFabricateConfirmation()throws Exception{
  var request=request();var actor=new ActorRef("subject","tenant","session",1);when(authority.admit(anyString(),any(),eq(request))).thenReturn(new ArtifactRuntimeAuthority.Admission(actor,"fixture".getBytes(StandardCharsets.UTF_8)));doAnswer(c->{((Runnable)c.getArgument(2)).run();return null;}).when(authority).dispatch(eq(actor),eq(request),any());doThrow(new IllegalStateException("unavailable")).when(authority).confirmCleanup(request);
  String response=http.send(post(start(),ArtifactRuntimeProtocol.JSON.writeValueAsBytes(request)),HttpResponse.BodyHandlers.ofString()).body();var last=ArtifactRuntimeProtocol.JSON.readTree(response.lines().reduce((a,b)->b).orElseThrow());assertEquals("FAILED",last.path("type").asText());assertFalse(last.path("cleanupConfirmed").asBoolean());assertFalse(response.contains("fixture"));verify(authority,never()).checkPublish(any(),any());
 }
}
