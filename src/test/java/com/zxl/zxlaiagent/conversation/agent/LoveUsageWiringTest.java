package com.zxl.zxlaiagent.conversation.agent;

import com.zxl.zxlaiagent.agent.stream.DashScopeAgentStreamer;
import com.zxl.zxlaiagent.security.ActorRef;
import com.zxl.zxlaiagent.security.execution.OperationBoundary;
import com.zxl.zxlaiagent.usage.*;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.*;
import java.util.List;
import java.util.function.Supplier;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LoveUsageWiringTest {
 private static final ActorRef ACTOR=new ActorRef("employee","tenant","session",1);
 private static final String RUN="baf42834-5d5c-4522-b58c-8fb56d9befef";
 private static ChatResponse answer(){return new ChatResponse(List.of(new Generation(new AssistantMessage("answer"))));}
 @Test void formalLoveUsesTrustedActorAndCurrentRunForEverySend(){
  var streamer=mock(DashScopeAgentStreamer.class);var budgets=mock(ScopedModelBudgetFactory.class);
  when(budgets.enabled()).thenReturn(true);var budget=mock(ModelCallBudget.class);
  when(budgets.call(ACTOR,RUN)).thenReturn(budget);
  when(streamer.streamRouted(anyString(),anyList(),any(),any(),any(),any(),any(),isNull())).thenAnswer(call->{
   Supplier<ModelCallBudget> supplier=call.getArgument(6);assertSame(budget,supplier.get());return answer();
  });
  var provider=new LoveAssistantProvider(streamer);provider.setModelBudgets(budgets);
  var agent=provider.create(ACTOR,AgentRunOptions.NONE);agent.setRunId(RUN);agent.bindOperationBoundary(OperationBoundary.unrestricted());
  assertFalse(agent.think());assertFalse(agent.think());verify(budgets,times(2)).call(ACTOR,RUN);
  verify(streamer,never()).stream(anyString(),anyList(),any(),any(),any(),any());
 }
 @Test void disabledUsagePreservesAuthorizedLegacyTransport(){
  var streamer=mock(DashScopeAgentStreamer.class);var budgets=mock(ScopedModelBudgetFactory.class);
  when(streamer.stream(anyString(),anyList(),any(),any(),any(),any())).thenReturn(answer());
  var provider=new LoveAssistantProvider(streamer);provider.setModelBudgets(budgets);
  var agent=provider.create(ACTOR,AgentRunOptions.NONE);agent.bindOperationBoundary(OperationBoundary.unrestricted());
  assertFalse(agent.think());verify(budgets,never()).call(any(),any());
  verify(streamer).stream(anyString(),anyList(),any(),any(),any(),any());
 }
 @Test void enabledUsageWithoutRunNeverSends(){
  var streamer=mock(DashScopeAgentStreamer.class);var budgets=mock(ScopedModelBudgetFactory.class);when(budgets.enabled()).thenReturn(true);
  var provider=new LoveAssistantProvider(streamer);provider.setModelBudgets(budgets);
  var agent=provider.create(ACTOR,AgentRunOptions.NONE);agent.bindOperationBoundary(OperationBoundary.unrestricted());
  assertThrows(IllegalStateException.class,agent::think);verifyNoInteractions(streamer);
 }
 @Test void enabledUsageWithoutFinalAuthorizationCannotUseUnmeteredTransport(){
  var streamer=mock(DashScopeAgentStreamer.class);var budgets=mock(ScopedModelBudgetFactory.class);when(budgets.enabled()).thenReturn(true);
  var provider=new LoveAssistantProvider(streamer);provider.setModelBudgets(budgets);
  var agent=provider.create(ACTOR,AgentRunOptions.NONE);agent.setRunId(RUN);
  assertThrows(IllegalStateException.class,agent::think);verifyNoInteractions(streamer);verify(budgets,never()).call(any(),any());
 }
 @Test void formalSpringProviderReceivesEnabledFactoryAndDefersAccountingUntilTransport(){
  var streamer=mock(DashScopeAgentStreamer.class);var budgets=mock(ScopedModelBudgetFactory.class);when(budgets.enabled()).thenReturn(true);
  when(streamer.streamRouted(anyString(),anyList(),any(),any(),any(),any(),any(),isNull())).thenReturn(answer());
  try(var context=new org.springframework.context.annotation.AnnotationConfigApplicationContext()){
   context.registerBean(DashScopeAgentStreamer.class,()->streamer);
   context.registerBean(ScopedModelBudgetFactory.class,()->budgets);
   context.register(LoveAssistantProvider.class);context.refresh();
   var agent=context.getBean(LoveAssistantProvider.class).create(ACTOR,AgentRunOptions.NONE);
   agent.setRunId(RUN);agent.bindOperationBoundary(OperationBoundary.unrestricted());
   assertFalse(agent.think());
   verify(streamer).streamRouted(anyString(),anyList(),any(),any(),any(),any(),any(),isNull());
   // The transport has not requested a send permit: provider construction must not reserve usage.
   verify(budgets,never()).call(any(),any());
  }
 }
}
