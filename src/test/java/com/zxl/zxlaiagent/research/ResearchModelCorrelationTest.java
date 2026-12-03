package com.zxl.zxlaiagent.research;

import ch.qos.logback.classic.*;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.zxl.zxlaiagent.agent.stream.DashScopeAgentStreamer;
import com.zxl.zxlaiagent.knowledge.gateway.ScopedKnowledgeClient;
import com.zxl.zxlaiagent.knowledge.mcp.*;
import com.zxl.zxlaiagent.security.*;
import org.junit.jupiter.api.Test;
import org.slf4j.*;
import java.net.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ResearchModelCorrelationTest {
 private static final Duration LIMIT=Duration.ofSeconds(8);
 private static final String A=UUID.randomUUID().toString(),B=UUID.randomUUID().toString(),TASK=UUID.randomUUID().toString();
 private static class Logs extends AppenderBase<ILoggingEvent> implements AutoCloseable {
  final List<ILoggingEvent> events=new CopyOnWriteArrayList<>();final ch.qos.logback.classic.Logger logger;
  Logs(Class<?> type){logger=(ch.qos.logback.classic.Logger)LoggerFactory.getLogger(type);start();logger.addAppender(this);}
  protected void append(ILoggingEvent e){e.prepareForDeferredProcessing();events.add(e);}
  public void close(){logger.detachAppender(this);stop();}
 }
 private ScopedResearchFactory factory(DashScopeAgentStreamer streamer){
  var auth=mock(AuthorizationService.class);
  when(auth.gateAll(any(),anyList(),any(),any(),any())).thenAnswer(i->((Supplier<?>)i.getArgument(4)).get());
  var mcp=mock(FormalKnowledgeMcpClient.class);
  when(mcp.discover(any(),any())).thenReturn(List.of(new FormalKnowledgeMcpClient.DiscoveredTool("fixture","fixture",FormalKnowledgeMcpProtocol.EXPOSED_NAME,"v2","x","x",FormalKnowledgeMcpProtocol.modelDefinition())));
  return new ScopedResearchFactory(mcp,mock(ScopedKnowledgeClient.class),streamer,auth);
 }
 private ResearchRunner scoped(ScopedResearchFactory f,String run,boolean skill){var actor=new ActorRef("fixture","tenant","user",1);return skill?f.createForSkill(actor,run,List.of()):f.create(actor,run);}
 @Test void formalFactoryBindsRunEvenWhenEntryMdcWasNeverSetAndRestoresCaller(){
  var prior=MDC.getCopyOfContextMap();
  try(var logs=new Logs(ResearchRunner.class)){
   MDC.clear();assertThrows(IllegalArgumentException.class,()->scoped(factory(mock(DashScopeAgentStreamer.class)),A,false).run("",LIMIT,()->false,e->{}));
   assertEquals(A,logs.events.get(0).getMDCPropertyMap().get("agentRunId"));assertNull(MDC.getCopyOfContextMap());
   for(boolean skill:List.of(false,true)){
    MDC.clear();MDC.put("agentRunId","forged-secret");MDC.put("agentTaskId","bad-secret-task");MDC.put("private","secret");var before=MDC.getCopyOfContextMap();
    assertThrows(IllegalArgumentException.class,()->scoped(factory(mock(DashScopeAgentStreamer.class)),A,skill).run("",LIMIT,()->false,e->{}));
    var event=logs.events.get(logs.events.size()-1);assertEquals(A,event.getMDCPropertyMap().get("agentRunId"));assertEquals("non-uuid",event.getMDCPropertyMap().get("agentTaskId"));assertTrue(event.getFormattedMessage().contains("runId="+A));assertTrue(event.getFormattedMessage().contains("taskId=non-uuid"));assertFalse(event.getFormattedMessage().contains("secret"));assertEquals(before,MDC.getCopyOfContextMap());
   }
   MDC.clear();assertThrows(IllegalArgumentException.class,()->scoped(factory(mock(DashScopeAgentStreamer.class)),"unsafe\nrun",false).run("",LIMIT,()->false,e->{}));
   assertEquals("non-uuid",logs.events.get(logs.events.size()-1).getMDCPropertyMap().get("agentRunId"));assertNull(MDC.getCopyOfContextMap());
  }finally{restore(prior);}
 }
 @Test void safeModelFailureMessageIncludesOnlyNormalizedDiagnosticIds(){
  var previous=MDC.getCopyOfContextMap();
  try(var logs=new Logs(StreamingResearchModel.class)){
   MDC.put("agentRunId",A);MDC.put("agentTaskId","injected\nsecret");
   var streamer=mock(DashScopeAgentStreamer.class);when(streamer.stream(anyString(),anyList(),any(),any(),any())).thenThrow(new IllegalStateException("private-question-secret"));
   assertThrows(IllegalStateException.class,()->new StreamingResearchModel(streamer).select("private-question-secret",List.of(),LIMIT,()->false));
   var text=logs.events.get(0).getFormattedMessage();assertTrue(text.contains("runId="+A));assertTrue(text.contains("taskId=non-uuid"));assertFalse(text.contains("secret"));
  }finally{restore(previous);}
 }
 @Test void realTransportLogsKeepConcurrentRunsSeparateThenUnboundCallHasNoIdentity()throws Exception{
  var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);var http=Executors.newCachedThreadPool();server.setExecutor(http);var both=new CountDownLatch(2);
  server.createContext("/chat/completions",e->{e.getRequestBody().readAllBytes();both.countDown();try{both.await(5,TimeUnit.SECONDS);}catch(InterruptedException x){Thread.currentThread().interrupt();}e.getResponseHeaders().set("Content-Type","text/event-stream");e.sendResponseHeaders(200,0);e.getResponseBody().write("data: {\"choices\":[{\"delta\":{\"content\":\"fixture\"},\"finish_reason\":\"stop\"}]}\n\ndata: [DONE]\n\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));e.close();});server.start();
  var callers=Executors.newFixedThreadPool(2);
  try(var logs=new Logs(DashScopeAgentStreamer.class)){
   var streamer=new DashScopeAgentStreamer(new ObjectMapper(),"synthetic","http://127.0.0.1:"+server.getAddress().getPort(),"fixture",false,0);var f=factory(streamer);
   var futures=new ArrayList<Future<?>>();
   for(String run:List.of(A,B))futures.add(callers.submit(()->{MDC.put("agentRunId","forged");MDC.put("agentTaskId",TASK);MDC.put("private","never-copy");var before=MDC.getCopyOfContextMap();try{assertThrows(IllegalStateException.class,()->scoped(f,run,run.equals(B)).run("q",LIMIT,()->false,e->{}));assertEquals(before,MDC.getCopyOfContextMap());}finally{MDC.clear();}}));
   for(var future:futures)future.get(12,TimeUnit.SECONDS);
   var actual=logs.events.stream().filter(e->e.getFormattedMessage().startsWith("Model transport timing ")).toList();assertEquals(2,actual.size());assertEquals(Set.of(A,B),actual.stream().map(e->e.getMDCPropertyMap().get("agentRunId")).collect(java.util.stream.Collectors.toSet()));
   for(var e:actual){assertEquals(TASK,e.getMDCPropertyMap().get("agentTaskId"));assertFalse(e.getMDCPropertyMap().containsKey("private"));assertTrue(e.getFormattedMessage().contains("runId="+e.getMDCPropertyMap().get("agentRunId")));}
   var gateway=new ResearchRunner.Gateway(){public List<ResearchRunner.Tool> discover(Duration d,java.util.function.BooleanSupplier c){return List.of(new ResearchRunner.Tool("knowledge__knowledge_lookup_v1","fixture","{\"type\":\"object\"}"));}public String call(String n,String a,Duration d,java.util.function.BooleanSupplier c){throw new AssertionError();}};
   var prior=MDC.getCopyOfContextMap();try{MDC.clear();assertThrows(IllegalStateException.class,()->new ResearchRunner(gateway,new StreamingResearchModel(streamer), (h,d,c)->h).run("q",LIMIT,()->false,e->{}));}finally{restore(prior);}
   var last=logs.events.get(logs.events.size()-1);assertNull(last.getMDCPropertyMap().get("agentRunId"));assertNull(last.getMDCPropertyMap().get("agentTaskId"));
  }finally{callers.shutdownNow();server.stop(0);http.shutdownNow();}
 }
 @Test void cancellationRestoresCallerAndWorkerContext()throws Exception{
  bothWorkers(()->{MDC.clear();MDC.put("private","worker-before");});
  var entered=new CountDownLatch(1);var exited=new CountDownLatch(1);var cancelled=new AtomicBoolean();
  var streamer=mock(DashScopeAgentStreamer.class);
  when(streamer.stream(anyString(),anyList(),any(),any(),any(),any(com.zxl.zxlaiagent.security.execution.OperationBoundary.class))).thenAnswer(i->{assertEquals(A,MDC.get("agentRunId"));assertNull(MDC.get("private"));entered.countDown();try{Thread.sleep(10000);}finally{exited.countDown();}return null;});
  var callers=Executors.newSingleThreadExecutor();
  try{
   var result=callers.submit(()->{MDC.put("private","caller");var before=MDC.getCopyOfContextMap();try{assertThrows(CancellationException.class,()->scoped(factory(streamer),A,true).run("q",LIMIT,cancelled::get,e->{}));assertEquals(before,MDC.getCopyOfContextMap());}finally{MDC.clear();}});
   assertTrue(entered.await(5,TimeUnit.SECONDS));cancelled.set(true);result.get(5,TimeUnit.SECONDS);assertTrue(exited.await(5,TimeUnit.SECONDS));
   bothWorkers(()->{assertEquals(Map.of("private","worker-before"),MDC.getCopyOfContextMap());});
  }finally{callers.shutdownNow();bothWorkers(MDC::clear);}
 }
 @Test void successfulSelectionAnswerAndJudgeShareIdentityAndRestoreBothThreads()throws Exception{
  bothWorkers(()->{MDC.clear();MDC.put("private","worker-success-before");});
  var previous=MDC.getCopyOfContextMap();var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);var count=new java.util.concurrent.atomic.AtomicInteger();
  server.createContext("/chat/completions",e->{
   e.getRequestBody().readAllBytes();int n=count.incrementAndGet();
   Object delta=n==1?Map.of("tool_calls",List.of(Map.of("index",0,"id","fixture-call","function",Map.of("name",FormalKnowledgeMcpProtocol.EXPOSED_NAME,"arguments","{\"query\":\"VPN401\"}")))):Map.of("content",n==2?"fixture answer [C1]":"{\"assessments\":[{\"id\":\"S1\",\"support\":\"SUPPORTED\",\"reason\":\"fixture\"}]}");
   String data=com.zxl.zxlaiagent.tools.support.ToolResults.json(Map.of("choices",List.of(Map.of("delta",delta,"finish_reason",n==1?"tool_calls":"stop"))));
   e.getResponseHeaders().set("Content-Type","text/event-stream");e.sendResponseHeaders(200,0);e.getResponseBody().write(("data: "+data+"\n\ndata: [DONE]\n\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));e.close();
  });server.start();
  try(var logs=new Logs(DashScopeAgentStreamer.class);var runnerLogs=new Logs(ResearchRunner.class)){
   var streamer=new DashScopeAgentStreamer(new ObjectMapper(),"synthetic","http://127.0.0.1:"+server.getAddress().getPort(),"fixture",false,0);
   var model=new StreamingResearchModel(streamer,com.zxl.zxlaiagent.security.execution.OperationBoundary.unrestricted()).forSkillAdvice();
   var gateway=new ResearchRunner.Gateway(){
    public List<ResearchRunner.Tool> discover(Duration d,java.util.function.BooleanSupplier c){return List.of(new ResearchRunner.Tool(FormalKnowledgeMcpProtocol.EXPOSED_NAME,"lookup",FormalKnowledgeMcpProtocol.MODEL_SCHEMA));}
    public String call(String name,String args,Duration d,java.util.function.BooleanSupplier c){return "{\"success\":true,\"code\":\"OK\",\"message\":\"fixture\",\"data\":{\"hits\":[{\"documentId\":\"fixture\",\"revisionId\":\"v1\",\"chunkId\":\"c1\",\"startLine\":1,\"endLine\":1,\"text\":\"fixture evidence\"}]}}";}
   };
   var runner=ResearchRunner.authorizedSkill(gateway,model,(hits,d,c)->hits,com.zxl.zxlaiagent.security.execution.OperationBoundary.unrestricted(),model).withDiagnosticRun(A);
   MDC.clear();MDC.put("agentRunId","outer-forged");MDC.put("agentTaskId",TASK);MDC.put("private","caller-before");var before=MDC.getCopyOfContextMap();
   assertTrue(runner.run("VPN401",LIMIT,()->false,e->{}).contains("fixture answer [C1]"));assertEquals(before,MDC.getCopyOfContextMap());assertEquals(3,count.get());
   var timings=logs.events.stream().filter(e->e.getFormattedMessage().startsWith("Model transport timing ")).toList();assertEquals(3,timings.size());
   for(var event:timings){assertTrue(event.getFormattedMessage().contains("runId="+A));assertTrue(event.getFormattedMessage().contains("taskId="+TASK));assertFalse(event.getMDCPropertyMap().containsKey("private"));}
   String handoff=runnerLogs.events.stream().map(ILoggingEvent::getFormattedMessage).filter(s->s.startsWith("Research answer handoff ")).findFirst().orElseThrow();assertTrue(handoff.contains("runId="+A));assertTrue(handoff.contains("taskId="+TASK));
   bothWorkers(()->assertEquals(Map.of("private","worker-success-before"),MDC.getCopyOfContextMap()));
  }finally{restore(previous);server.stop(0);bothWorkers(MDC::clear);}
 }
 private static void bothWorkers(Runnable action)throws Exception{
  var field=ResearchRunner.class.getDeclaredField("MODELS");field.setAccessible(true);var executor=(ExecutorService)field.get(null);var arrived=new CountDownLatch(2);
  var jobs=new ArrayList<Future<?>>();for(int i=0;i<2;i++)jobs.add(executor.submit(()->{arrived.countDown();try{if(!arrived.await(5,TimeUnit.SECONDS))throw new AssertionError("workers unavailable");}catch(InterruptedException e){Thread.currentThread().interrupt();throw new AssertionError(e);}action.run();}));
  for(var job:jobs)job.get(6,TimeUnit.SECONDS);
 }
 private static void restore(Map<String,String> map){if(map==null)MDC.clear();else MDC.setContextMap(map);}
}
