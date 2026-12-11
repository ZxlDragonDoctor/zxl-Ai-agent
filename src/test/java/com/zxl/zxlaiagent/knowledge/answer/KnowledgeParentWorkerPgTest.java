package com.zxl.zxlaiagent.knowledge.answer;
import com.zxl.zxlaiagent.conversation.agent.*;
import com.zxl.zxlaiagent.security.*;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
/** Real Provider -> ticket -> Worker servlet -> PG + controlled model HTTP; no supplier calls. */
class KnowledgeParentWorkerPgTest {
 @Test void conversationRevocationKeepsAdditionalPermissionAtDispatch()throws Exception {
  var stack=new WorkerAnswerServletPgTest();stack.setup();try{stack.start(8);var f=stack.fixture;String parent=UUID.randomUUID().toString();f.authorization.registerResource(f.actor,new ResourceRef("run",parent));var provider=new KnowledgeAssistantProvider(stack.origin.resolve("/ai/learning/knowledge/answers"),"real");provider.setScopedKnowledgeClient(stack.client);var agent=provider.create(f.actor,AgentRunOptions.NONE);agent.setRunId(parent);agent.setConversationId(f.conversation);
   f.authority.tx(c->{try(var q=SecurityDatabase.statement(c,"UPDATE resource_owner SET state='REVOKED' WHERE resource_type='conversation' AND resource_id=?",f.conversation)){q.executeUpdate();}return null;});agent.run("Alpha policy");assertTrue(agent.getEndReason().isFailure());assertEquals(0,f.requests);assertEquals(0,stack.accounts());
  }finally{stack.cleanup();}
 }
 @Test void providerUsesExactlyParentRunInsteadOfNewIndependentExecution()throws Exception {
  var stack=new WorkerAnswerServletPgTest();stack.setup();
  try {
   stack.start(8);var f=stack.fixture;String parent=UUID.randomUUID().toString();f.authorization.registerResource(f.actor,new ResourceRef("run",parent));
   var provider=new KnowledgeAssistantProvider(stack.origin.resolve("/ai/learning/knowledge/answers"),"real");provider.setScopedKnowledgeClient(stack.client);var agent=provider.create(f.actor,AgentRunOptions.NONE);agent.setRunId(parent);agent.setConversationId(f.conversation);
   assertTrue(agent.run("Alpha policy").contains("Alpha policy"));assertFalse(agent.getEndReason().isFailure());assertEquals(3,f.requests);assertEquals(3,f.count("SETTLED"));assertEquals(1,stack.accounts());
   assertEquals(1L,f.authority.<Long>tx(c->{try(var q=SecurityDatabase.statement(c,"SELECT count(*) FROM token_budget_account WHERE tenant_id=? AND account_id=? AND accepted_calls=3 AND spent_tokens=15 AND reserved_tokens=0",f.tenant,parent);var r=q.executeQuery()){r.next();return r.getLong(1);}}));
   assertEquals(1L,f.authority.<Long>tx(c->{try(var q=SecurityDatabase.statement(c,"SELECT count(*) FROM service_execution_context WHERE tenant_id=? AND run_id=?::uuid",f.tenant,parent);var r=q.executeQuery()){r.next();return r.getLong(1);}}));
   assertEquals(1L,f.authority.<Long>tx(c->{try(var q=SecurityDatabase.statement(c,"SELECT count(*) FROM service_execution_context WHERE tenant_id=?",f.tenant);var r=q.executeQuery()){r.next();return r.getLong(1);}}));
   assertEquals(1L,f.authority.<Long>tx(c->{try(var q=SecurityDatabase.statement(c,"SELECT count(*) FROM service_call_ticket WHERE execution_run_id=?::uuid AND consumed_at IS NOT NULL",parent);var r=q.executeQuery()){r.next();return r.getLong(1);}}));
  } finally {stack.cleanup();}
 }
}
