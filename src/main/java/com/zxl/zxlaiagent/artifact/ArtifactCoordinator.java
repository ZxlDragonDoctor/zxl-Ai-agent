package com.zxl.zxlaiagent.artifact;

import com.zxl.zxlaiagent.agent.model.AgentExecutionEvent;
import com.zxl.zxlaiagent.artifact.client.ArtifactGateway;
import com.zxl.zxlaiagent.security.*;
import com.zxl.zxlaiagent.security.execution.OperationBoundary;
import com.zxl.zxlaiagent.tools.model.ToolResult;
import com.zxl.zxlaiagent.tools.support.ToolResults;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.function.*;

/** One fixed excerpt operation; bodies stay in memory/authorized PG, never public tool events. */
public final class ArtifactCoordinator {
 public static final String TOOL="artifact__excerpt_v1";
 public enum Status { SUCCEEDED, PENDING, FAILED, CANCELLED, TIMED_OUT }
 public record Metadata(String schemaVersion,UUID artifactId,UUID runId,String sha256,int sizeBytes,String expiresAt,String purpose){}
 public record Result(Status status,String code,Metadata input,Metadata output){}
 private final ControlledArtifactService artifacts;private final ArtifactGateway gateway;
 public ArtifactCoordinator(ControlledArtifactService artifacts,ArtifactGateway gateway){this.artifacts=Objects.requireNonNull(artifacts);this.gateway=Objects.requireNonNull(gateway);}
 private static Metadata metadata(ControlledArtifact value){return new Metadata("artifact-excerpt-v1",value.id(),value.runId(),value.sha256(),value.sizeBytes(),value.expiresAt().toString(),value.purpose().name());}
 public Result execute(ActorRef actor,UUID run,byte[] input,Duration budget,OperationBoundary local,BooleanSupplier cancelled,Consumer<AgentExecutionEvent> publisher){
  Objects.requireNonNull(actor);Objects.requireNonNull(run);Objects.requireNonNull(local);Objects.requireNonNull(cancelled);Objects.requireNonNull(publisher);
  if(budget==null||budget.isNegative()||budget.isZero()||budget.compareTo(Duration.ofSeconds(30))>0)throw new IllegalArgumentException("ARTIFACT_INVALID_BUDGET");
  byte[] bytes=ControlledArtifactService.validatedText(input);long started=System.nanoTime(),end=started+budget.toNanos();
  OperationBoundary scoped=new OperationBoundary(){public void check(Phase p){start(p,()->null);}public <T>T start(Phase p,Supplier<T> action){return local.start(p,()->{checkTime(end,cancelled);return action.get();});}};
  ControlledArtifactService.ExecutionAdmission admission=null;Metadata in=null;String callId=null;boolean cleanup=true;
  try{
   var stored=artifacts.createInput(actor,run,bytes,scoped);in=metadata(stored);admission=artifacts.beginExecution(actor,run,stored.id(),scoped);var execution=admission.execution();callId=execution.id().toString();
   publisher.accept(AgentExecutionEvent.tool("TOOL_REQUESTED",1,callId,TOOL,ToolResults.json(in),null,"requested",null));
   if(!admission.created()){
    if("SUCCEEDED".equals(execution.status())&&execution.resultId()!=null){var out=metadata(artifacts.read(actor,run,execution.resultId()));scoped.check(Phase.RESULT_PUBLISH);publishSaved(publisher,callId,out,started);return new Result(Status.SUCCEEDED,"OK",in,out);}
    return new Result("RUNNING".equals(execution.status())?Status.PENDING:Status.FAILED,"ARTIFACT_ALREADY_ADMITTED",in,null);
   }
   scoped.check(Phase.TOOL_DISPATCH);cleanup=false;String actualCall=callId;boolean[] dispatched={false},queued={false};
   var work=new ArtifactGateway.Work(execution.id(),run,stored.id(),execution.inputSha256(),bytes);
   var reply=gateway.execute(actor,work,Duration.ofNanos(Math.max(1,end-System.nanoTime())),scoped,stage->{
    scoped.check(Phase.RESULT_PUBLISH);
    if(stage==ArtifactGateway.Stage.QUEUED){if(queued[0]||dispatched[0])throw new IllegalStateException("ARTIFACT_INVALID_STAGE");queued[0]=true;publisher.accept(AgentExecutionEvent.tool("TOOL_QUEUED",1,actualCall,TOOL,null,null,"queued",null));}
    else if(stage==ArtifactGateway.Stage.DISPATCHED){if(dispatched[0])throw new IllegalStateException("ARTIFACT_INVALID_STAGE");dispatched[0]=true;publisher.accept(AgentExecutionEvent.tool("TOOL_STARTED",1,actualCall,TOOL,null,null,"running",null));}
    else throw new IllegalStateException("ARTIFACT_INVALID_STAGE");
   });
   cleanup=reply!=null&&reply.cleanupConfirmed();scoped.check(Phase.RESULT_PERSIST);
   if(!cleanup)throw new ArtifactGateway.Failure(ArtifactGateway.FailureCode.CLEANUP_REQUIRED,false);
   String text=new String(bytes,StandardCharsets.UTF_8);int count=text.codePointCount(0,text.length());String expected=text.substring(0,text.offsetByCodePoints(0,Math.min(240,count)));
   if(!dispatched[0]||!expected.equals(reply.excerpt())||reply.truncated()!=(count>240))throw new IllegalStateException("ARTIFACT_INVALID_RESULT");
   var output=artifacts.complete(actor,run,execution.id(),execution.inputSha256(),reply.excerpt().getBytes(StandardCharsets.UTF_8),ControlledArtifactService.CleanupStatus.CONFIRMED,scoped);
   var out=metadata(output);scoped.check(Phase.RESULT_PUBLISH);publishSaved(publisher,callId,out,started);return new Result(Status.SUCCEEDED,"OK",in,out);
  }catch(RuntimeException failure){
   var reason=failure instanceof ArtifactGateway.Failure remote?ControlledArtifactService.Failure.valueOf(remote.code().name()):failure instanceof CancellationException?ControlledArtifactService.Failure.CANCELLED:"ARTIFACT_DEADLINE".equals(failure.getMessage())?ControlledArtifactService.Failure.TIMED_OUT:ControlledArtifactService.Failure.WORKER_FAILED;
   if(failure instanceof ArtifactGateway.Failure remote)cleanup=remote.cleanupConfirmed();
   if(admission!=null&&admission.created())try{artifacts.neutralFailureAfterAdmission(actor,run,admission,reason,cleanup?ControlledArtifactService.CleanupStatus.CONFIRMED:ControlledArtifactService.CleanupStatus.UNCONFIRMED);}catch(RuntimeException unavailable){/* no fallback read/publish; durable worker facts remain authoritative */}
   String code="ARTIFACT_"+reason.name();if(callId!=null)try{publisher.accept(AgentExecutionEvent.tool("TOOL_FAILED",1,callId,TOOL,null,ToolResults.json(ToolResult.fail(code,"Excerpt execution incomplete.")),"error",(System.nanoTime()-started)/1_000_000));}catch(RuntimeException closed){/* publisher still owns current authorization */}
   if(failure instanceof SecurityFailure denied)throw denied;
   return new Result(reason==ControlledArtifactService.Failure.CANCELLED?Status.CANCELLED:reason==ControlledArtifactService.Failure.TIMED_OUT?Status.TIMED_OUT:Status.FAILED,code,in,null);
  }
 }
 private static void checkTime(long end,BooleanSupplier cancelled){if(Thread.currentThread().isInterrupted()||cancelled.getAsBoolean())throw new CancellationException("ARTIFACT_CANCELLED");if(System.nanoTime()>=end)throw new IllegalStateException("ARTIFACT_DEADLINE");}
 private static void publishSaved(Consumer<AgentExecutionEvent> publisher,String id,Metadata metadata,long started){publisher.accept(AgentExecutionEvent.tool("TOOL_COMPLETED",1,id,TOOL,null,ToolResults.json(ToolResult.ok("Excerpt artifact saved; authorized read required.",metadata)),"completed",(System.nanoTime()-started)/1_000_000));}
}
