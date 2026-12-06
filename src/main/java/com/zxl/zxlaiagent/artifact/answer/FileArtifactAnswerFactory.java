package com.zxl.zxlaiagent.artifact.answer;
import com.zxl.zxlaiagent.artifact.*;
import com.zxl.zxlaiagent.agent.model.AgentExecutionEvent;
import com.zxl.zxlaiagent.agent.stream.DashScopeAgentStreamer;
import com.zxl.zxlaiagent.security.*;
import com.zxl.zxlaiagent.security.execution.*;
import com.zxl.zxlaiagent.usage.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.*;
import java.util.function.*;

/** Actor/run scoped orchestration. No artifact read or network wait inside another PG transaction. */
public final class FileArtifactAnswerFactory {
 private final ArtifactCoordinator coordinator;private final ControlledArtifactService artifacts;private final AuthorizationService auth;private final DashScopeAgentStreamer streamer;private final ScopedModelBudgetFactory budgets;
 public FileArtifactAnswerFactory(ArtifactCoordinator coordinator,ControlledArtifactService artifacts,AuthorizationService auth,DashScopeAgentStreamer streamer,ScopedModelBudgetFactory budgets){this.coordinator=Objects.requireNonNull(coordinator);this.artifacts=Objects.requireNonNull(artifacts);this.auth=Objects.requireNonNull(auth);this.streamer=Objects.requireNonNull(streamer);this.budgets=budgets;}
 public Runner create(ActorRef actor,UUID conversation,UUID run,OperationBoundary local,BooleanSupplier cancelled){
  Objects.requireNonNull(actor);Objects.requireNonNull(conversation);Objects.requireNonNull(run);Objects.requireNonNull(local);Objects.requireNonNull(cancelled);
  if(local instanceof ActorBoundary)throw new IllegalArgumentException("Local admission required");
  if(budgets==null||!budgets.enabled())throw new IllegalStateException("FILE_MODEL_BUDGET_REQUIRED");
  budgets.initialize(actor,run.toString());ModelCallBudget first=budgets.call(actor,run.toString());if(first==null)throw new IllegalStateException("FILE_MODEL_BUDGET_REQUIRED");
  return new Runner(actor,conversation,run,local,cancelled,first);
 }
 public final class Runner {
  private final ActorRef actor;private final UUID conversation,run;private final OperationBoundary local;private final BooleanSupplier cancelled;private final AtomicReference<ModelCallBudget> first;private final AtomicBoolean used=new AtomicBoolean();
  private Runner(ActorRef actor,UUID conversation,UUID run,OperationBoundary local,BooleanSupplier cancelled,ModelCallBudget first){this.actor=actor;this.conversation=conversation;this.run=run;this.local=local;this.cancelled=cancelled;this.first=new AtomicReference<>(first);}
  public String answer(String question,FileArtifactInput document,Duration budget,Consumer<AgentExecutionEvent> publisher){
   if(question==null||question.isBlank()||question.length()>2000||document==null||budget==null||budget.isNegative()||budget.isZero()||budget.compareTo(Duration.ofSeconds(30))>0)throw new IllegalArgumentException("FILE_ANSWER_INPUT_INVALID");
   if(!used.compareAndSet(false,true))throw new IllegalStateException("FILE_ANSWER_ALREADY_USED");long end=System.nanoTime()+budget.toNanos();
   BooleanSupplier stopped=()->cancelled.getAsBoolean()||Thread.currentThread().isInterrupted()||System.nanoTime()>=end;
   Runnable check=()->{if(stopped.getAsBoolean())throw new CancellationException("FILE_ANSWER_CANCELLED");};check.run();
   OperationBoundary admission=new OperationBoundary(){public void check(Phase p){local.check(p);check.run();}public <T>T start(Phase p,Supplier<T> work){return local.start(p,()->{check.run();return work.get();});}};
   var generated=coordinator.execute(actor,run,document.utf8(),Duration.ofNanos(Math.max(1,end-System.nanoTime())),admission,stopped,publisher);check.run();
   if(generated==null||generated.status()!=ArtifactCoordinator.Status.SUCCEEDED||generated.input()==null||generated.output()==null||!FileArtifactEvidence.sha(document.utf8()).equals(generated.input().sha256())||!run.equals(generated.input().runId()))throw new IllegalStateException("FILE_ARTIFACT_NOT_READY");
   var output=artifacts.read(actor,run,generated.output().artifactId());var evidence=FileArtifactEvidence.from(output,run,generated.output(),document);check.run();
   var permissions=List.of(new AuthorizationService.Permission("agent.execute",null),new AuthorizationService.Permission("conversation.readOwn",new ResourceRef("conversation",conversation.toString())),new AuthorizationService.Permission("run.readOwn",new ResourceRef("run",run.toString())),new AuthorizationService.Permission("artifact.readOwn",new ResourceRef("artifact",output.id().toString())));
   var authority=new ActorBoundary(auth,actor,permissions,run.toString());
   Runnable sourceTime=()->{check.run();if(!Instant.now().isBefore(output.expiresAt()))throw new SecurityFailure("RESOURCE_UNAVAILABLE",404);};
   OperationBoundary boundary=new OperationBoundary(){public void check(Phase p){admission.check(p);sourceTime.run();authority.check(p);}public <T>T start(Phase p,Supplier<T> work){sourceTime.run();return admission.start(p,()->authority.start(p,()->{sourceTime.run();return work.get();}));}};
   var model=new StreamingFileArtifactModel(streamer,()->{var initial=first.getAndSet(null);var next=initial==null?budgets.call(actor,run.toString()):initial;if(next==null)throw new IllegalStateException("FILE_MODEL_BUDGET_REQUIRED");return next;},budgets.router());
   String answer=model.answer(question,evidence,Duration.ofNanos(Math.max(1,end-System.nanoTime())),()->stopped.getAsBoolean()||!Instant.now().isBefore(output.expiresAt()),boundary);
   // These are separate short checks. Do not put service.read or network publication under authority.start.
   check.run();var current=artifacts.read(actor,run,output.id());FileArtifactEvidence.from(current,run,generated.output(),document);boundary.check(Phase.RESULT_PUBLISH);check.run();return answer;
  }
 }
}
