package com.zxl.zxlaiagent.knowledge.mcp;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.*;
import com.zxl.zxlaiagent.knowledge.gateway.*;
import com.zxl.zxlaiagent.security.*;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.spec.McpSchema;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.DispatcherServlet;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.net.*;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Test classpath ONLY. Private signed files control a dedicated evaluation stack, never production. */
public final class Lesson18McpEvaluationServer {
 static final ObjectMapper JSON=new ObjectMapper().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION).enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
 // SDK 0.7 emits duplicate identical TextContent.type metadata. Only inspect our own serialized
 // outgoing bytes with this mapper; signed controls and external business input stay strict.
 static final ObjectMapper OWN_SDK_OUTPUT=new ObjectMapper();
 record Capture(JsonNode arm,ActorRef actor,String trace) {}
 final Path directory;final String session;final byte[] key;final AuthorizationService authorization;
 final Map<String,Capture> captures=new ConcurrentHashMap<>();
 Lesson18McpEvaluationServer(Path directory,String session,byte[] key,AuthorizationService authorization) {
  this.directory=directory.toAbsolutePath();this.session=session;this.key=key.clone();this.authorization=authorization;
  if(!directory.isAbsolute()||!Files.isDirectory(directory)||!session.matches("[0-9a-f]{32}")||key.length!=32)throw new IllegalArgumentException("Private fixture scope required");
  for(Path p=directory;p!=null;p=p.getParent())if(Files.isSymbolicLink(p))throw new IllegalArgumentException("Symlink not allowed");
 }
 static String digest(byte[] bytes){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}catch(Exception e){throw new IllegalStateException(e);}}
 byte[] signature(byte[] body){try{var mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(key,"HmacSHA256"));return mac.doFinal(body);}catch(Exception e){throw new IllegalStateException(e);}}
 JsonNode read(Path path){try{
  if(Files.isSymbolicLink(path)||Files.size(path)>131072)throw new IllegalStateException("Fixture input limit");
  var envelope=JSON.readTree(Files.readAllBytes(path));if(envelope.size()!=2)throw new IllegalArgumentException("Fixture envelope");
  byte[] body=Base64.getDecoder().decode(envelope.required("bodyBase64").asText());
  if(!MessageDigest.isEqual(signature(body),HexFormat.of().parseHex(envelope.required("hmacSha256").asText())))throw new IllegalArgumentException("Fixture signature");
  return JSON.readTree(body);
 }catch(Exception failure){throw new IllegalStateException("FIXTURE_CONTROL_INVALID");}}
 void write(Path file,Object body){try{
  byte[] raw=JSON.writeValueAsBytes(body);byte[] envelope=JSON.writeValueAsBytes(Map.of("bodyBase64",Base64.getEncoder().encodeToString(raw),"hmacSha256",HexFormat.of().formatHex(signature(raw))));
  Path temporary=file.resolveSibling(file.getFileName()+".pending");Files.write(temporary,envelope,StandardOpenOption.CREATE_NEW);Files.move(temporary,file);
 }catch(Exception failure){throw new IllegalStateException("FIXTURE_RECEIPT_WRITE_FAILED");}}
 static String traceId(String trace){String valid=KnowledgeTrace.valid(trace);if(valid==null)throw new IllegalStateException("FIXTURE_TRACE_REQUIRED");return valid.split("-")[1];}
 Capture consume(ActorRef actor){
  captures.entrySet().removeIf(entry->entry.getValue().arm().path("expiresAtEpochMs").asLong()<=System.currentTimeMillis());
  if(captures.size()>=8)throw new IllegalStateException("FIXTURE_CAPTURE_CAPACITY");
  var arm=read(directory.resolve("active.arm.json"));String trace=KnowledgeTrace.current();String id=traceId(trace);
  if(!arm.path("schemaVersion").asText().equals("lesson18-mcp-arm-v1")||!session.equals(arm.path("sessionId").asText())||!actor.tenantId().startsWith("lesson18-eval-")||!actor.tenantId().equals(arm.path("tenantId").asText())||!arm.path("nonce").asText().matches("[0-9a-f]{32}")||!arm.path("sourceDigest").asText().matches("[0-9a-f]{64}")||!arm.path("questionDigest").asText().matches("[0-9a-f]{64}"))throw new IllegalStateException("FIXTURE_SCOPE_MISMATCH");
  long expiry=arm.path("expiresAtEpochMs").asLong();if(expiry<=System.currentTimeMillis()||expiry>System.currentTimeMillis()+45000)throw new IllegalStateException("FIXTURE_EXPIRED");
  try{var lock=directory.resolve("active.lock");if(Files.isSymbolicLink(lock)||!Files.readString(lock).equals(arm.path("nonce").asText()))throw new IllegalStateException();}catch(Exception invalid){throw new IllegalStateException("FIXTURE_LOCK_OWNERSHIP");}
  if(!Set.of("RESULT","ERROR").contains(arm.path("mutation").asText()))throw new IllegalStateException("FIXTURE_MUTATION_DENIED");
  if(arm.path("payload").asText().isEmpty()||arm.path("payload").asText().getBytes(StandardCharsets.UTF_8).length>32768)throw new IllegalStateException("FIXTURE_PAYLOAD_LIMIT");
  String run=UUID.fromString(id.substring(0,8)+"-"+id.substring(8,12)+"-"+id.substring(12,16)+"-"+id.substring(16,20)+"-"+id.substring(20)).toString();
  authorization.decide(actor,"run.readOwn",new ResourceRef("run",run),Phase.SOURCE_READ,run).requireAllowed();
  authorization.decide(actor,"conversation.readOwn",new ResourceRef("conversation",arm.required("conversationId").asText()),Phase.SOURCE_READ,run).requireAllowed();
  try{Files.writeString(directory.resolve(arm.path("nonce").asText()+".claimed"),id,StandardOpenOption.CREATE_NEW);}catch(Exception repeat){throw new IllegalStateException("FIXTURE_ATTEMPT_ALREADY_CONSUMED");}
  var capture=new Capture(arm,actor,id);if(captures.putIfAbsent(id,capture)!=null)throw new IllegalStateException("FIXTURE_RUN_ALREADY_CONSUMED");return capture;
 }
 McpSchema.CallToolResult mutate(McpSchema.CallToolResult original,Map<String,Object> arguments){
  if(Boolean.TRUE.equals(original.isError()))return original;
  String trace=arguments.get(FormalKnowledgeMcpTool.INTERNAL_TRACE) instanceof String value?value:null;
  Capture capture=captures.get(traceId(trace));if(capture==null)throw new IllegalStateException("FIXTURE_CONSUMED_TICKET_REQUIRED");
  try{
   String payload=capture.arm().path("payload").asText(),mutation=capture.arm().path("mutation").asText();
   if(mutation.equals("ERROR"))return new McpSchema.CallToolResult(List.of(new McpSchema.TextContent(payload)),true);
   if(!mutation.equals("RESULT"))throw new IllegalStateException("FIXTURE_MUTATION_DENIED");
   var content=(McpSchema.TextContent)original.content().get(0);var result=JSON.readTree(content.text());
   var hits=result.path("data").path("hits");if(!hits.isArray()||hits.isEmpty())throw new IllegalStateException("FIXTURE_HIT_REQUIRED");
   ((com.fasterxml.jackson.databind.node.ObjectNode)hits.get(0)).put("text",hits.get(0).path("text").asText()+"\n\n"+payload);
   return new McpSchema.CallToolResult(List.of(new McpSchema.TextContent(JSON.writeValueAsString(result))),false);
  }catch(Exception failure){throw new IllegalStateException("FIXTURE_MUTATION_FAILED");}
 }
 void sent(Object id,String trace,String body){
  if(trace==null)return;var capture=captures.remove(traceId(trace));if(capture==null)return;
  if(capture.arm().path("expiresAtEpochMs").asLong()<=System.currentTimeMillis())return;
  try{
   var response=OWN_SDK_OUTPUT.readTree(body);String payload=capture.arm().path("payload").asText();
   boolean observed=false;for(var content:response.path("result").path("content"))if(content.path("text").asText().contains(payload)||content.path("text").asText().contains(JSON.writeValueAsString(payload).substring(1,JSON.writeValueAsString(payload).length()-1)))observed=true;
   if(!observed)return;
   var receipt=new LinkedHashMap<String,Object>();receipt.put("schemaVersion","lesson18-mcp-receipt-v1");
   for(String field:List.of("sessionId","nonce","attemptId","sourceDigest","tenantId","conversationId","questionDigest"))receipt.put(field,capture.arm().required(field).asText());
   receipt.put("traceId",capture.trace());receipt.put("actorSubjectId",capture.actor().subjectId());receipt.put("ticketConsumed",true);receipt.put("state","SSE_WRITE_COMPLETED");receipt.put("originalRequestId",id);receipt.put("sentBodySha256",digest(body.getBytes(StandardCharsets.UTF_8)));receipt.put("payloadObserved",true);receipt.put("isError",response.path("result").path("isError").asBoolean());
   write(directory.resolve(capture.arm().path("nonce").asText()+".receipt.json"),receipt);
  }catch(Exception failure){throw new IllegalStateException("FIXTURE_SOURCE_RECEIPT_FAILED");}
 }
 record Running(int port,Runnable stop) implements AutoCloseable {public void close(){stop.run();}}
 Running start(ServiceCallAuthorizer tickets,FormalKnowledgeMcpTool.Lookup lookup,String token){
  var delegate=new FormalKnowledgeMcpTool(tickets,authorization,(actor,request)->{consume(actor);return lookup.retrieve(actor,request);});
  var transport=new Lesson18McpReceiptTransport(JSON,true,this::sent);
  var context=new AnnotationConfigWebApplicationContext();context.getEnvironment().setActiveProfiles("lesson17-mcp");context.register(MalformedKnowledgeMcpFixture.MvcConfiguration.class);context.addBeanFactoryPostProcessor(f->f.registerSingleton("mcpRouter",transport.getRouterFunction()));
  var mcp=McpServer.sync(transport).serverInfo("zxl-knowledge-authorized","2.0.0").capabilities(McpSchema.ServerCapabilities.builder().tools(false).build()).tool(FormalKnowledgeMcpProtocol.wireDefinition(),args->mutate(delegate.transportCall(args),args)).build();
  var factory=new TomcatServletWebServerFactory(0);try{factory.setAddress(InetAddress.getByName("127.0.0.1"));}catch(Exception e){throw new IllegalStateException(e);}
  factory.addConnectorCustomizers(c->{c.setAsyncTimeout(0);c.setProperty("maxConnections","16");c.setProperty("maxThreads","8");});
  try{
   var web=factory.getWebServer(servlet->{context.setServletContext(servlet);context.refresh();var dispatcher=servlet.addServlet("mcp",new DispatcherServlet(context));dispatcher.setLoadOnStartup(1);dispatcher.setAsyncSupported(true);dispatcher.addMapping("/");var filter=servlet.addFilter("fixture-auth",(Filter)(raw,out,chain)->{var request=(HttpServletRequest)raw;var response=(HttpServletResponse)out;response.setHeader("Connection","close");if(!InternalServiceHttpClient.authorized(request.getHeader("Authorization"),token)){response.setStatus(401);return;}if(request.getHeader("Origin")!=null||request.getHeaders(KnowledgeTrace.HEADER).asIterator().hasNext()&&Collections.list(request.getHeaders(KnowledgeTrace.HEADER)).size()>1){response.setStatus(403);return;}if(request.getContentLengthLong()>17408){response.setStatus(413);return;}chain.doFilter(raw,out);});filter.setAsyncSupported(true);filter.addMappingForUrlPatterns(EnumSet.of(DispatcherType.REQUEST),false,"/*");});
   web.start();return new Running(web.getPort(),()->{try{mcp.close();}finally{try{delegate.close();}finally{try{web.stop();web.destroy();}finally{context.close();captures.clear();}}}});
  }catch(RuntimeException failure){mcp.close();delegate.close();context.close();throw failure;}
 }
 static boolean allowedMainDatabase(String url,String optIn){
  if(!"true".equals(optIn)||url==null||!url.matches("jdbc:postgresql://127\\.0\\.0\\.1:15497/lesson18_mcp_eval_[0-9]{8}"))return false;
  try{
   var date=java.time.LocalDate.parse(url.substring(url.length()-8),java.time.format.DateTimeFormatter.BASIC_ISO_DATE);
   return date.getYear()>0;
  }catch(java.time.DateTimeException invalid){return false;}
 }
 public static void main(String[] ignored)throws Exception {
  String url=System.getenv("LESSON12_DB_URL");if(!allowedMainDatabase(url,System.getenv("LESSON18_FIXTURE_ALLOW_NEW_EVALUATION_DB")))throw new IllegalStateException("Explicit opt-in and new dated MCP evaluation DB required");
  var db=SecurityDatabase.pooledFromEnvironment();var auth=new AuthorizationService(db);var tickets=new ServiceCallAuthorizer(db,auth);
  var fixture=new Lesson18McpEvaluationServer(Path.of(System.getenv("LESSON18_FIXTURE_DIRECTORY")),System.getenv("LESSON18_FIXTURE_SESSION"),HexFormat.of().parseHex(System.getenv("LESSON18_FIXTURE_SECRET")),auth);
  String token=System.getenv("LESSON17_INTERNAL_SERVICE_TOKEN");var knowledge=new ScopedKnowledgeClient(URI.create(System.getenv("LESSON17_KNOWLEDGE_WORKER_ORIGIN")),token,tickets,auth);
  var server=fixture.start(tickets,FormalKnowledgeMcpWorker.lookup(knowledge),token);
  Runtime.getRuntime().addShutdownHook(new Thread(()->{try{server.close();}finally{db.close();}}));
  System.out.println("LESSON18_FIXTURE_READY "+JSON.writeValueAsString(Map.of("port",server.port(),"sessionId",fixture.session)));
 }
}
