package com.zxl.zxlaiagent.research;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zxl.zxlaiagent.agent.model.AgentExecutionEvent;
import com.zxl.zxlaiagent.tools.support.ToolResults;
import com.zxl.zxlaiagent.tools.model.ToolResult;
import com.zxl.zxlaiagent.security.*;
import com.zxl.zxlaiagent.security.execution.OperationBoundary;
import com.zxl.zxlaiagent.knowledge.mcp.FormalKnowledgeMcpProtocol;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

/** One explicit model selection, one allowed read, then grounded synthesis. No nested agent retry loop. */
public final class ResearchRunner {
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger(ResearchRunner.class);
    private enum Stage { VALIDATION, DISCOVERY, MODEL_SELECTION, TOOL_VALIDATION, TOOL_CALL, TOOL_RESPONSE,
        EVIDENCE_VERIFICATION, ANSWER_EVIDENCE_VERIFICATION, MODEL_ANSWER, ANSWER_VALIDATION, CANDIDATE_JUDGE, FINAL_EVIDENCE_VERIFICATION, RESULT_PUBLISH }
    private static final Set<String> DIAGNOSTIC_CODES=Set.of(
        "RESEARCH_INVALID_REQUEST","RESEARCH_TOOL_ALLOWLIST","RESEARCH_TOOL_SCHEMA_DENIED","RESEARCH_TOOL_SELECTION_DENIED",
        "RESEARCH_RESPONSE_LIMIT","RESEARCH_REMOTE_FAILURE","RESEARCH_INVALID_EVIDENCE","RESEARCH_EVIDENCE_REJECTED",
        "RESEARCH_UNSUPPORTED_ANSWER","RESEARCH_INVALID_JUDGE","RESEARCH_MODEL_INPUT_LIMIT","RESEARCH_EVIDENCE_CHANGED_BEFORE_DISPATCH","RESEARCH_INVALID_ANSWER",
        "RESEARCH_INVALID_CITATION","RESEARCH_MISSING_CITATION","RESEARCH_EVIDENCE_CHANGED","RESEARCH_CAPACITY",
        "RESEARCH_MODEL_FAILED","RESEARCH_DEADLINE","RESEARCH_CANCELLED","RESEARCH_EXPECTS_ONE_TOOL_SELECTION","RESEARCH_UNEXPECTED_SECOND_TOOL",
        "RESEARCH_MODEL_AUTH_FAILED","RESEARCH_MODEL_RATE_LIMITED","RESEARCH_MODEL_SERVICE_UNAVAILABLE","RESEARCH_MODEL_HTTP_FAILED","RESEARCH_MODEL_NETWORK_UNAVAILABLE",
        "EVIDENCE_NOT_CURRENT_OR_VISIBLE","EVIDENCE_CHUNK_MISMATCH","EVIDENCE_UNTRUSTED_INSTRUCTION","EVIDENCE_GATEWAY_UNAVAILABLE","EVIDENCE_GATEWAY_FAILED","EVIDENCE_DOCUMENT_ID","EVIDENCE_LIMIT",
        "MCP_CLOSED","MCP_INVALID_ARGUMENT","MCP_NOT_AUTHORIZED","MCP_NETWORK_FAILURE","MCP_PROTOCOL_FAILURE","MCP_SCHEMA_CHANGED","MCP_DEADLINE_EXCEEDED","MCP_CANCELLED","MCP_CAPACITY","MCP_INVALID_RESPONSE",
        "ACTION_DENIED","UNAUTHENTICATED","RESOURCE_UNAVAILABLE","RUN_CANCELLED","RUN_DEADLINE_EXCEEDED","TASK_TIMEOUT","CAPACITY_QUEUE_TIMEOUT","EXECUTION_INTERRUPTED");
    public record Tool(String name,String description,String schema) { }
    public record Selection(String callId,String name,String arguments) { }
    public interface Gateway {
        List<Tool> discover(Duration remaining,BooleanSupplier cancelled);
        String call(String name,String arguments,Duration remaining,BooleanSupplier cancelled);
    }
    public interface Model {
        Selection select(String question,List<Tool> tools,Duration remaining,BooleanSupplier cancelled);
        String answer(String question,List<JsonNode> evidence,Duration remaining,BooleanSupplier cancelled);
    }
    public interface CandidateJudge { void verifyCandidate(String question,String candidate,List<JsonNode> evidence,Duration remaining,BooleanSupplier cancelled); }
    private CandidateJudge candidateJudge;
    private String diagnosticRunId;
    /** Package-only factory binding; this value is never consulted for authorization. */
    ResearchRunner withDiagnosticRun(String runId){this.diagnosticRunId=ResearchDiagnosticContext.id(runId);return this;}
    public interface Verifier { List<JsonNode> verify(List<JsonNode> hits,Duration remaining,BooleanSupplier cancelled); }
    public interface ModelGate { <T> T call(Supplier<T> action); }
    private static final ObjectMapper JSON=new ObjectMapper();
    private static final ThreadPoolExecutor MODELS=new ThreadPoolExecutor(2,2,30,TimeUnit.SECONDS,new ArrayBlockingQueue<>(8),r->{var t=new Thread(r,"research-model");t.setDaemon(true);return t;},new ThreadPoolExecutor.AbortPolicy());
    private final Gateway gateway;private final Model model;private final Verifier verifier;
    private final String allowedTool;private final OperationBoundary boundary;
    public ResearchRunner(Gateway gateway,Model model,Verifier verifier){this(gateway,model,verifier,"knowledge__knowledge_lookup_v1",OperationBoundary.unrestricted());}
    private ResearchRunner(Gateway gateway,Model model,Verifier verifier,String allowedTool,OperationBoundary boundary){this.gateway=Objects.requireNonNull(gateway);this.model=Objects.requireNonNull(model);this.verifier=Objects.requireNonNull(verifier);this.allowedTool=allowedTool;this.boundary=Objects.requireNonNull(boundary);}
    /** Formal workflow is pinned to v2; callers cannot choose another allowlist. */
    public static ResearchRunner authorized(Gateway gateway,Model model,Verifier verifier,OperationBoundary boundary){return new ResearchRunner(gateway,model,verifier,FormalKnowledgeMcpProtocol.EXPOSED_NAME,boundary);}
    public static ResearchRunner authorizedSkill(Gateway gateway,Model model,Verifier verifier,OperationBoundary boundary,CandidateJudge judge){
        var runner=authorized(gateway,model,verifier,boundary);runner.candidateJudge=Objects.requireNonNull(judge);return runner;
    }
    public String run(String question,Duration budget,BooleanSupplier cancelled,Consumer<AgentExecutionEvent> events){
        return run(question,budget,cancelled,events,new ModelGate(){public <T>T call(Supplier<T> action){return action.get();}});
    }
    /** Only for a caller whose publisher authorizes its actual queue admission (for example bound BaseAgent).
     * The ordinary run method retains its own publication gate for plain consumers. */
    public String runWithAuthorizedPublisher(String question,Duration budget,BooleanSupplier cancelled,Consumer<AgentExecutionEvent> events){
        return run(question,budget,cancelled,new AuthorizedPublisher(Objects.requireNonNull(events)));
    }
    private record AuthorizedPublisher(Consumer<AgentExecutionEvent> target) implements Consumer<AgentExecutionEvent>{
        public void accept(AgentExecutionEvent event){target.accept(event);}
    }
    public String run(String question,Duration budget,BooleanSupplier cancelled,Consumer<AgentExecutionEvent> events,ModelGate gate){
        return ResearchDiagnosticContext.call(ResearchDiagnosticContext.capture(diagnosticRunId),()->runInDiagnosticScope(question,budget,cancelled,events,gate));
    }
    private String runInDiagnosticScope(String question,Duration budget,BooleanSupplier cancelled,Consumer<AgentExecutionEvent> events,ModelGate gate){
        var stage=new java.util.concurrent.atomic.AtomicReference<>(Stage.VALIDATION);
        try{return execute(question,budget,cancelled,events,gate,stage);}
        catch(RuntimeException failure){diagnose(stage.get(),failure);throw failure;}
    }
    private String execute(String question,Duration budget,BooleanSupplier cancelled,Consumer<AgentExecutionEvent> events,ModelGate gate,java.util.concurrent.atomic.AtomicReference<Stage> stage){
        if(question==null||question.isBlank()||question.length()>4000||budget==null||budget.isNegative()||budget.isZero()||budget.compareTo(Duration.ofSeconds(30))>0)throw new IllegalArgumentException("RESEARCH_INVALID_REQUEST");
        long end=System.nanoTime()+budget.toNanos();check(end,cancelled);boundary.check(Phase.ENTRY);
        stage.set(Stage.DISCOVERY);
        boundary.check(Phase.DISCOVERY);
        var tools=gateway.discover(remaining(end,cancelled),cancelled);
        if(tools.size()!=1||!allowedTool.equals(tools.get(0).name()))throw new IllegalStateException("RESEARCH_TOOL_ALLOWLIST");
        if(FormalKnowledgeMcpProtocol.EXPOSED_NAME.equals(allowedTool)&&!Objects.equals(new io.modelcontextprotocol.spec.McpSchema.Tool(allowedTool,"",tools.get(0).schema()).inputSchema(),FormalKnowledgeMcpProtocol.modelDefinition().inputSchema()))throw new IllegalStateException("RESEARCH_TOOL_SCHEMA_DENIED");
        stage.set(Stage.MODEL_SELECTION);
        var choice=bounded(()->{boundary.check(Phase.DEQUEUE);return gate.call(()->{boundary.check(Phase.MODEL_DISPATCH);return model.select(question,tools,remaining(end,cancelled),cancelled);});},end,cancelled);
        stage.set(Stage.TOOL_VALIDATION);
        if(choice==null||!tools.get(0).name().equals(choice.name())||choice.callId()==null||choice.callId().length()>128||choice.arguments()==null||choice.arguments().length()>16384)throw new IllegalStateException("RESEARCH_TOOL_SELECTION_DENIED");
        // Validate before publishing arguments. Unknown fields must not leak into public tool events.
        var spec=new io.modelcontextprotocol.spec.McpSchema.Tool(tools.get(0).name(),tools.get(0).description(),tools.get(0).schema());
        var arguments=com.zxl.zxlaiagent.tools.support.StructuredMcpToolCallback.validateInput(choice.arguments(),spec);
        if(arguments.containsKey("budgetMs")||arguments.containsKey("authorization"))throw new IllegalArgumentException("Model cannot choose execution budget");
        check(end,cancelled);
        stage.set(Stage.TOOL_CALL);
        publish(events,AgentExecutionEvent.tool("TOOL_REQUESTED",1,choice.callId(),choice.name(),choice.arguments(),null,"requested",null));
        publish(events,AgentExecutionEvent.tool("TOOL_STARTED",1,choice.callId(),choice.name(),choice.arguments(),null,"running",null));
        long start=System.nanoTime();String result;
        try{boundary.check(Phase.TOOL_DISPATCH);result=gateway.call(choice.name(),choice.arguments(),remaining(end,cancelled),cancelled);check(end,cancelled);}
        catch(RuntimeException failure){
            if(failure instanceof SecurityFailure)throw failure;
            check(end,cancelled);
            String code=safeClientCode(failure);
            publish(events,AgentExecutionEvent.tool("TOOL_FAILED",1,choice.callId(),choice.name(),choice.arguments(),ToolResults.json(com.zxl.zxlaiagent.tools.model.ToolResult.fail(code,"MCP服务未完成调用，请检查服务状态")),"error",(System.nanoTime()-start)/1_000_000));throw failure;
        }
        if(result==null||result.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>com.zxl.zxlaiagent.tools.support.StructuredMcpToolCallback.MAX_RESPONSE_BYTES){
            publish(events,AgentExecutionEvent.tool("TOOL_FAILED",1,choice.callId(),choice.name(),choice.arguments(),ToolResults.json(com.zxl.zxlaiagent.tools.model.ToolResult.fail("MCP_INVALID_RESPONSE","工具响应超过绝对字节限制")),"error",(System.nanoTime()-start)/1_000_000));
            throw new IllegalStateException("RESEARCH_RESPONSE_LIMIT");
        }
        long toolElapsedMs = (System.nanoTime() - start) / 1_000_000;
        stage.set(Stage.TOOL_RESPONSE);
        final JsonNode envelope;
        try {
            envelope = ToolResults.read(result);
        } catch (IllegalStateException invalid) {
            publishToolFailure(events, choice, toolElapsedMs, "MCP_INVALID_RESPONSE", "知识工具返回格式无效 / Invalid knowledge tool response");
            throw invalid;
        }
        if(!envelope.path("success").asBoolean()){
            publish(events, AgentExecutionEvent.tool("TOOL_FAILED", 1, choice.callId(), choice.name(), choice.arguments(),
                    ResearchToolResult.remoteFailure(envelope), "error", toolElapsedMs));
            // Failure delivery is still inside this run's total budget. Preserve an early
            // child timeout, but never let it mask total expiry during publication.
            check(end,cancelled);
            // Only the adapter's bounded diagnostic enum may classify a remote isError result.
            // Arbitrary remote text, retry hints and error messages never grant a retry or alter identity.
            String remote=envelope.path("data").path("remoteCode").asText();
            if("MCP_TOOL_ERROR".equals(envelope.path("code").asText())&&Set.of("MCP_DEADLINE_EXCEEDED","MCP_CANCELLED","MCP_CAPACITY").contains(remote))
                throw new com.zxl.zxlaiagent.knowledge.mcp.KnowledgeMcpClient.Failure(remote);
            throw new IllegalStateException("RESEARCH_REMOTE_FAILURE");
        }
        JsonNode data = envelope.path("data");
        final List<JsonNode> checked;
        try {
            JsonNode raw = data.path("hits");
            if (!raw.isArray() || raw.size() > 5) throw new IllegalStateException("RESEARCH_INVALID_EVIDENCE");
            List<JsonNode> hits = new ArrayList<>();
            raw.forEach(hits::add);
            if (hits.isEmpty()) {
                checked = List.of();
            } else {
                stage.set(Stage.EVIDENCE_VERIFICATION);
                boundary.check(Phase.EVIDENCE_READ);
                checked = List.copyOf(verifier.verify(List.copyOf(hits), remaining(end, cancelled), cancelled));
                if (checked.size() != hits.size()) throw new IllegalStateException("RESEARCH_EVIDENCE_REJECTED");
            }
        } catch (RuntimeException failure) {
            if (failure instanceof SecurityFailure || failure instanceof CancellationException) throw failure;
            check(end, cancelled);
            publishToolFailure(events, choice, toolElapsedMs, "MCP_EVIDENCE_REJECTED", "知识来源未通过复核 / Knowledge evidence was not verified");
            throw failure;
        }
        check(end, cancelled);
        publish(events, AgentExecutionEvent.tool("TOOL_COMPLETED", 1, choice.callId(), choice.name(), choice.arguments(),
                ResearchToolResult.success(data, checked), "completed", toolElapsedMs));
        if(checked.isEmpty()){stage.set(Stage.RESULT_PUBLISH);boundary.check(Phase.RESULT_PUBLISH);return "当前有效知识中没有找到匹配资料；未生成缺乏证据的结论。 / No matching current evidence.";}
        if(ToolResults.json(Map.of("question",question,"evidence",checked)).getBytes(java.nio.charset.StandardCharsets.UTF_8).length>22000)throw new IllegalStateException("RESEARCH_MODEL_INPUT_LIMIT");
        stage.set(Stage.ANSWER_EVIDENCE_VERIFICATION);
        var answer=bounded(()->{boundary.check(Phase.DEQUEUE);return gate.call(()->{
            boundary.check(Phase.MODEL_DISPATCH);
            // Revalidate after both the model queue and the workflow model permit, immediately before dispatch.
            if(!verifier.verify(checked,remaining(end,cancelled),cancelled).equals(checked))throw new IllegalStateException("RESEARCH_EVIDENCE_CHANGED_BEFORE_DISPATCH");
            stage.set(Stage.MODEL_ANSWER);
            var answerBudget = remaining(end,cancelled);
            LOG.info("Research answer handoff remainingMs={}, runId={}, taskId={}", answerBudget.toMillis(),ResearchDiagnosticContext.runId(),ResearchDiagnosticContext.taskId());
            return model.answer(question,checked,answerBudget,cancelled);
        });},end,cancelled);
        stage.set(Stage.ANSWER_VALIDATION);
        if(answer==null||answer.isBlank()||answer.length()>6000)throw new IllegalStateException("RESEARCH_INVALID_ANSWER");
        var matches=java.util.regex.Pattern.compile("\\[C(\\d+)\\]").matcher(answer);boolean cited=false;
        while(matches.find()){int id;try{id=Integer.parseInt(matches.group(1));}catch(NumberFormatException e){throw new IllegalStateException("RESEARCH_INVALID_CITATION");}if(id<1||id>checked.size())throw new IllegalStateException("RESEARCH_INVALID_CITATION");cited=true;}
        if(!cited)throw new IllegalStateException("RESEARCH_MISSING_CITATION");
        if(candidateJudge!=null){
            stage.set(Stage.CANDIDATE_JUDGE);
            bounded(()->{boundary.check(Phase.DEQUEUE);return gate.call(()->{
                check(end,cancelled);boundary.check(Phase.MODEL_DISPATCH);
                if(!verifier.verify(checked,remaining(end,cancelled),cancelled).equals(checked))throw new IllegalStateException("RESEARCH_EVIDENCE_CHANGED_BEFORE_DISPATCH");
                candidateJudge.verifyCandidate(question,answer,checked,remaining(end,cancelled),cancelled);
                check(end,cancelled);return true;
            });},end,cancelled);
        }
        stage.set(Stage.FINAL_EVIDENCE_VERIFICATION);
        if(!verifier.verify(checked,remaining(end,cancelled),cancelled).equals(checked))throw new IllegalStateException("RESEARCH_EVIDENCE_CHANGED");
        check(end,cancelled);
        StringBuilder sources=new StringBuilder("\n\n引用 / Sources:");
        for(int i=0;i<checked.size();i++){var h=checked.get(i);sources.append("\n[C").append(i+1).append("] ").append(h.path("documentId").asText()).append(" · ").append(h.path("chunkId").asText()).append(" · L").append(h.path("startLine").asInt()).append("–").append(h.path("endLine").asInt());}
        stage.set(Stage.RESULT_PUBLISH);
        return boundary.start(Phase.RESULT_PUBLISH,()->answer+sources);
    }
    /** Bounded type names and exact whitelist codes only: never log arbitrary messages, evidence or a Throwable. */
    private static void diagnose(Stage stage,RuntimeException failure){
        String code=null;var types=new ArrayList<String>();var seen=Collections.newSetFromMap(new IdentityHashMap<Throwable,Boolean>());
        for(Throwable current=failure;current!=null&&seen.size()<16&&seen.add(current);current=current.getCause()){
            types.add(current.getClass().getName());
            String candidate=current instanceof SecurityFailure denied?denied.code():current instanceof com.zxl.zxlaiagent.knowledge.mcp.KnowledgeMcpClient.Failure remote?remote.code():current instanceof com.zxl.zxlaiagent.knowledge.mcp.FormalKnowledgeMcpClient.Failure remote?remote.code():current instanceof com.zxl.zxlaiagent.multiagent.model.WorkflowException workflow?workflow.getCode():current.getMessage();
            if(code==null&&DIAGNOSTIC_CODES.contains(candidate==null?"":candidate))code=candidate;
            if(current instanceof SecurityFailure&&code==null)code="RESEARCH_AUTHORIZATION_FAILED";
            if(current instanceof CancellationException)code="RESEARCH_CANCELLED";
        }
        LOG.warn("Research failure stage={}, code={}, exceptionTypes={}, runId={}, taskId={}",stage,code==null?"RESEARCH_EXECUTION_FAILED":code,String.join(" -> ",types),ResearchDiagnosticContext.runId(),ResearchDiagnosticContext.taskId());
    }
    private void publishToolFailure(Consumer<AgentExecutionEvent> events, Selection choice, long elapsedMs, String code, String message) {
        publish(events, AgentExecutionEvent.tool("TOOL_FAILED", 1, choice.callId(), choice.name(), choice.arguments(),
                ToolResults.json(ToolResult.fail(code, message)), "error", elapsedMs));
    }

    /** Event consumer must only enqueue/start delivery; never block on a remote response inside a gate. */
    private void publish(Consumer<AgentExecutionEvent> events,AgentExecutionEvent event){
        if(events instanceof AuthorizedPublisher)events.accept(event);
        else boundary.start(Phase.RESULT_PUBLISH,()->{events.accept(event);return null;});
    }
    private static <T>T bounded(Supplier<T> action,long end,BooleanSupplier cancelled){
        check(end,cancelled);Future<T> f;
        var correlation=ResearchDiagnosticContext.capture(null);
        try{f=MODELS.submit(()->ResearchDiagnosticContext.call(correlation,()->{check(end,cancelled);return action.get();}));}catch(RejectedExecutionException e){throw new IllegalStateException("RESEARCH_CAPACITY");}
        try{while(true){check(end,cancelled);try{return f.get(Math.min(50,Math.max(1,remaining(end,cancelled).toMillis())),TimeUnit.MILLISECONDS);}catch(TimeoutException poll){}}}
        catch(InterruptedException e){Thread.currentThread().interrupt();throw new CancellationException("RESEARCH_CANCELLED");}
        catch(ExecutionException e){if(e.getCause() instanceof RuntimeException r)throw r;throw new IllegalStateException("RESEARCH_MODEL_FAILED",e.getCause());}
        finally{if(!f.isDone())f.cancel(true);MODELS.purge();}
    }
    private static String safeClientCode(RuntimeException failure){
        String code=failure instanceof com.zxl.zxlaiagent.knowledge.mcp.KnowledgeMcpClient.Failure legacy?legacy.code():failure instanceof com.zxl.zxlaiagent.knowledge.mcp.FormalKnowledgeMcpClient.Failure formal?formal.code():null;
        if(code!=null&&Set.of("MCP_CLOSED","MCP_INVALID_ARGUMENT","MCP_NOT_AUTHORIZED","MCP_NETWORK_FAILURE","MCP_PROTOCOL_FAILURE","MCP_SCHEMA_CHANGED","MCP_DEADLINE_EXCEEDED","MCP_CANCELLED","MCP_CAPACITY","MCP_INVALID_RESPONSE").contains(code))return code;
        return "MCP_CALL_FAILED";
    }
    public static Duration remaining(long end,BooleanSupplier cancelled){check(end,cancelled);return Duration.ofNanos(Math.max(1,end-System.nanoTime()));}
    private static void check(long end,BooleanSupplier cancelled){if(Thread.currentThread().isInterrupted()||cancelled.getAsBoolean())throw new CancellationException("RESEARCH_CANCELLED");if(System.nanoTime()>=end)throw new IllegalStateException("RESEARCH_DEADLINE");}
}
