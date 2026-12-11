package com.zxl.zxlaiagent.conversation.agent;
import com.zxl.zxlaiagent.knowledge.gateway.ScopedKnowledgeClient;
import com.zxl.zxlaiagent.security.*;
import org.junit.jupiter.api.Test;
import java.net.URI;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class KnowledgeParentExecutionTest {
 @Test void expiredResponseCannotPublishKnowledgeOrAnswerEvents(){
  var time=new AtomicLong();var client=mock(ScopedKnowledgeClient.class);var provider=new KnowledgeAssistantProvider(URI.create("http://127.0.0.1:18132/answers"),"real",Clock.systemUTC(),time::get);provider.setScopedKnowledgeClient(client);var agent=provider.create(actor,AgentRunOptions.NONE);agent.setRunId(UUID.randomUUID().toString());agent.setConversationId(UUID.randomUUID().toString());var events=new java.util.concurrent.CopyOnWriteArrayList<com.zxl.zxlaiagent.agent.model.AgentExecutionEvent>();agent.setEventObserver(events::add);
  when(client.exchangeForExecution(any(),any(),any(),isNull(),any(),any(),any(),any(),any())).thenAnswer(call->{time.set(Duration.ofSeconds(31).toNanos());return new ScopedKnowledgeClient.Response(200,"{\"status\":\"ANSWERED\",\"answer\":\"expired secret\",\"claims\":[],\"evidence\":[]}".getBytes());});
  agent.run("Alpha");assertTrue(agent.getEndReason().isFailure());assertTrue(events.stream().noneMatch(e->java.util.Set.of("KNOWLEDGE_RESULT","ANSWER_DELTA").contains(e.type())));
 }
 final ActorRef actor=new ActorRef("subject","tenant","session",1);
 @Test void parentScopeKeepsCreationDeadlineCancellationAndPermissions()throws Exception {
  var time=new AtomicLong();var clock=Clock.fixed(Instant.now(),ZoneOffset.UTC);var client=mock(ScopedKnowledgeClient.class);
  var provider=new KnowledgeAssistantProvider(URI.create("http://127.0.0.1:18132/answers"),"real",clock,time::get);provider.setScopedKnowledgeClient(client);
  var agent=provider.create(actor,AgentRunOptions.NONE);String run=UUID.randomUUID().toString(),conversation=UUID.randomUUID().toString();agent.setRunId(run);agent.setConversationId(conversation);time.set(Duration.ofSeconds(5).toNanos());
  when(client.exchangeForExecution(eq(actor),eq("POST"),eq("/ai/learning/knowledge/answers"),isNull(),any(),any(),any(),any(),any())).thenAnswer(call->{
   assertEquals(Duration.ofSeconds(25),call.getArgument(5));var context=(ServiceExecutionContext.Context)call.getArgument(8);assertEquals(UUID.fromString(run),context.runId());assertEquals(clock.instant().plusSeconds(30),context.deadline());
   var permissions=(List<AuthorizationService.Permission>)call.getArgument(7);assertTrue(permissions.contains(new AuthorizationService.Permission("agent.execute",null)));assertTrue(permissions.contains(new AuthorizationService.Permission("conversation.readOwn",new ResourceRef("conversation",conversation))));assertTrue(permissions.contains(new AuthorizationService.Permission("run.readOwn",new ResourceRef("run",run))));
   String body=new String((byte[])call.getArgument(4),java.nio.charset.StandardCharsets.UTF_8);var json=new com.fasterxml.jackson.databind.ObjectMapper().readTree(body);assertEquals(25000,json.path("budgetMs").asLong());assertEquals(Set.of("question","conversationId","mode","budgetMs"),new HashSet<>(json.properties().stream().map(Map.Entry::getKey).toList()));assertFalse(((BooleanSupplier)call.getArgument(6)).getAsBoolean());
   return new ScopedKnowledgeClient.Response(200,"{\"status\":\"ANSWERED\",\"answer\":\"Alpha [E1]\",\"claims\":[],\"evidence\":[]}".getBytes());});
  assertTrue(agent.run("Alpha").contains("Alpha"));verify(client).exchangeForExecution(eq(actor),any(),any(),isNull(),any(),any(),any(),any(),any());
 }
 @Test void noNewWindowBelowOneHundredMilliseconds(){
  var time=new AtomicLong();var client=mock(ScopedKnowledgeClient.class);var provider=new KnowledgeAssistantProvider(URI.create("http://127.0.0.1:18132/answers"),"real",Clock.systemUTC(),time::get);provider.setScopedKnowledgeClient(client);var agent=provider.create(actor,AgentRunOptions.NONE);agent.setRunId(UUID.randomUUID().toString());agent.setConversationId(UUID.randomUUID().toString());time.set(Duration.ofMillis(29901).toNanos());agent.run("Alpha");verifyNoInteractions(client);assertTrue(agent.getEndReason().isFailure());
 }
 @Test void cancellationSupplierStaysLiveDuringDispatch(){
  var client=mock(ScopedKnowledgeClient.class);var provider=new KnowledgeAssistantProvider(URI.create("http://127.0.0.1:18132/answers"),"real");provider.setScopedKnowledgeClient(client);var agent=provider.create(actor,AgentRunOptions.NONE);agent.setRunId(UUID.randomUUID().toString());agent.setConversationId(UUID.randomUUID().toString());
  when(client.exchangeForExecution(any(),any(),any(),isNull(),any(),any(),any(),any(),any())).thenAnswer(call->{BooleanSupplier cancelled=call.getArgument(6);assertFalse(cancelled.getAsBoolean());assertTrue(agent.requestCancellation());assertTrue(cancelled.getAsBoolean());throw new java.util.concurrent.CancellationException("synthetic cancellation");});
  agent.run("Alpha");assertTrue(agent.getEndReason().isFailure());
 }
}
