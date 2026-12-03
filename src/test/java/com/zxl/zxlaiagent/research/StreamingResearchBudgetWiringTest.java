package com.zxl.zxlaiagent.research;

import com.zxl.zxlaiagent.agent.stream.DashScopeAgentStreamer;
import com.zxl.zxlaiagent.usage.ModelCallBudget;
import com.zxl.zxlaiagent.security.execution.OperationBoundary;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.*;
import org.springframework.ai.chat.messages.AssistantMessage;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

class StreamingResearchBudgetWiringTest {
 @Test void selectionAndAnswerBothRequestFreshTrustedAccounting() {
  var streamer=mock(DashScopeAgentStreamer.class);var boundary=OperationBoundary.unrestricted();
  var budget=mock(ModelCallBudget.class);var requests=new AtomicInteger();
  when(streamer.stream(anyString(),anyList(),any(),any(),any(),same(boundary),same(budget)))
    .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage("answer")))));
  var model=new StreamingResearchModel(streamer,boundary,()->{requests.incrementAndGet();return budget;});
  assertThrows(IllegalStateException.class,()->model.select("question",List.of(),Duration.ofSeconds(1),()->false));
  assertEquals("answer",model.answer("question",List.of(),Duration.ofSeconds(1),()->false));
  assertEquals(2,requests.get());
  verify(streamer,times(2)).stream(anyString(),anyList(),any(),any(),any(),same(boundary),same(budget));
 }
 @Test void candidateJudgeUsesFreshSameRunBudgetAndDoesNotPublishReason() {
  var streamer=mock(DashScopeAgentStreamer.class);var boundary=OperationBoundary.unrestricted();
  var budget=mock(ModelCallBudget.class);var requests=new AtomicInteger();
  when(streamer.stream(anyString(),anyList(),any(),any(),any(),same(boundary),same(budget)))
   .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage("{\"assessments\":[{\"id\":\"S1\",\"support\":\"INSUFFICIENT\",\"reason\":\"private candidate reason\"}]}")))));
  var model=new StreamingResearchModel(streamer,boundary,()->{requests.incrementAndGet();return budget;});
  var rejected=assertThrows(IllegalStateException.class,()->model.verifyCandidate("account locked","already verified [C1]",List.of(),Duration.ofSeconds(1),()->false));
  assertEquals("RESEARCH_UNSUPPORTED_ANSWER",rejected.getMessage());assertNull(rejected.getCause());assertEquals(1,requests.get());
 }
 @Test void anOverallSupportedVerdictCannotReplaceCompleteSegmentCoverage() {
  var streamer=mock(DashScopeAgentStreamer.class);var boundary=OperationBoundary.unrestricted();
  when(streamer.stream(anyString(),anyList(),any(),any(),any(),same(boundary)))
   .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage("{\"support\":\"SUPPORTED\",\"reason\":\"overall impression\"}")))));
  var model=new StreamingResearchModel(streamer,boundary);
  var failure=assertThrows(IllegalStateException.class,()->model.verifyCandidate("account locked","Pending verification [C1]\nYou report it is complete [C1]",List.of(),Duration.ofSeconds(1),()->false));
  assertEquals("RESEARCH_INVALID_JUDGE",failure.getMessage());assertNull(failure.getCause());
 }
 @Test void budgetRefusalBeforeCandidateJudgeDoesNotSendHttp() {
  var streamer=mock(DashScopeAgentStreamer.class);
  var model=new StreamingResearchModel(streamer,OperationBoundary.unrestricted(),()->{throw new com.zxl.zxlaiagent.security.SecurityFailure("USAGE_BUDGET_EXCEEDED",429);});
  assertThrows(com.zxl.zxlaiagent.security.SecurityFailure.class,()->model.verifyCandidate("q","a",List.of(),Duration.ofSeconds(1),()->false));
  verifyNoInteractions(streamer);
 }
}
