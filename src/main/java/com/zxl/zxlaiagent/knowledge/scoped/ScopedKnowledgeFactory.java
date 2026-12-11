package com.zxl.zxlaiagent.knowledge.scoped;
import com.zxl.zxlaiagent.knowledge.*;
import com.zxl.zxlaiagent.knowledge.retrieval.*;
import com.zxl.zxlaiagent.knowledge.memory.*;
import com.zxl.zxlaiagent.knowledge.answer.*;
import com.zxl.zxlaiagent.security.*;
import com.zxl.zxlaiagent.security.execution.*;
import com.zxl.zxlaiagent.conversation.repository.ConversationRepository;
import java.time.Clock;
import java.util.*;
/** Request-local scopes: tenant/subject come solely from the immutable authenticated reference. */
public final class ScopedKnowledgeFactory {
 private final com.zxl.zxlaiagent.usage.ScopedModelBudgetFactory budgets;private final ServiceCallAuthorizer tickets;
 private final KnowledgeDatabase db;private final AuthorizationService authorization;private final KnowledgeEmbedding embedding;private final Reranker reranker;private final AnswerModel model;private final Clock clock;private final ConversationRepository conversations;
 public ScopedKnowledgeFactory(KnowledgeDatabase db,AuthorizationService authorization,KnowledgeEmbedding embedding,Reranker reranker,AnswerModel model,Clock clock){this(db,authorization,embedding,reranker,model,clock,null);}
 public ScopedKnowledgeFactory(KnowledgeDatabase db,AuthorizationService authorization,KnowledgeEmbedding embedding,Reranker reranker,AnswerModel model,Clock clock,ConversationRepository conversations){this(db,authorization,embedding,reranker,model,clock,conversations,null,null);}
 public ScopedKnowledgeFactory(KnowledgeDatabase db,AuthorizationService authorization,KnowledgeEmbedding embedding,Reranker reranker,AnswerModel model,Clock clock,ConversationRepository conversations,com.zxl.zxlaiagent.usage.ScopedModelBudgetFactory budgets,ServiceCallAuthorizer tickets){this.budgets=budgets;this.tickets=tickets;this.db=Objects.requireNonNull(db);this.authorization=Objects.requireNonNull(authorization);this.embedding=Objects.requireNonNull(embedding);this.reranker=Objects.requireNonNull(reranker);this.model=model;this.clock=Objects.requireNonNull(clock);this.conversations=conversations;}
 private OperationBoundary boundary(ActorRef actor,String action){Objects.requireNonNull(actor);return new ActorBoundary(authorization,actor,List.of(new AuthorizationService.Permission(action,null)),null);}
 public KnowledgeService knowledge(ActorRef actor){return new KnowledgeService(db,actor.tenantId(),embedding,boundary(actor,"knowledge.read"),boundary(actor,"knowledge.manage"));}
 public RetrievalService retrieval(ActorRef actor){return new RetrievalService(db,actor.tenantId(),embedding,reranker,boundary(actor,"knowledge.read"));}
 public MemoryService memory(ActorRef actor){return scopedMemory(actor,boundary(actor,"knowledge.read"));}
 private MemoryService scopedMemory(ActorRef actor,OperationBoundary read){return new MemoryService(db,new MemoryService.Scope(actor.tenantId(),actor.subjectId()),clock,read,(session,message,text)->{
  // A proposal/correction can persist source text. An archive is evidence to read, not a source for new memory writes.
  var sourceBoundary=conversationBoundary(actor,session,"conversation.writeOwn");sourceBoundary.check(Phase.SOURCE_READ);
  if(conversations==null)throw new SecurityFailure("SOURCE_UNAVAILABLE",404);
  var conversation=sourceBoundary.start(Phase.SOURCE_READ,()->conversations.find(UUID.fromString(session)).orElseThrow(()->new SecurityFailure("SOURCE_UNAVAILABLE",404)));
  if(conversation.messages().stream().noneMatch(m->m.messageId().toString().equals(message)&&m.role().equals("user")&&m.content().equals(text)))throw new SecurityFailure("SOURCE_UNAVAILABLE",404);
  return sourceBoundary;
 });}
 private OperationBoundary conversationBoundary(ActorRef actor,String id,String action){return new ActorBoundary(authorization,actor,List.of(new AuthorizationService.Permission("knowledge.read",null),new AuthorizationService.Permission(action,new ResourceRef("conversation",id))),null);}
 private OperationBoundary ownedBoundary(ActorRef actor,String id){return conversationBoundary(actor,id,"conversation.readOwn");}
 public AnswerService.Response answer(ActorRef actor,AnswerService.Request request,ServiceExecutionContext.Context execution,long started){return answer(actor,request,execution,started,context->{});}
 public AnswerService.Response answer(ActorRef actor,AnswerService.Request request,ServiceExecutionContext.Context execution,long started,java.util.function.Consumer<ServiceExecutionContext.Context> bind){
  AnswerService.validate(request);long end=started+java.time.Duration.ofMillis(request.budgetMs()).toNanos();
  if(execution!=null&&tickets==null)throw new IllegalStateException("TRUSTED_EXECUTION_REQUIRED");
  var trusted=execution==null?null:tickets.bindOwnedExecution(actor,execution.runId(),execution.deadline());
  if(trusted!=null){long left=java.time.Duration.between(clock.instant(),trusted.deadline()).toNanos();if(left<=0)throw new IllegalStateException("ANSWER_DEADLINE");end=Math.min(end,System.nanoTime()+left);bind.accept(trusted);}
  if(!"real".equals(request.mode()))return scopedAnswer(actor,null,trusted==null?null:trusted.runId().toString()).answer(request,end);
  if(!(model instanceof HttpAnswerModel http)||budgets==null||!budgets.enabled()||tickets==null)throw new IllegalStateException("FORMAL_ANSWER_BUDGET_REQUIRED");
  boundary(actor,"knowledge.read").check(Phase.ENTRY);authorization.requireOwned(actor,new ResourceRef("conversation",request.conversationId()),Phase.ENTRY);
  long remaining=end-System.nanoTime();if(remaining<=0)throw new IllegalStateException("ANSWER_DEADLINE");
  var context=trusted==null?tickets.createIndependentExecution(actor,clock.instant().plusNanos(remaining)):trusted;
  long wallRemaining=java.time.Duration.between(clock.instant(),context.deadline()).toNanos();if(wallRemaining<=0)throw new IllegalStateException("ANSWER_DEADLINE");end=Math.min(end,System.nanoTime()+wallRemaining);
  bind.accept(context);budgets.initialize(actor,context.runId().toString());if(end-System.nanoTime()<=0)throw new IllegalStateException("ANSWER_DEADLINE");
  var local=http.withBudget(()->budgets.call(actor,context.runId().toString()));return scopedAnswer(actor,local,context.runId().toString()).answer(request,end);
 }
 public AnswerService answer(ActorRef actor){return scopedAnswer(actor,budgets==null?model:null);}
 private AnswerService scopedAnswer(ActorRef actor,AnswerModel selected){return scopedAnswer(actor,selected,null);}
 private OperationBoundary answerBoundary(ActorRef actor,String conversation,String run){var permissions=new ArrayList<AuthorizationService.Permission>();permissions.add(new AuthorizationService.Permission("knowledge.read",null));if(conversation!=null)permissions.add(new AuthorizationService.Permission("conversation.readOwn",new ResourceRef("conversation",conversation)));if(run!=null)permissions.add(new AuthorizationService.Permission("run.readOwn",new ResourceRef("run",run)));return new ActorBoundary(authorization,actor,permissions,null);}
 private AnswerService scopedAnswer(ActorRef actor,AnswerModel selected,String run){var read=answerBoundary(actor,null,run);var memory=scopedMemory(actor,read);MemoryContext context=(ignored,id,remaining)->{authorization.requireOwned(actor,new ResourceRef("conversation",id),Phase.SOURCE_READ);var recall=memory.recall(1000,remaining);return new MemoryContext.MemoryView(recall.facts().stream().map(f->new MemoryContext.Fact(f.id(),f.factKey(),f.value(),f.version())).toList(),"authenticated-preferences",recall.usedChars(),recall.droppedCount());};return new AnswerService(db,actor.tenantId(),new RetrievalService(db,actor.tenantId(),embedding,reranker,read),selected,context,read,id->authorization.requireOwned(actor,new ResourceRef("conversation",id),Phase.ENTRY),true,id->answerBoundary(actor,id,run));}
}
