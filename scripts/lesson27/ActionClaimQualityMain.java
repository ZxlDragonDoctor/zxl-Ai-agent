import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zxl.zxlaiagent.agent.stream.DashScopeAgentStreamer;
import com.zxl.zxlaiagent.research.StreamingResearchModel;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Model-component evaluation only: synthetic evidence, no PG, tools, tenant authorization or business writes. */
public final class ActionClaimQualityMain {
 public static void main(String[] args)throws Exception{
  if(args.length<2||!Set.of("validate","run").contains(args[0]))throw new IllegalArgumentException("validate dataset | run dataset new-output-directory");
  var mapper=new ObjectMapper();var dataset=mapper.readTree(Path.of(args[1]).toFile());var ids=new HashSet<String>();
  if(!dataset.path("cases").isArray()||dataset.path("cases").size()!=8)throw new IllegalArgumentException("Fixed eight-case dataset required");
  for(var c:dataset.path("cases"))if(!ids.add(c.path("id").asText())||!c.path("id").asText().matches("[a-z-]+")||c.path("question").asText().isBlank()||c.path("sources").size()==0||c.path("expected").size()==0||c.path("forbiddenFacts").size()==0)throw new IllegalArgumentException("Invalid quality case");
  if(args[0].equals("validate")){System.out.println("Validated eight unique, bounded quality cases; no provider call");return;}
  if(args.length!=3)throw new IllegalArgumentException("New output directory required");
  Path out=Path.of(args[2]);Files.createDirectory(out);
  String key=System.getenv("SPRING_AI_DASHSCOPE_API_KEY");if(key==null||key.isBlank())throw new IllegalStateException("Private API key required");
  var model=new StreamingResearchModel(new DashScopeAgentStreamer(mapper,key,"https://dashscope.aliyuncs.com/compatible-mode/v1","qwen-plus",false,1024));
  for(var c:dataset.path("cases")){
   var cancelled=new AtomicBoolean();var pool=Executors.newSingleThreadExecutor(r->{var t=new Thread(r,"bounded-quality-case");t.setDaemon(true);return t;});
   var row=new LinkedHashMap<String,Object>();row.put("caseId",c.path("id").asText());row.put("model","qwen-plus");row.put("thinkingEnabled",false);row.put("budgetMs",30000);row.put("reviewStatus","PENDING_HUMAN_REVIEW");
   long started=System.nanoTime();Future<String> call=null;
   try{
    List<JsonNode> sources=new ArrayList<>();c.path("sources").forEach(sources::add);
    call=pool.submit(()->model.answer(c.path("question").asText(),sources,Duration.ofSeconds(30),cancelled::get));
    row.put("answer",call.get(30,TimeUnit.SECONDS));row.put("status","ANSWERED");
   }catch(Exception failure){row.put("status","FAILED");row.put("errorCode",failure instanceof TimeoutException?"QUALITY_DEADLINE":"QUALITY_REQUEST_FAILED");row.put("reviewStatus","NOT_EVALUABLE");}
   finally{cancelled.set(true);if(call!=null)call.cancel(true);pool.shutdownNow();}
   row.put("elapsedMs",TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-started));
   row.put("scope","Actual StreamingResearchModel.answer from the candidate classpath with synthetic evidence; no selection/RAG/PG/authorization/approval path, no semantic pass inferred from transport success.");
   mapper.writerWithDefaultPrettyPrinter().writeValue(out.resolve(c.path("id").asText()+".json").toFile(),row);
   System.out.println(c.path("id").asText()+": "+row.get("status"));
  }
 }
}
