package com.zxl.zxlaiagent.research;
import com.zxl.zxlaiagent.knowledge.mcp.FormalKnowledgeMcpProtocol;
import com.zxl.zxlaiagent.security.*;
import com.zxl.zxlaiagent.security.execution.OperationBoundary;
import org.junit.jupiter.api.Test;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;
class ResearchCandidateGateTest {
 final List<com.zxl.zxlaiagent.agent.model.AgentExecutionEvent> events=new ArrayList<>();
 final AtomicBoolean changed=new AtomicBoolean();final AtomicInteger checks=new AtomicInteger();final AtomicBoolean cancelled=new AtomicBoolean();
 ResearchRunner runner(String answer,ResearchRunner.CandidateJudge judge,OperationBoundary boundary){
  var gateway=new ResearchRunner.Gateway(){
   public List<ResearchRunner.Tool> discover(Duration d,java.util.function.BooleanSupplier c){return List.of(new ResearchRunner.Tool(FormalKnowledgeMcpProtocol.EXPOSED_NAME,"lookup",com.zxl.zxlaiagent.tools.support.ToolResults.json(FormalKnowledgeMcpProtocol.modelDefinition().inputSchema())));}
   public String call(String n,String a,Duration d,java.util.function.BooleanSupplier c){return "{\"success\":true,\"code\":\"OK\",\"message\":\"ok\",\"data\":{\"hits\":[{\"documentId\":\"policy\",\"chunkId\":\"c\",\"text\":\"先核验身份\"}]}}";}
  };
  var model=new ResearchRunner.Model(){
   public ResearchRunner.Selection select(String q,List<ResearchRunner.Tool> t,Duration d,java.util.function.BooleanSupplier c){return new ResearchRunner.Selection("c1",t.get(0).name(),"{\"query\":\"账号锁定\"}");}
   public String answer(String q,List<com.fasterxml.jackson.databind.JsonNode> e,Duration d,java.util.function.BooleanSupplier c){return answer;}
  };
  return ResearchRunner.authorizedSkill(gateway,model,(e,d,c)->{if(checks.incrementAndGet()==4&&changed.get())throw new IllegalStateException("RESEARCH_EVIDENCE_CHANGED");return e;},boundary,judge);
 }
 @Test void rejectedFabricatedUserReportAndTemplateNeverBecomePublishedCandidate(){
  for(String candidate:List.of("已核验身份（用户报告）[C1]","请填写来源规定的是/否勾选模板[C1]")){
   events.clear();var seen=new AtomicBoolean();
   var runner=runner(candidate,(q,a,e,d,c)->{assertEquals("账号锁定",q);assertEquals(candidate,a);seen.set(true);throw new IllegalStateException("RESEARCH_UNSUPPORTED_ANSWER");},OperationBoundary.unrestricted());
   assertThrows(IllegalStateException.class,()->runner.run("账号锁定",Duration.ofSeconds(2),cancelled::get,events::add));assertTrue(seen.get());assertFalse(events.toString().contains(candidate));
  }
 }
 @Test void acceptedGateUsesRemainingDeadlineThenFinalEvidenceCheck(){
  var runner=runner("待核验[C1]",(q,a,e,d,c)->{assertTrue(d.compareTo(Duration.ofSeconds(2))<0);assertEquals(3,checks.get());},OperationBoundary.unrestricted());
  assertTrue(runner.run("账号锁定",Duration.ofSeconds(2),cancelled::get,events::add).contains("待核验"));assertEquals(4,checks.get());
 }
 @Test void cancellationInsideJudgeCannotPublishLateSuccess(){
  var runner=runner("private-late[C1]",(q,a,e,d,c)->cancelled.set(true),OperationBoundary.unrestricted());
  assertThrows(java.util.concurrent.CancellationException.class,()->runner.run("账号锁定",Duration.ofSeconds(2),cancelled::get,events::add));assertFalse(events.toString().contains("private-late"));
 }
 @Test void finalRevocationAfterJudgeCannotPublish(){
  var revoked=new AtomicBoolean();OperationBoundary b=new OperationBoundary(){public void check(Phase phase){if(revoked.get())throw new SecurityFailure("ACTION_DENIED",403);}public <T>T start(Phase phase,java.util.function.Supplier<T> op){check(phase);return op.get();}};
  var runner=runner("private-authority[C1]",(q,a,e,d,c)->revoked.set(true),b);
  assertThrows(SecurityFailure.class,()->runner.run("账号锁定",Duration.ofSeconds(2),cancelled::get,events::add));assertFalse(events.toString().contains("private-authority"));
 }
 @Test void changedSourceAfterSupportedJudgeCannotPublish(){
  var runner=runner("private-changed[C1]",(q,a,e,d,c)->changed.set(true),OperationBoundary.unrestricted());
  assertThrows(IllegalStateException.class,()->runner.run("账号锁定",Duration.ofSeconds(2),cancelled::get,events::add));assertFalse(events.toString().contains("private-changed"));
 }
 @Test void totalDeadlineInterruptsJudgeWithoutNewBudget(){
  var entered=new java.util.concurrent.CountDownLatch(1);var interrupted=new java.util.concurrent.CountDownLatch(1);
  var runner=runner("private-timeout[C1]",(q,a,e,d,c)->{entered.countDown();try{new java.util.concurrent.CountDownLatch(1).await();}catch(InterruptedException stop){Thread.currentThread().interrupt();interrupted.countDown();}},OperationBoundary.unrestricted());
  assertThrows(RuntimeException.class,()->runner.run("账号锁定",Duration.ofMillis(500),cancelled::get,events::add));
  assertEquals(0,entered.getCount());try{assertTrue(interrupted.await(2,java.util.concurrent.TimeUnit.SECONDS));}catch(InterruptedException ex){throw new AssertionError(ex);}assertFalse(events.toString().contains("private-timeout"));
 }
 @Test void judgeRequiredAtConstruction(){assertThrows(NullPointerException.class,()->runner("x[C1]",null,OperationBoundary.unrestricted()));}
}
