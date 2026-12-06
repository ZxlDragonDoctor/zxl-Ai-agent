package com.zxl.zxlaiagent.artifact.answer;
import com.sun.net.httpserver.*;
import com.zxl.zxlaiagent.agent.stream.DashScopeAgentStreamer;
import com.zxl.zxlaiagent.security.*;
import com.zxl.zxlaiagent.security.execution.OperationBoundary;
import com.zxl.zxlaiagent.usage.ModelCallBudget;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.Supplier;
import static org.junit.jupiter.api.Assertions.*;

/** Real loopback SSE transport; no provider, PG, Docker or credentials. */
class FileArtifactModelHttpTest {
 @Test void actualTransportHasNoToolsAndUsageIsAccountedOutsideAdmission()throws Exception{
  var json=new ObjectMapper();var captured=new AtomicReference<String>();var held=new AtomicBoolean();var observedLocked=new AtomicBoolean();var finished=new AtomicReference<Long>();var reserve=new AtomicInteger();var dispatch=new AtomicInteger();
  var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  server.createContext("/chat/completions",exchange->{captured.set(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));observedLocked.set(held.get());exchange.getResponseHeaders().set("Content-Type","text/event-stream");exchange.sendResponseHeaders(200,0);String frames="data: {\"choices\":[{\"index\":0,\"delta\":{\"content\":\"Pending [F1]\"},\"finish_reason\":null}]}\n\ndata: {\"choices\":[{\"index\":0,\"delta\":{},\"finish_reason\":\"stop\"}],\"usage\":{\"prompt_tokens\":3,\"completion_tokens\":2,\"total_tokens\":5}}\n\ndata: [DONE]\n\n";exchange.getResponseBody().write(frames.getBytes(StandardCharsets.UTF_8));exchange.close();});server.start();
  ModelCallBudget budget=()->{assertFalse(held.get());reserve.incrementAndGet();return new ModelCallBudget.Reservation(){public void dispatch(){assertFalse(held.get());dispatch.incrementAndGet();}public void finish(Long total){assertFalse(held.get());finished.set(total);}};};
  OperationBoundary boundary=new OperationBoundary(){public void check(Phase p){}public <T>T start(Phase p,Supplier<T> action){held.set(true);try{return action.get();}finally{held.set(false);}}};
  try{var streamer=new DashScopeAgentStreamer(json,"fixture-not-a-secret","http://127.0.0.1:"+server.getAddress().getPort(),"qwen-plus",false,0);var model=new StreamingFileArtifactModel(streamer,()->budget,null);var evidence=new FileArtifactEvidence("FILE_ARTIFACT","F1",FileArtifactEvidence.sha("policy".getBytes(StandardCharsets.UTF_8)),false,"policy");assertEquals("Pending [F1]",model.answer("question",evidence,Duration.ofSeconds(5),()->false,boundary));var request=json.readTree(captured.get());assertFalse(request.has("tools"));assertEquals(1,reserve.get());assertEquals(1,dispatch.get());assertEquals(5L,finished.get());assertFalse(observedLocked.get());}finally{server.stop(0);}
 }
 @Test void deadlineCancelsIncompleteRealSseWithoutReturningPartialText()throws Exception{
  var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);var executor=Executors.newSingleThreadExecutor();server.setExecutor(executor);
  server.createContext("/chat/completions",exchange->{exchange.getResponseHeaders().set("Content-Type","text/event-stream");exchange.sendResponseHeaders(200,0);exchange.getResponseBody().write("data: {\"choices\":[{\"delta\":{\"content\":\"late\"}}]}\n\n".getBytes(StandardCharsets.UTF_8));exchange.getResponseBody().flush();try{Thread.sleep(1000);}catch(InterruptedException ignored){}exchange.close();});server.start();
  ModelCallBudget budget=()->new ModelCallBudget.Reservation(){public void dispatch(){}public void finish(Long total){}};
  try{var streamer=new DashScopeAgentStreamer(new ObjectMapper(),"fixture-not-a-secret","http://127.0.0.1:"+server.getAddress().getPort(),"qwen-plus",false,0);var model=new StreamingFileArtifactModel(streamer,()->budget,null);var evidence=new FileArtifactEvidence("FILE_ARTIFACT","F1",FileArtifactEvidence.sha("policy".getBytes(StandardCharsets.UTF_8)),false,"policy");long start=System.nanoTime();assertThrows(java.util.concurrent.CancellationException.class,()->model.answer("question",evidence,Duration.ofMillis(150),()->false,OperationBoundary.unrestricted()));assertTrue(System.nanoTime()-start<TimeUnit.SECONDS.toNanos(2));}finally{server.stop(0);executor.shutdownNow();}
 }
}
