package com.zxl.zxlaiagent.research;

import com.zxl.zxlaiagent.agent.stream.DashScopeAgentStreamer;
import com.zxl.zxlaiagent.knowledge.gateway.ScopedKnowledgeClient;
import com.zxl.zxlaiagent.knowledge.mcp.FormalKnowledgeMcpClient;
import com.zxl.zxlaiagent.security.*;
import com.zxl.zxlaiagent.usage.*;
import com.zxl.zxlaiagent.security.web.FormalKnowledgeGatewayConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.*;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import java.time.Duration;
import java.util.*;
import java.util.function.Supplier;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class SkillReviewModelRoutingTest {
 private static final Duration TIME=Duration.ofSeconds(2);
 private static final String REVIEW="qwen3.8-max-0902";
 private final ActorRef actor=new ActorRef("fixture","tenant","user",1);
 private Object field(Object o,String name)throws Exception{var f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);}
 private ScopedResearchFactory factory(DashScopeAgentStreamer streamer){return new ScopedResearchFactory(mock(FormalKnowledgeMcpClient.class),mock(ScopedKnowledgeClient.class),streamer,mock(AuthorizationService.class));}
 private ChatResponse answer(String text){return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));}
 private void firstTwo(ResearchRunner r)throws Exception{
  var model=(ResearchRunner.Model)field(r,"model");
  assertThrows(IllegalStateException.class,()->model.select("q",List.of(),TIME,()->false));
  assertEquals("answer [C1]",model.answer("q",List.of(),TIME,()->false));
 }
 @Test void enabledBudgetUsesTrustedSameRunAndOnlyThirdCallChangesRoute()throws Exception{
  var streamer=mock(DashScopeAgentStreamer.class);var budget=mock(ScopedModelBudgetFactory.class);
  when(budget.enabled()).thenReturn(true);when(budget.router()).thenReturn(new BoundedModelRouter("generation",null));
  var seen=new ArrayList<String>();
  when(streamer.streamRouted(anyString(),anyList(),any(),any(),any(),any(),any(),any())).thenAnswer(inv->{
   Supplier<ModelCallBudget> calls=inv.getArgument(6);BoundedModelRouter router=inv.getArgument(7);
   return router.execute((model,index)->{seen.add(model);calls.get();return answer(seen.size()==3?"{\"assessments\":[{\"id\":\"S1\",\"support\":\"SUPPORTED\",\"reason\":\"fixture\"}]}":"answer [C1]");},()->false,()->false);
  });
  var f=factory(streamer).withModelBudgets(budget).withCandidateReviewModel(REVIEW);
  var runner=f.createForSkill(actor,"trusted-run",List.of());firstTwo(runner);
  ((ResearchRunner.CandidateJudge)field(runner,"candidateJudge")).verifyCandidate("q","answer [C1]",List.of(),TIME,()->false);
  assertEquals(List.of("generation","generation",REVIEW),seen);verify(budget,times(3)).call(actor,"trusted-run");
  assertEquals(REVIEW,f.candidateReviewModelIdentity());
  seen.clear();firstTwo(f.create(actor,"ordinary-run"));assertEquals(List.of("generation","generation"),seen);
 }
 @Test void disabledOrAbsentBudgetsStillSelectReviewAndNeverFallback()throws Exception{
  for(boolean absent:List.of(true,false)){
   var streamer=mock(DashScopeAgentStreamer.class);var seen=new ArrayList<String>();
   when(streamer.stream(anyString(),anyList(),any(),any(),any(),any(com.zxl.zxlaiagent.security.execution.OperationBoundary.class))).thenReturn(answer("answer [C1]"));
   when(streamer.streamRouted(anyString(),anyList(),any(),any(),any(),any(),any(),any())).thenAnswer(inv->{
    Supplier<ModelCallBudget> calls=inv.getArgument(6);BoundedModelRouter router=inv.getArgument(7);
    return router.execute((model,index)->{seen.add(model);assertNull(calls.get());throw WebClientResponseException.create(503,"unavailable",null,new byte[0],null);},()->false,()->false);
   });
   var f=factory(streamer).withCandidateReviewModel(REVIEW);if(!absent)f.withModelBudgets(mock(ScopedModelBudgetFactory.class));
   var r=f.createForSkill(actor,"run",List.of());
   firstTwo(r);
   assertEquals("RESEARCH_MODEL_SERVICE_UNAVAILABLE",assertThrows(IllegalStateException.class,()->((ResearchRunner.CandidateJudge)field(r,"candidateJudge")).verifyCandidate("q","answer",List.of(),TIME,()->false)).getMessage());
   assertEquals(List.of(REVIEW),seen);
   verify(streamer,times(2)).stream(anyString(),anyList(),any(),any(),any(),any(com.zxl.zxlaiagent.security.execution.OperationBoundary.class));
  }
 }
 @Test void inheritedRouteRemainsDefaultAndInvalidServerModelsFailFast(){
  var f=factory(mock(DashScopeAgentStreamer.class));assertEquals("inherited-generation-route",f.candidateReviewModelIdentity());
  for(String model:List.of(""," "," bad","bad\nmodel","x".repeat(151)))assertThrows(IllegalArgumentException.class,()->f.withCandidateReviewModel(model));
 }
 @Test void formalSpringWiringReadsServerProperty(){
  var config=new FormalKnowledgeGatewayConfiguration();ObjectProvider<ScopedModelBudgetFactory> provider=mock(ObjectProvider.class);
  var env=new MockEnvironment().withProperty("agent.skills.formal.review-model",REVIEW);
  var f=config.scopedResearchFactory(mock(FormalKnowledgeMcpClient.class),mock(ScopedKnowledgeClient.class),mock(DashScopeAgentStreamer.class),mock(AuthorizationService.class),provider,env);
  assertEquals(REVIEW,f.candidateReviewModelIdentity());
  var inherited=config.scopedResearchFactory(mock(FormalKnowledgeMcpClient.class),mock(ScopedKnowledgeClient.class),mock(DashScopeAgentStreamer.class),mock(AuthorizationService.class),provider,new MockEnvironment());
  assertEquals("inherited-generation-route",inherited.candidateReviewModelIdentity());
  env.setProperty("agent.skills.formal.review-model"," bad");
  assertThrows(IllegalArgumentException.class,()->config.scopedResearchFactory(mock(FormalKnowledgeMcpClient.class),mock(ScopedKnowledgeClient.class),mock(DashScopeAgentStreamer.class),mock(AuthorizationService.class),provider,env));
 }
}
