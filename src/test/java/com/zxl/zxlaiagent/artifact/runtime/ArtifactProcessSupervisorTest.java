package com.zxl.zxlaiagent.artifact.runtime;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.jupiter.api.Assertions.*;

class ArtifactProcessSupervisorTest {
 @TempDir Path directory;
 ArtifactRuntimeProtocol.Request request(){return new ArtifactRuntimeProtocol.Request(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),ArtifactRuntimeProtocol.sha("fixture".getBytes(StandardCharsets.UTF_8)),"x".repeat(43),1000);}
 ArtifactProcessSupervisor supervisor(String program)throws Exception{Files.writeString(directory.resolve("artifact_bridge.py"),program);return new ArtifactProcessSupervisor(directory, System.getenv().getOrDefault("PYTHON_TEST_EXECUTABLE","python"));}
 String prelude="import sys,json\nx=json.loads(sys.stdin.readline())\nprint('{\"type\":\"QUEUED\"}',flush=True)\nprint('{\"type\":\"READY\"}',flush=True)\ncmd=json.loads(sys.stdin.readline())\n";
 @Test void onlyAuthorizedReadyWritesGoAndConfirmedExactResultCanSucceed()throws Exception{
  var gate=new AtomicBoolean();var events=new ArrayList<String>();
  try(var supervisor=supervisor(prelude+"assert cmd=={'type':'GO'}\nprint(json.dumps(dict(type='RESULT',excerpt='fixture',truncated=False,cleanupConfirmed=True)),flush=True)\n")){
   var outcome=supervisor.execute(request(),"fixture".getBytes(StandardCharsets.UTF_8),new ArtifactProcessSupervisor.Job(),go->{gate.set(true);go.run();},events::add);
   assertTrue(gate.get());assertTrue(outcome.success());assertTrue(outcome.cleanupConfirmed());assertEquals(List.of("QUEUED","DISPATCHED"),events);
  }
 }
 @Test void deniedReadyCancelsWithoutGoAndRetainsOnlyCleanupAcknowledgement()throws Exception{
  try(var supervisor=supervisor(prelude+"assert cmd=={'type':'CANCEL'}\nprint(json.dumps(dict(type='FAILED',code='CANCELLED',cleanupConfirmed=True)),flush=True)\n")){
   var outcome=supervisor.execute(request(),"fixture".getBytes(StandardCharsets.UTF_8),new ArtifactProcessSupervisor.Job(),go->{throw new IllegalStateException("denied");},event->{});
   assertFalse(outcome.success());assertTrue(outcome.cleanupConfirmed());assertNull(outcome.excerpt());
  }
 }
 @Test void eofOrForgedResultNeverProvesCleanupOrSuccess()throws Exception{
  try(var supervisor=supervisor(prelude+"sys.exit(0)\n")){
   var outcome=supervisor.execute(request(),"fixture".getBytes(StandardCharsets.UTF_8),new ArtifactProcessSupervisor.Job(),Runnable::run,event->{});
   assertFalse(outcome.success());assertFalse(outcome.cleanupConfirmed());
  }
 }
 @Test void deadlineSendsCancelAndSuppressesTheResultEvenWhenCleanupIsAcknowledged()throws Exception{
  try(var supervisor=supervisor(prelude+"assert cmd=={'type':'GO'}\nassert json.loads(sys.stdin.readline())=={'type':'CANCEL'}\nprint(json.dumps(dict(type='FAILED',code='CANCELLED',cleanupConfirmed=True)),flush=True)\n")){
   var outcome=supervisor.execute(request(),"fixture".getBytes(StandardCharsets.UTF_8),new ArtifactProcessSupervisor.Job(),Runnable::run,event->{});
   assertFalse(outcome.success());assertTrue(outcome.cleanupConfirmed());assertNull(outcome.excerpt());
  }
 }
 @Test void unconfirmedCleanupCannotReturnAnOtherwiseExactExcerpt()throws Exception{
  try(var supervisor=supervisor(prelude+"print(json.dumps(dict(type='RESULT',excerpt='fixture',truncated=False,cleanupConfirmed=False)),flush=True)\n")){
   var outcome=supervisor.execute(request(),"fixture".getBytes(StandardCharsets.UTF_8),new ArtifactProcessSupervisor.Job(),Runnable::run,event->{});
   assertFalse(outcome.success());assertFalse(outcome.cleanupConfirmed());assertNull(outcome.excerpt());
  }
 }
 @Test void malformedProtocolCancelsAndStillWaitsForCleanupAcknowledgement()throws Exception{
  try(var supervisor=supervisor(prelude+"print('not-json',flush=True)\nassert json.loads(sys.stdin.readline())=={'type':'CANCEL'}\nprint(json.dumps(dict(type='FAILED',code='INVALID_PROTOCOL',cleanupConfirmed=True)),flush=True)\n")){
   var outcome=supervisor.execute(request(),"fixture".getBytes(StandardCharsets.UTF_8),new ArtifactProcessSupervisor.Job(),Runnable::run,event->{});
   assertFalse(outcome.success());assertTrue(outcome.cleanupConfirmed());assertNull(outcome.excerpt());
  }
 }
 @Test void processEnvironmentExcludesDatabaseModelAndCleanupSecrets(){
  var env=ArtifactProcessSupervisor.childEnvironment(Map.of("PATH","safe","LESSON18_RUNTIME_DB","/tmp/control.sqlite3","LESSON12_DB_PASSWORD","never","SPRING_AI_DASHSCOPE_API_KEY","never","X-Service-Call","never","cancelSecret","never"));
  assertEquals(Set.of("PATH","LESSON18_RUNTIME_DB","PYTHONIOENCODING"),env.keySet());
 }
}
