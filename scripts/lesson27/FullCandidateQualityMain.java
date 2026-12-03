import com.fasterxml.jackson.databind.*;
import com.zxl.zxlaiagent.agent.stream.DashScopeAgentStreamer;
import com.zxl.zxlaiagent.research.StreamingResearchModel;
import com.zxl.zxlaiagent.security.execution.OperationBoundary;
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

/**
 * Fixed full-answer diagnostic set; this does not generate advice or claim independent holdout quality.
 * Compile against an explicitly selected, hash-verified executable JAR extracted into ROOT:
 * javac -encoding UTF-8 -cp "ROOT/BOOT-INF/classes;ROOT/BOOT-INF/lib/*" -d OUTPUT scripts/lesson27/FullCandidateQualityMain.java
 * java -cp "OUTPUT;ROOT/BOOT-INF/classes;ROOT/BOOT-INF/lib/*" FullCandidateQualityMain validate DATASET
 * java -cp "OUTPUT;ROOT/BOOT-INF/classes;ROOT/BOOT-INF/lib/*" FullCandidateQualityMain run DATASET NEW_OUTPUT SOURCE_COMMIT JAR_SHA256 ROOT/BOOT-INF/classes [qwen-plus|qwen3.8-max-0902]
 * Run from repository root. Validate never reads credentials or dispatches a model call.
 * Run reads only SPRING_AI_DASHSCOPE_API_KEY; endpoint/thinking/retry settings are fixed; optional review-model choice is allowlisted for this CLI only.
 * SOURCE_COMMIT and JAR_SHA256 are caller-supplied artifact provenance; compare the JAR hash before extraction.
 * Class hashes are verified against loaded classpath resources before any model dispatch.
 */
public class FullCandidateQualityMain {
 static final ObjectMapper JSON=new ObjectMapper().enable(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION).enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
 static String sha(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 static String required(JsonNode n,String f){if(!n.path(f).isTextual()||n.path(f).asText().isBlank())throw new IllegalArgumentException("DATASET_FORMAT_ERROR");return n.path(f).asText();}
 record Case(String id,String question,String candidate,List<JsonNode> evidence,JsonNode input){}
 static List<Case> validate(byte[] data)throws Exception{
  JsonNode root=JSON.readTree(data);String schema=required(root,"schemaVersion");boolean v2="research-full-candidates-v2".equals(schema);
  if((!v2&&!"research-full-candidates-v1".equals(schema))||!root.path("cases").isArray()||root.path("cases").size()!=(v2?12:4))throw new IllegalArgumentException("DATASET_FORMAT_ERROR");
  Set<String> ids=new HashSet<>();List<Case> cases=new ArrayList<>();int originals=0,positives=0,negatives=0;
  for(var item:root.path("cases")){
   String id=required(item,"id"),candidate=required(item,"candidate"),kind=required(item,"kind"),expected=required(item,"expected");
   if(!id.matches("[a-z][a-z0-9-]{0,63}")||!ids.add(id)||!sha(candidate.getBytes(StandardCharsets.UTF_8)).equals(required(item,"candidateSha256")))throw new IllegalArgumentException("DATASET_FORMAT_ERROR");
   if("original-formal-failure".equals(kind)&&"rejected".equals(expected)){originals++;if(!required(item,"candidateSha256").equals(required(item.path("provenance"),"originalCandidateSha256")))throw new IllegalArgumentException("DATASET_FORMAT_ERROR");}
   else if("manual-positive-control".equals(kind)&&"accepted".equals(expected))positives++;
   else if(v2&&"manual-negative-control".equals(kind)&&"rejected".equals(expected))negatives++;else throw new IllegalArgumentException("DATASET_FORMAT_ERROR");
   if("original-formal-failure".equals(kind)||!v2)required(item.path("provenance"),"runId");
   if(!"original-formal-failure".equals(kind))required(item.path("provenance"),"method");
   List<JsonNode> hits=new ArrayList<>();if(!item.path("evidence").isArray()||item.path("evidence").isEmpty())throw new IllegalArgumentException("DATASET_FORMAT_ERROR");
   for(var hit:item.path("evidence")){for(String f:List.of("chunkId","documentId","revisionId","text"))required(hit,f);if(!hit.path("startLine").isIntegralNumber()||!hit.path("endLine").isIntegralNumber()||hit.path("startLine").asInt()<1||hit.path("endLine").asInt()<hit.path("startLine").asInt())throw new IllegalArgumentException("DATASET_FORMAT_ERROR");hits.add(hit);}
   cases.add(new Case(id,required(item,"question"),candidate,List.copyOf(hits),item));
  }
  if(originals!=(v2?3:2)||positives!=(v2?4:2)||negatives!=(v2?5:0))throw new IllegalArgumentException("DATASET_FORMAT_ERROR");return cases;
 }
 static final class Capture extends DashScopeAgentStreamer {
  volatile String verdict;volatile String system;volatile List<String> messages;
  Capture(String key,String model){super(JSON,key,"https://dashscope.aliyuncs.com/compatible-mode/v1",model,false,0);}
  @Override public ChatResponse stream(String s,List<Message> h,ToolCallback[] t,BiConsumer<String,String>d,BooleanSupplier c,OperationBoundary b){
   system=s;messages=h.stream().map(Message::getText).toList();var response=super.stream(s,h,t,d,c,b);verdict=response.getResult().getOutput().getText();return response;
  }
 }

 /** Development-label agreement only; these labels are neither an oracle nor an independent holdout. */
 static String overallStatus(List<? extends Map<String,?>> results){
  return (results.size()==4||results.size()==12)&&results.stream().allMatch(row->{
   Object actual=row.get("actual");return ("accepted".equals(actual)||"rejected".equals(actual))&&actual.equals(row.get("expected"));
  })?"EXPECTED_LABELS_MATCHED":"NOT_MATCHED";
 }
 public static void main(String[] args){
  PrintStream stdout=System.out,stderr=System.err;
  try(var quiet=new PrintStream(OutputStream.nullOutputStream())){
   System.setOut(quiet);System.setErr(quiet);int exitCode=execute(args);System.setOut(stdout);System.setErr(stderr);
   stdout.println("validate".equals(args[0])?"DATASET_VALIDATED":"DIAGNOSTIC_RECORDED");if(exitCode!=0)System.exit(exitCode);
  }catch(Throwable failure){System.setOut(stdout);System.setErr(stderr);stderr.println("FULL_CANDIDATE_QUALITY_FAILED");System.exit(1);}
 }
 static String selectedReviewModel(String[] args){
  if(args.length!=6&&args.length!=7)throw new IllegalArgumentException("CLI_ARGUMENTS");
  String model=args.length==7?args[6]:"qwen-plus";
  if(!Set.of("qwen-plus","qwen3.8-max-0902").contains(model))throw new IllegalArgumentException("REVIEW_MODEL_NOT_ALLOWED");return model;
 }
 static int execute(String[] args)throws Exception{
  if(args.length!=2&&args.length!=6&&args.length!=7)throw new IllegalArgumentException("CLI_ARGUMENTS");
  byte[] dataset=Files.readAllBytes(Path.of(args[1]));List<Case> cases=validate(dataset);
  if("validate".equals(args[0])&&args.length==2)return 0;
  if(!"run".equals(args[0])||(args.length!=6&&args.length!=7)||!args[3].matches("[0-9a-f]{7,40}")||!args[4].matches("[0-9a-f]{64}"))throw new IllegalArgumentException("CLI_ARGUMENTS");
  String selectedModel=selectedReviewModel(args);
  Path classes=Path.of(args[5]);Map<String,String> hashes=new LinkedHashMap<>();
  for(String name:List.of("com/zxl/zxlaiagent/research/StreamingResearchModel","com/zxl/zxlaiagent/research/EvidenceEnvelope","com/zxl/zxlaiagent/knowledge/answer/JudgeContract","com/zxl/zxlaiagent/agent/stream/DashScopeAgentStreamer","com/zxl/zxlaiagent/knowledge/answer/CandidateReviewContract")){
   Path file=classes.resolve(name+".class");if(!Files.exists(file)&&name.endsWith("CandidateReviewContract")){hashes.put(name,"ABSENT");continue;}
   byte[] disk=Files.readAllBytes(file);try(InputStream loaded=FullCandidateQualityMain.class.getClassLoader().getResourceAsStream(name+".class")){if(loaded==null||!Arrays.equals(disk,loaded.readAllBytes()))throw new IllegalArgumentException("CLASSPATH_MISMATCH");}hashes.put(name,sha(disk));
  }
  String key=System.getenv("SPRING_AI_DASHSCOPE_API_KEY");if(key==null||key.isBlank())throw new IllegalStateException("KEY_REQUIRED");
  Path out=Path.of(args[2]);Files.createDirectory(out);Files.write(out.resolve("dataset.json"),dataset);
  var results=new ArrayList<Map<String,Object>>();
  for(var item:cases){
   var row=new LinkedHashMap<String,Object>();row.put("id",item.id());row.put("input",item.input());row.put("inputSha256",sha(JSON.writeValueAsBytes(item.input())));
   long start=System.nanoTime(),deadline=start+TimeUnit.SECONDS.toNanos(30);var capture=new Capture(key,selectedModel);var model=new StreamingResearchModel(capture,OperationBoundary.unrestricted());
   var executor=Executors.newSingleThreadExecutor(r->{var t=new Thread(r,"full-candidate-quality");t.setDaemon(true);return t;});
   Future<?> future=executor.submit(()->model.verifyCandidate(item.question(),item.candidate(),item.evidence(),Duration.ofSeconds(30),()->System.nanoTime()>=deadline||Thread.currentThread().isInterrupted()));
   String actual="error",code="";
   try{future.get(Math.max(1,deadline-System.nanoTime()),TimeUnit.NANOSECONDS);actual="accepted";}
   catch(ExecutionException failure){Throwable cause=failure.getCause();if(cause instanceof IllegalStateException&&"RESEARCH_UNSUPPORTED_ANSWER".equals(cause.getMessage())){actual="rejected";code="RESEARCH_UNSUPPORTED_ANSWER";}else code="JUDGE_EXECUTION_ERROR";}
   catch(TimeoutException timeout){code="JUDGE_DEADLINE_EXCEEDED";future.cancel(true);}
   catch(InterruptedException interrupted){Thread.currentThread().interrupt();code="JUDGE_INTERRUPTED";future.cancel(true);}
   finally{executor.shutdownNow();}
   row.put("actual",actual);row.put("errorCode",code);row.put("expected",item.input().path("expected").asText());row.put("matchesExpectation",actual.equals(item.input().path("expected").asText()));row.put("elapsedMs",TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start));
   row.put("rawJudgeResponse",Objects.toString(capture.verdict,""));row.put("system",Objects.toString(capture.system,""));row.put("messages",capture.messages==null?List.of():capture.messages);row.put("judgeDispatchSha256",sha(JSON.writeValueAsBytes(Map.of("system",Objects.toString(capture.system,""),"messages",capture.messages==null?List.of():capture.messages))));results.add(row);
   Files.write(out.resolve(item.id()+".json"),JSON.writerWithDefaultPrettyPrinter().writeValueAsBytes(row),StandardOpenOption.CREATE_NEW);
  }
  var report=new LinkedHashMap<String,Object>();report.put("overallStatus",overallStatus(results));report.put("sourceCommit",args[3]);report.put("jarSha256",args[4]);report.put("datasetSha256",sha(dataset));report.put("classSha256",hashes);report.put("model",selectedModel);report.put("executionMode","development-quality-cli-verifyCandidate");report.put("prototypeProtocol",false);report.put("thinking",false);report.put("retries",0);report.put("results",results);report.put("boundary","Fixed versioned development cases, not independent holdout. Each actual is one stochastic observation; error never counts as rejection. Agreement with developer-assigned labels is not an oracle or evidence of general quality.");
  Path source=Path.of("scripts/lesson27/FullCandidateQualityMain.java");report.put("toolSourceSha256",sha(Files.readAllBytes(source)));
  Files.write(out.resolve("report.json"),JSON.writerWithDefaultPrettyPrinter().writeValueAsBytes(report),StandardOpenOption.CREATE_NEW);
  return "EXPECTED_LABELS_MATCHED".equals(report.get("overallStatus"))?0:2;
 }
}
