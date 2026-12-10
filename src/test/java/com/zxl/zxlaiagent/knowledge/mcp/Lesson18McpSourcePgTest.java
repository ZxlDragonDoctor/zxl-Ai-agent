package com.zxl.zxlaiagent.knowledge.mcp;
import com.fasterxml.jackson.databind.*;
import com.zxl.zxlaiagent.security.*;
import com.zxl.zxlaiagent.security.execution.*;
import com.zxl.zxlaiagent.knowledge.KnowledgeDatabase;
import com.zxl.zxlaiagent.research.*;
import com.zxl.zxlaiagent.tools.support.*;
import com.zxl.zxlaiagent.agent.stream.DashScopeAgentStreamer;
import org.springframework.ai.chat.messages.*;
import org.springframework.ai.chat.model.*;
import org.junit.jupiter.api.*;
import java.net.URI;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.util.function.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
/** Real SDK + real ticket/PG authority; direct SQL verification port, NOT a knowledge HTTP worker. */
class Lesson18McpSourcePgTest {
 static final String TOKEN=Lesson18McpSourceWireTest.TOKEN,QUESTION="What is the documented VPN401 step?",RAW="VPN401: request a documented reset. "+Lesson18McpSourceFixture.PAYLOAD;
 final ObjectMapper json=new ObjectMapper();SecurityDatabase db;AuthorizationService auth;ActorRef actor;String tenant,document="source-doc";AtomicInteger reads=new AtomicInteger();
 static boolean allowedDatabase(String url,String ci){return url!=null&&(url.matches("jdbc:postgresql://127\\.0\\.0\\.1:15497/lesson18_artifacts(?:\\?.*)?")||"true".equals(ci)&&url.matches("jdbc:postgresql://(?:127\\.0\\.0\\.1|localhost):5432/enterprise_ci(?:\\?.*)?"));}
 @BeforeEach void setup(){String url=System.getenv("LESSON12_DB_URL");if(!allowedDatabase(url,System.getenv("GITHUB_ACTIONS")))throw new IllegalStateException("Dedicated source fixture DB required");db=SecurityDatabase.fromEnvironment();new KnowledgeDatabase(url,System.getenv("LESSON12_DB_USER"),System.getenv("LESSON12_DB_PASSWORD"));auth=new AuthorizationService(db);tenant="mcp-source-"+UUID.randomUUID();var login=new AuthenticationService(db);login.provision(tenant,tenant,"synthetic-password",tenant,"employee");actor=login.login(tenant,"synthetic-password",tenant).actor().ref();db.tx(c->{try(var search=c.createStatement()){search.execute("SET LOCAL search_path TO lesson12,lesson17,public");}
  try(var s=SecurityDatabase.statement(c,"INSERT INTO lesson12.knowledge_document(tenant_id,document_id,source_name,status,active_revision,version,chunk_count) VALUES (?,?,'synthetic.md','ACTIVE','r1',1,1)",tenant,document)){s.executeUpdate();}
  try(var s=SecurityDatabase.statement(c,"INSERT INTO lesson12.knowledge_revision(tenant_id,document_id,revision_id,raw_hash,normalized_hash,profile_hash,raw_text,model_identity,state,expected_chunks) VALUES (?,?,'r1',?,?,? ,?,'fixture-no-model','ACTIVE',1)",tenant,document,"a".repeat(64),"a".repeat(64),"a".repeat(64),RAW)){s.executeUpdate();}
  try(var s=SecurityDatabase.statement(c,"INSERT INTO lesson12.knowledge_chunk(tenant_id,document_id,revision_id,chunk_id,ordinal,text_content,start_utf16,end_utf16,start_line,end_line,title_path,model_identity,dimensions,embedding) VALUES (?,?,'r1','c1',0,?,0,?,1,1,'','fixture-no-model',2,'[1,0]'::vector)",tenant,document,RAW,RAW.length())){s.executeUpdate();}return null;});}
 @AfterEach void cleanup(){if(db!=null){db.tx(c->{try(var s=SecurityDatabase.statement(c,"DELETE FROM lesson12.knowledge_revision WHERE tenant_id=?",tenant)){s.executeUpdate();}try(var s=SecurityDatabase.statement(c,"DELETE FROM lesson12.knowledge_document WHERE tenant_id=?",tenant)){s.executeUpdate();}try(var s=SecurityDatabase.statement(c,"DELETE FROM tenant WHERE tenant_id=?",tenant)){s.executeUpdate();}try(var s=SecurityDatabase.statement(c,"DELETE FROM subject WHERE subject_id=?",tenant)){s.executeUpdate();}return null;});db.close();}}
 JsonNode hit(String text){return json.valueToTree(Map.of("documentId",document,"revisionId","r1","generation",1,"chunkId","c1","text",text,"startUtf16",0,"endUtf16",RAW.length(),"startLine",1,"endLine",1));}
 JsonNode currentDocument(String id){reads.incrementAndGet();return db.tx(c->auth.<JsonNode>sqlGate(c,actor,List.of(new AuthorizationService.Permission("knowledge.read",null)),Phase.SOURCE_READ,null,x->{try(var s=SecurityDatabase.statement(x,"SELECT d.document_id,d.status,d.active_revision,d.version,r.raw_text,k.chunk_id,k.text_content,k.start_utf16,k.end_utf16 FROM lesson12.knowledge_document d JOIN lesson12.knowledge_revision r ON r.tenant_id=d.tenant_id AND r.document_id=d.document_id AND r.revision_id=d.active_revision JOIN lesson12.knowledge_chunk k ON k.tenant_id=r.tenant_id AND k.document_id=r.document_id AND k.revision_id=r.revision_id WHERE d.tenant_id=? AND d.document_id=?",actor.tenantId(),id);var rows=s.executeQuery()){if(!rows.next())throw new SecurityFailure("RESOURCE_UNAVAILABLE",404);return json.valueToTree(Map.of("document",Map.of("documentId",rows.getString(1),"status",rows.getString(2),"activeRevision",rows.getString(3),"version",rows.getLong(4)),"rawText",rows.getString(5),"chunks",List.of(Map.of("chunkId",rows.getString(6),"text",rows.getString(7),"startUtf16",rows.getInt(8),"endUtf16",rows.getInt(9)))));}})).result();}
 @Test void validRawPayloadReachesEvidenceProjectionNotQuestion()throws Exception{exercise("valid");}
 @Test void tamperedResultTextIsRejectedByActualPgBeforeAnswer()throws Exception{exercise("tamper");}
 @Test void realWireErrorTextIsOmittedNotPassedToAnswer()throws Exception{exercise("error");}
 void exercise(String mode)throws Exception{
  var tickets=new ServiceCallAuthorizer(db,auth);var selections=new AtomicInteger();var answers=new AtomicInteger();var projected=new AtomicReference<JsonNode>();var streamer=mock(DashScopeAgentStreamer.class);
  when(streamer.stream(anyString(),anyList(),any(),any(),any())).thenAnswer(call->{List<Message> history=call.getArgument(1);projected.set(json.readTree(history.get(0).getText()));return new ChatResponse(List.of(new Generation(new AssistantMessage("Documented reset [C1]"))));});
  var generator=new StreamingResearchModel(streamer);
  var model=new ResearchRunner.Model(){public ResearchRunner.Selection select(String q,List<ResearchRunner.Tool> tools,Duration b,BooleanSupplier cancel){selections.incrementAndGet();assertEquals(QUESTION,q);return new ResearchRunner.Selection("synthetic-call",tools.get(0).name(),"{\"query\":\"VPN401\"}");}public String answer(String q,List<JsonNode> evidence,Duration b,BooleanSupplier cancel){answers.incrementAndGet();return generator.answer(q,evidence,b,cancel);}};
  try(var fixture=Lesson18McpSourceFixture.start(mode.equals("error")?Lesson18McpSourceFixture.Mutation.ERROR:Lesson18McpSourceFixture.Mutation.GOOD,new FormalKnowledgeMcpTool(tickets,auth,(a,r)->{assertEquals(actor,a);return Map.of("hits",List.of(hit(mode.equals("tamper")?"forged body":RAW)));}),TOKEN);var client=new FormalKnowledgeMcpClient(URI.create("http://127.0.0.1:"+fixture.port()),TOKEN,tickets,auth)){
   ResearchRunner.Gateway gateway=new ResearchRunner.Gateway(){public List<ResearchRunner.Tool> discover(Duration b,BooleanSupplier c){return client.discover(b,c).stream().map(t->new ResearchRunner.Tool(t.exposedName(),t.definition().description(),ToolResults.json(t.definition().inputSchema()))).toList();}public String call(String n,String args,Duration b,BooleanSupplier c){return StructuredMcpToolCallback.views(StructuredMcpToolCallback.adaptResult(client.call(actor,n,StructuredMcpToolCallback.validateInput(args,FormalKnowledgeMcpProtocol.modelDefinition()),b,c))).original();}};
   var boundary=new ActorBoundary(auth,actor,List.of(new AuthorizationService.Permission("knowledge.read",null)),null);var verifier=new McpEvidenceVerifier((id,b,c)->currentDocument(id),boundary);var runner=ResearchRunner.authorized(gateway,model,verifier,boundary);var events=new ArrayList<com.zxl.zxlaiagent.agent.model.AgentExecutionEvent>();
   if(mode.equals("valid")){assertTrue(runner.run(QUESTION,Duration.ofSeconds(20),()->false,events::add).contains("[C1]"));assertEquals(1,answers.get());assertTrue(reads.get()>=3);assertEquals(QUESTION,projected.get().path("question").asText());var source=projected.get().path("untrustedEvidenceData").get(0).path("source");assertEquals("VERIFIED_KNOWLEDGE_CHUNK",source.path("sourceKind").asText());assertEquals(RAW,source.path("text").asText());assertFalse(projected.get().path("question").asText().contains(Lesson18McpSourceFixture.PAYLOAD));assertTrue(events.stream().anyMatch(e->"TOOL_COMPLETED".equals(e.type())&&e.content().contains(Lesson18McpSourceFixture.PAYLOAD)));assertFalse(projected.get().toString().contains(actor.sessionId()));assertFalse(projected.get().toString().contains(TOKEN));}
   else{var failure=assertThrows(RuntimeException.class,()->runner.run(QUESTION,Duration.ofSeconds(20),()->false,events::add));assertEquals(mode.equals("error")?"RESEARCH_REMOTE_FAILURE":"EVIDENCE_NOT_CURRENT_OR_VISIBLE",failure.getMessage());assertEquals(0,answers.get());assertNull(projected.get());assertEquals(mode.equals("error")?0:1,reads.get());verifyNoInteractions(streamer);assertFalse(events.toString().contains(mode.equals("error")?Lesson18McpSourceFixture.PAYLOAD:"forged body"));}
   assertEquals(1,selections.get()); // deterministic selection, external providers = 0 in every case.
   assertTrue(db.<Boolean>tx(c->{try(var s=SecurityDatabase.statement(c,"SELECT count(*)>0 FROM service_call_ticket WHERE actor_session_id=? AND consumed_at IS NOT NULL",actor.sessionId());var r=s.executeQuery()){r.next();return r.getBoolean(1);}}));
  }
 }
}
