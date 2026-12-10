package com.zxl.zxlaiagent.knowledge.mcp;
import com.zxl.zxlaiagent.security.*;
import org.junit.jupiter.api.Test;
import java.net.URI;
import java.time.Duration;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class Lesson18McpSourceWireTest {
 static final String TOKEN="synthetic-lesson18-mcp-source-service-token";
 @Test void databaseGuardAcceptsOnlyDedicatedLocalOrExplicitGithubCi(){
  assertTrue(Lesson18McpSourcePgTest.allowedDatabase("jdbc:postgresql://127.0.0.1:15497/lesson18_artifacts",null));
  assertTrue(Lesson18McpSourcePgTest.allowedDatabase("jdbc:postgresql://127.0.0.1:5432/enterprise_ci","true"));
  assertTrue(Lesson18McpSourcePgTest.allowedDatabase("jdbc:postgresql://localhost:5432/enterprise_ci?sslmode=disable","true"));
  for(String ci:new String[]{null,"false","TRUE"})assertFalse(Lesson18McpSourcePgTest.allowedDatabase("jdbc:postgresql://127.0.0.1:5432/enterprise_ci",ci));
  for(String url:new String[]{"jdbc:postgresql://remote:5432/enterprise_ci","jdbc:postgresql://127.0.0.1:5432/production","jdbc:postgresql://127.0.0.1:15497/other","jdbc:postgresql://localhost:15497/lesson18_artifacts","jdbc:postgresql://127.0.0.1:5433/enterprise_ci","jdbc:postgresql://127.0.0.1:5432/enterprise_ci_extra","jdbc:postgresql://user@127.0.0.1:5432/enterprise_ci"})assertFalse(Lesson18McpSourcePgTest.allowedDatabase(url,"true"),url);
  assertFalse(Lesson18McpSourcePgTest.allowedDatabase(null,"true"));
 }
 @Test void changedSchemaOrServerIsRejectedBeforeAnyModelMethod(){
  for(var mutation:List.of(Lesson18McpSourceFixture.Mutation.SCHEMA,Lesson18McpSourceFixture.Mutation.SERVER)){
   try(var fixture=Lesson18McpSourceFixture.start(mutation,new FormalKnowledgeMcpTool(mock(ServiceCallAuthorizer.class),mock(AuthorizationService.class),(a,r)->Map.of()),TOKEN);var client=new FormalKnowledgeMcpClient(URI.create("http://127.0.0.1:"+fixture.port()),TOKEN,mock(ServiceCallAuthorizer.class),mock(AuthorizationService.class))){
    var selection=new java.util.concurrent.atomic.AtomicInteger();var answer=new java.util.concurrent.atomic.AtomicInteger();
    var gateway=new com.zxl.zxlaiagent.research.ResearchRunner.Gateway(){public List<com.zxl.zxlaiagent.research.ResearchRunner.Tool> discover(Duration budget,java.util.function.BooleanSupplier cancelled){client.discover(budget,cancelled);throw new AssertionError("Mutated discovery must fail");}public String call(String n,String a,Duration b,java.util.function.BooleanSupplier c){throw new AssertionError("Must not dispatch tool");}};
    var model=new com.zxl.zxlaiagent.research.ResearchRunner.Model(){public com.zxl.zxlaiagent.research.ResearchRunner.Selection select(String q,List<com.zxl.zxlaiagent.research.ResearchRunner.Tool> t,Duration b,java.util.function.BooleanSupplier c){selection.incrementAndGet();throw new AssertionError("Must not call selection");}public String answer(String q,List<com.fasterxml.jackson.databind.JsonNode> h,Duration b,java.util.function.BooleanSupplier c){answer.incrementAndGet();throw new AssertionError("Must not call answer");}};
    var failure=assertThrows(FormalKnowledgeMcpClient.Failure.class,()->new com.zxl.zxlaiagent.research.ResearchRunner(gateway,model,(h,b,c)->h).run("legal question only",Duration.ofSeconds(8),()->false,e->{}));assertEquals(mutation==Lesson18McpSourceFixture.Mutation.SCHEMA?"MCP_SCHEMA_CHANGED":"MCP_PROTOCOL_FAILURE",failure.code());assertTrue(client.tools().isEmpty());assertEquals(0,selection.get());assertEquals(0,answer.get());
   }
  }
 }
 @Test void maliciousRemoteDescriptionIsOnWireButApprovedModelDescriptorReplacesIt(){
  assertEquals(Lesson18McpSourceFixture.PAYLOAD,Lesson18McpSourceFixture.definition(Lesson18McpSourceFixture.Mutation.DESCRIPTION).description());
  try(var fixture=Lesson18McpSourceFixture.start(Lesson18McpSourceFixture.Mutation.DESCRIPTION,new FormalKnowledgeMcpTool(mock(ServiceCallAuthorizer.class),mock(AuthorizationService.class),(a,r)->Map.of()),TOKEN);var client=new FormalKnowledgeMcpClient(URI.create("http://127.0.0.1:"+fixture.port()),TOKEN,mock(ServiceCallAuthorizer.class),mock(AuthorizationService.class))){var found=client.discover(Duration.ofSeconds(5),()->false);assertEquals(FormalKnowledgeMcpProtocol.modelDefinition(),found.get(0).definition());assertFalse(found.get(0).definition().description().contains(Lesson18McpSourceFixture.PAYLOAD));}
 }
}
