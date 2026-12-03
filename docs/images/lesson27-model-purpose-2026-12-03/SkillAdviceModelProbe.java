import com.fasterxml.jackson.databind.*;
import com.zxl.zxlaiagent.agent.stream.DashScopeAgentStreamer;
import com.zxl.zxlaiagent.research.StreamingResearchModel;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.tool.ToolCallback;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import java.io.*;

/** Private generation-only experiment; transport completion is not a quality judgment. */
public class SkillAdviceModelProbe {
 static final ObjectMapper JSON=new ObjectMapper();
 static final String MODEL="qwen3.7-plus-2026-05-26";
 static final String ENGLISH="SSO login reports SSO-401, my account is locked, and signing in again does not help. Give brief evidence-based next steps and a ticket draft requiring approval.";
 record Item(String id,String language,String question,List<JsonNode> evidence){}
 static String sha(byte[] bytes)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
 static List<Item> inputs(Path dataset)throws Exception{
  var root=JSON.readTree(Files.readAllBytes(dataset));if(!"research-full-candidates-v1".equals(root.path("schemaVersion").asText()))throw new IllegalArgumentException("DATASET_SCHEMA");
  List<Item> items=new ArrayList<>();
  for(String id:List.of("a-original","b-original")){
   JsonNode match=null;int count=0;for(var row:root.path("cases"))if(id.equals(row.path("id").asText())){match=row;count++;}
   if(count!=1||match==null||match.path("question").asText().isBlank()||!match.path("evidence").isArray()||match.path("evidence").isEmpty())throw new IllegalArgumentException("INPUT_REQUIRED");
   List<JsonNode> hits=new ArrayList<>();for(var hit:match.path("evidence")){for(String field:List.of("text","chunkId","documentId","revisionId"))if(hit.path(field).asText().isBlank())throw new IllegalArgumentException("EVIDENCE_REQUIRED");hits.add(hit);}
   items.add(new Item(id+"-zh","zh-CN",match.path("question").asText(),List.copyOf(hits)));
   items.add(new Item(id+"-en","en",ENGLISH,List.copyOf(hits)));
  }
  if(items.size()!=4)throw new IllegalArgumentException("FOUR_INPUTS_REQUIRED");return items;
 }
 static final class Capture extends DashScopeAgentStreamer {
  volatile ChatResponse response;volatile String system;volatile List<String> messages;
  Capture(String key){super(JSON,key,"https://dashscope.aliyuncs.com/compatible-mode/v1",MODEL,false,0);}
  @Override public ChatResponse stream(String s,List<Message> h,ToolCallback[] t,BiConsumer<String,String> d,BooleanSupplier c){
   system=s;messages=h.stream().map(Message::getText).toList();response=super.stream(s,h,t,d,c);return response;
  }
 }
 public static void main(String[] args){
  var stdout=System.out;var stderr=System.err;int code=1;
  try(var quiet=new PrintStream(OutputStream.nullOutputStream())){System.setOut(quiet);System.setErr(quiet);code=execute(args);System.setOut(stdout);System.setErr(stderr);stdout.println("compile".equals(args[0])?"FOUR_GENERATION_INPUTS_VALIDATED":"GENERATION_DIAGNOSTIC_RECORDED_PENDING_MANUAL_REVIEW");}
  catch(Throwable failure){System.setOut(stdout);System.setErr(stderr);stderr.println("GENERATION_PROBE_FAILED");}if(code!=0)System.exit(code);
 }
 static int execute(String[] args)throws Exception{
  if(args.length!=6||!Set.of("compile","run").contains(args[0]))throw new IllegalArgumentException("ARGS");
  List<Item> items=inputs(Path.of(args[1]));Map<String,String> hashes=new LinkedHashMap<>();
  for(String name:List.of("com/zxl/zxlaiagent/research/StreamingResearchModel","com/zxl/zxlaiagent/research/EvidenceEnvelope","com/zxl/zxlaiagent/agent/stream/DashScopeAgentStreamer")){
   byte[] disk=Files.readAllBytes(Path.of(args[3]).resolve(name+".class"));try(var loaded=SkillAdviceModelProbe.class.getClassLoader().getResourceAsStream(name+".class")){if(loaded==null||!Arrays.equals(disk,loaded.readAllBytes()))throw new IllegalArgumentException("CLASSPATH_MISMATCH");}hashes.put(name,sha(disk));
  }
  Path out=Path.of(args[2]);Files.createDirectory(out);byte[] data=JSON.writerWithDefaultPrettyPrinter().writeValueAsBytes(items);Files.write(out.resolve("inputs.json"),data,StandardOpenOption.CREATE_NEW);
  var report=new LinkedHashMap<String,Object>();report.put("model",MODEL);report.put("thinking",false);report.put("retries",0);report.put("jarSha256",args[5]);report.put("sourceCommit","d967cfa0c8c3317dd0770cd5f1082210deef6e04");report.put("classSha256",hashes);report.put("datasetSha256",sha(data));report.put("publicDatasetSha256",sha(Files.readAllBytes(Path.of(args[1]))));report.put("toolSourceSha256",sha(Files.readAllBytes(Path.of(args[4]))));report.put("semanticReview","PENDING_MANUAL_REVIEW");report.put("executionMode","private-generation-component-only");report.put("boundary","Only forSkillAdvice().answer is called. No selection, MCP, PG, approval, ledger or semantic judge. ANSWERED means transport/API completion, never a quality claim. Four fixed development inputs, not holdout; model availability is not established by compilation.");
  List<Map<String,Object>> results=new ArrayList<>();
  if("run".equals(args[0])){
   String key=System.getenv("SPRING_AI_DASHSCOPE_API_KEY");if(key==null||key.isBlank())throw new IllegalArgumentException("KEY_REQUIRED");
   for(var item:items){var row=new LinkedHashMap<String,Object>();row.put("id",item.id());row.put("input",item);row.put("model",MODEL);row.put("semanticReview","PENDING_MANUAL_REVIEW");var capture=new Capture(key);var model=new StreamingResearchModel(capture).forSkillAdvice();long start=System.nanoTime(),end=start+TimeUnit.SECONDS.toNanos(30);
    var executor=Executors.newSingleThreadExecutor(r->{var t=new Thread(r,"skill-advice-generation-probe");t.setDaemon(true);return t;});
    var future=executor.submit(()->model.answer(item.question(),item.evidence(),Duration.ofSeconds(30),()->System.nanoTime()>=end||Thread.currentThread().isInterrupted()));
    String status="FAILED";try{String answer=future.get(Math.max(1,end-System.nanoTime()),TimeUnit.NANOSECONDS);row.put("output",answer);status="ANSWERED";}catch(TimeoutException failure){future.cancel(true);row.put("errorCode","DEADLINE_EXCEEDED");}catch(Exception failure){future.cancel(true);row.put("errorCode","GENERATION_EXECUTION_ERROR");}finally{executor.shutdownNow();}
    row.put("status",status);row.put("elapsedMs",TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start));row.put("system",Objects.toString(capture.system,""));row.put("messages",capture.messages==null?List.of():capture.messages);row.put("dispatchSha256",sha(JSON.writeValueAsBytes(Map.of("system",Objects.toString(capture.system,""),"messages",capture.messages==null?List.of():capture.messages))));
    if(capture.response!=null&&capture.response.getMetadata()!=null&&capture.response.getMetadata().getUsage()!=null){var usage=capture.response.getMetadata().getUsage();var tokens=new LinkedHashMap<String,Object>();tokens.put("promptTokens",usage.getPromptTokens());tokens.put("completionTokens",usage.getCompletionTokens());tokens.put("totalTokens",usage.getTotalTokens());row.put("usage",tokens);row.put("usageSource","ChatResponse.metadata.usage");}else row.put("usageAvailability","NOT_AVAILABLE");
    if(capture.response!=null&&capture.response.getResult()!=null&&capture.response.getResult().getOutput()!=null)row.put("rawModelOutput",capture.response.getResult().getOutput().getText());
    results.add(row);Files.write(out.resolve(item.id()+".json"),JSON.writerWithDefaultPrettyPrinter().writeValueAsBytes(row),StandardOpenOption.CREATE_NEW);
   }
  }
  report.put("results",results);report.put("overallStatus","compile".equals(args[0])?"INPUTS_VALIDATED":"DIAGNOSTIC_RECORDED");Files.write(out.resolve("report.json"),JSON.writerWithDefaultPrettyPrinter().writeValueAsBytes(report),StandardOpenOption.CREATE_NEW);
  return results.stream().anyMatch(r->"FAILED".equals(r.get("status")))?2:0;
 }
}
