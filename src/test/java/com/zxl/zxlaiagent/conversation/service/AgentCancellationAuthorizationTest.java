package com.zxl.zxlaiagent.conversation.service;
import com.zxl.zxlaiagent.agent.BaseAgent;
import com.zxl.zxlaiagent.security.*;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;
class AgentCancellationAuthorizationTest {
 @Test void authorizationFinishesBeforeLocalSignalAndDenialNeverSignals(){
  var auth=mock(AuthorizationService.class);var agent=mock(BaseAgent.class);var actor=new ActorRef("s","t","session",1);var run=UUID.randomUUID();var registry=new AgentCancellationRegistry();var service=new AgentConversationService(null,null,null,null,null,null);service.setAuthorizationService(auth);service.setCancellationRegistry(registry);
  when(auth.decide(actor,"run.writeOwn",new ResourceRef("run",run.toString()),Phase.ENTRY,run.toString())).thenReturn(new AuthorizationDecision("decision","test",false,"RESOURCE_UNAVAILABLE"));
  try(var lease=registry.register(actor,run,agent)){
   assertThrows(SecurityFailure.class,()->service.cancel(actor,run));verifyNoInteractions(agent);
   when(auth.decide(actor,"run.writeOwn",new ResourceRef("run",run.toString()),Phase.ENTRY,run.toString())).thenReturn(new AuthorizationDecision("decision","test",true,"ALLOWED"));when(agent.requestCancellation()).thenReturn(true);clearInvocations(auth);assertTrue(service.cancel(actor,run).requested());var order=inOrder(auth,agent);order.verify(auth).decide(actor,"run.writeOwn",new ResourceRef("run",run.toString()),Phase.ENTRY,run.toString());order.verify(agent).requestCancellation();verify(auth,never()).gateAll(any(),any(),any(),any(),any());
  }
 }
}
