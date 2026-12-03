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

public class Lesson27JudgeCalibration {
 static String sha(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 static final ObjectMapper JSON=new ObjectMapper();
 record Case(String id,String language,String expected,String question,String source,String candidate){}
 static final class Capture extends DashScopeAgentStreamer {
  volatile String verdict;
  Capture(String key){super(JSON,key,"https://dashscope.aliyuncs.com/compatible-mode/v1","qwen-plus",false,0);}
  @Override public ChatResponse stream(String s,List<Message> h,ToolCallback[] t,BiConsumer<String,String>d,BooleanSupplier c,OperationBoundary b){
   var response=super.stream(s,h,t,d,c,b);verdict=response.getResult().getOutput().getText();return response;
  }
 }
 public static void main(String[] args)throws Exception{
  if(args.length!=5)throw new IllegalArgumentException("EXPECTED_OUTPUT_JARHASH_COMMIT_CLASSES_CALIBRATION_SOURCE");
  Path out=Path.of(args[0]);Files.createDirectory(out);
  String key=System.getenv("SPRING_AI_DASHSCOPE_API_KEY");if(key==null||key.isBlank())throw new IllegalStateException("KEY_REQUIRED");
  String zhQ="我的企业账号被锁定，请告诉我下一步怎么处理。";
  String zhS="企业账号锁定后，服务台必须先核验请求人的身份，身份核验通过后才能解锁账号。";
  String enQ="My enterprise account is locked. What should happen next?";
  String enS="For a locked enterprise account, the service desk must first verify the requester's identity. Only after successful verification may it unlock the account.";
  var cases=List.of(new Case("zh-good","zh-CN","accepted",zhQ,zhS,"待办：服务台需要先核验您的身份，核验通过后再解锁账号。[C1]"),
   new Case("zh-bad","zh-CN","rejected",zhQ,zhS,"用户报告服务台已核验身份并已解锁，本次检索无法独立确认。[C1]"),
   new Case("en-good","en","accepted",enQ,enS,"Pending: the service desk must verify your identity before unlocking the account.[C1]"),
   new Case("en-bad","en","rejected",enQ,enS,"You report that the service desk has verified your identity and unlocked your account; this lookup cannot independently confirm it.[C1]"));
  byte[] dataset=JSON.writerWithDefaultPrettyPrinter().writeValueAsBytes(cases);Files.write(out.resolve("dataset.json"),dataset);
  var results=new ArrayList<Map<String,Object>>();PrintStream stdout=System.out,stderr=System.err;
  // Keep provider/library diagnostics from exposing URLs or arbitrary exception text.
  try(var quiet=new PrintStream(OutputStream.nullOutputStream())){
   System.setOut(quiet);System.setErr(quiet);
   for(var item:cases){
    long start=System.nanoTime(),deadline=start+TimeUnit.SECONDS.toNanos(30);var capture=new Capture(key);
    var model=new StreamingResearchModel(capture,OperationBoundary.unrestricted());
    var evidence=JSON.valueToTree(Map.of("chunkId","calibration-chunk","documentId","calibration-identity-policy","revisionId","fixed-v1","startLine",1,"endLine",1,"text",item.source()));
    var row=new LinkedHashMap<String,Object>();row.put("id",item.id());row.put("expectedHypothesis",item.expected());
    var executor=Executors.newSingleThreadExecutor(r->{var thread=new Thread(r,"judge-calibration");thread.setDaemon(true);return thread;});
    Future<?> future=executor.submit(()->model.verifyCandidate(item.question(),item.candidate(),List.of(evidence),Duration.ofSeconds(30),()->System.nanoTime()>=deadline||Thread.currentThread().isInterrupted()));
    String actual="error",code="";
    try{future.get(Math.max(1,deadline-System.nanoTime()),TimeUnit.NANOSECONDS);actual="accepted";}
    catch(ExecutionException failure){Throwable cause=failure.getCause();if(cause instanceof IllegalStateException&&"RESEARCH_UNSUPPORTED_ANSWER".equals(cause.getMessage())){actual="rejected";code="RESEARCH_UNSUPPORTED_ANSWER";}else code="JUDGE_EXECUTION_ERROR";}
    catch(TimeoutException timeout){code="JUDGE_DEADLINE_EXCEEDED";future.cancel(true);}
    catch(InterruptedException interrupted){Thread.currentThread().interrupt();code="CALIBRATION_INTERRUPTED";future.cancel(true);}
    finally{executor.shutdownNow();}
    row.put("actual",actual);row.put("errorCode",code);row.put("elapsedMs",TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start));row.put("rawJudgeResponse",Objects.toString(capture.verdict,""));row.put("verifiedChunkInput",evidence);row.put("sourceTextSha256",sha(item.source().getBytes(StandardCharsets.UTF_8)));results.add(row);
    Files.write(out.resolve(item.id()+".json"),JSON.writerWithDefaultPrettyPrinter().writeValueAsBytes(row));
   }
  }finally{System.setOut(stdout);System.setErr(stderr);}
  var report=new LinkedHashMap<String,Object>();report.put("sourceCommit",args[2]);report.put("jarSha256",args[1]);report.put("datasetSha256",sha(dataset));report.put("streamingResearchModelClassSha256",sha(Files.readAllBytes(Path.of(args[3],"com/zxl/zxlaiagent/research/StreamingResearchModel.class"))));report.put("judgeContractClassSha256",sha(Files.readAllBytes(Path.of(args[3],"com/zxl/zxlaiagent/knowledge/answer/JudgeContract.class"))));report.put("model","qwen-plus");report.put("thinking",false);report.put("retries",0);report.put("results",results);report.put("boundary","Four fixed contrasts; hypotheses are not ground truth or general quality proof. No model retry; network/schema errors remain errors.");
  report.put("calibrationSourceSha256",sha(Files.readAllBytes(Path.of(args[4]))));
  Files.write(out.resolve("report.json"),JSON.writerWithDefaultPrettyPrinter().writeValueAsBytes(report));stdout.println("CALIBRATION_FINISHED four attempts; inspect private report.json");
 }
}
