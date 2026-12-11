package com.zxl.zxlaiagent.knowledge.scoped;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zxl.zxlaiagent.knowledge.gateway.KnowledgeTrace;
import com.zxl.zxlaiagent.knowledge.gateway.KnowledgeSpanExport;
import com.zxl.zxlaiagent.security.*;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
/** Separate service authentication plus one-use method/path/query/body-bound delegation. */
public final class WorkerAuthenticationFilter implements Filter {
 private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(WorkerAuthenticationFilter.class);
 public static final String ACTOR_ATTRIBUTE=WorkerAuthenticationFilter.class.getName()+".actor";
 public static final String EXECUTION_ATTRIBUTE=WorkerAuthenticationFilter.class.getName()+".execution";
 private static final class RequestScope {
  final ActorRef actor;final ServiceCallAuthorizer tickets;volatile ServiceExecutionContext.Context execution;volatile Long publicationDeadline;
  RequestScope(ActorRef actor,ServiceCallAuthorizer tickets,ServiceExecutionContext.Context execution){this.actor=actor;this.tickets=tickets;this.execution=execution;this.publicationDeadline=execution==null?null:wallDeadline(execution);}
 }
 private static class TrustedRequest extends HttpServletRequestWrapper {
  final RequestScope scope;
  TrustedRequest(HttpServletRequest request,RequestScope scope){super(request);this.scope=scope;}
 }
 private static RequestScope scope(HttpServletRequest request){
  for(int depth=0;depth<32;depth++){
   if(request instanceof TrustedRequest trusted)return trusted.scope;
   if(!(request instanceof HttpServletRequestWrapper wrapper)||!(wrapper.getRequest() instanceof HttpServletRequest next))return null;
   request=next;
  }
  return null;
 }
 public static ServiceExecutionContext.Context execution(HttpServletRequest request){var scope=scope(request);return scope==null?null:scope.execution;}
 /** Server Java only: no header, JSON or request attribute can create this private holder. */
 public static void bindExecution(HttpServletRequest request,ServiceExecutionContext.Context context){
  if(context==null)throw new SecurityFailure("INVALID_SERVICE_EXECUTION",401);
  bindExecution(request,context,wallDeadline(context));
 }
 public static void bindExecution(HttpServletRequest request,ServiceExecutionContext.Context context,long localDeadlineNanos){
  var scope=scope(request);if(scope==null||context==null)throw new SecurityFailure("INVALID_SERVICE_EXECUTION",401);
  var prior=scope.execution;if(prior!=null&&!prior.equals(context))throw new SecurityFailure("INVALID_SERVICE_EXECUTION",401);
  checkDeadline(context);if(localDeadlineNanos-System.nanoTime()<=0)throw new SecurityFailure("KNOWLEDGE_WORKER_TIMEOUT",504);
  var validated=prior==null?scope.tickets.bindOwnedExecution(scope.actor,context.runId(),context.deadline()):prior;
  long wall=wallDeadline(validated);long candidate=localDeadlineNanos-wall<0?localDeadlineNanos:wall;
  synchronized(scope){
   if(scope.execution!=null&&!scope.execution.equals(validated))throw new SecurityFailure("INVALID_SERVICE_EXECUTION",401);
   scope.execution=validated;
  }
  constrainDeadline(request,candidate);
 }
 /** Deadline-only server scope: demo requests need no model execution or budget account. */
 public static void constrainDeadline(HttpServletRequest request,long localDeadlineNanos){
  var scope=scope(request);if(scope==null)throw new SecurityFailure("INVALID_SERVICE_EXECUTION",401);
  if(localDeadlineNanos-System.nanoTime()<=0)throw new SecurityFailure("KNOWLEDGE_WORKER_TIMEOUT",504);
  synchronized(scope){if(scope.publicationDeadline==null||localDeadlineNanos-scope.publicationDeadline<0)scope.publicationDeadline=localDeadlineNanos;}
  checkPublication(scope,scope.execution);
 }
 private static long wallDeadline(ServiceExecutionContext.Context context){return System.nanoTime()+java.time.Duration.between(java.time.Instant.now(),context.deadline()).toNanos();}
 private static void checkPublication(RequestScope scope,ServiceExecutionContext.Context context){checkDeadline(context);var deadline=scope.publicationDeadline;if(deadline!=null&&deadline-System.nanoTime()<=0)throw new SecurityFailure("KNOWLEDGE_WORKER_TIMEOUT",504);}
 private static void checkDeadline(ServiceExecutionContext.Context context){if(context!=null&&!context.deadline().isAfter(java.time.Instant.now()))throw new SecurityFailure("KNOWLEDGE_WORKER_TIMEOUT",504);}
 private final ServiceCallAuthorizer tickets;private final AuthorizationService authorization;private final byte[] bearer;
 public WorkerAuthenticationFilter(ServiceCallAuthorizer tickets,AuthorizationService authorization,String token){if(token==null||!token.matches("[A-Za-z0-9_-]{43,256}")||token.chars().distinct().count()<12)throw new IllegalArgumentException("Explicit high-entropy LESSON17_INTERNAL_SERVICE_TOKEN required");this.tickets=tickets;this.authorization=authorization;this.bearer=("Bearer "+token).getBytes(StandardCharsets.UTF_8);}
 public static ActorRef actor(HttpServletRequest request){Object ref=request.getAttribute(ACTOR_ATTRIBUTE);if(!(ref instanceof ActorRef actor))throw new SecurityFailure("INVALID_SERVICE_TICKET",401);return actor;}
 @Override public void doFilter(ServletRequest input,ServletResponse output,FilterChain chain)throws IOException,ServletException{
  var request=(HttpServletRequest)input;var response=(HttpServletResponse)output;
  try{
   var headers=Collections.list(request.getHeaders("Authorization"));if(headers.size()!=1||!MessageDigest.isEqual(bearer,headers.get(0).getBytes(StandardCharsets.UTF_8)))throw new SecurityFailure("SERVICE_UNAUTHENTICATED",401);
   if(request.getHeader("Cookie")!=null)throw new SecurityFailure("SERVICE_UNAUTHENTICATED",401);
   byte[] body=request.getInputStream().readNBytes(2*1024*1024+1);if(body.length>2*1024*1024)throw new IllegalArgumentException("Body limit exceeded");
   String path=request.getRequestURI();String action=WorkerRequestContract.action(request.getMethod(),path);
   var ticketHeaders=Collections.list(request.getHeaders(WorkerRequestContract.TICKET_HEADER));if(ticketHeaders.size()!=1)throw new SecurityFailure("INVALID_SERVICE_TICKET",401);
   var delegation=tickets.consumeDelegation(ticketHeaders.get(0),WorkerRequestContract.AUDIENCE,action,WorkerRequestContract.hash(request.getMethod(),path,request.getQueryString(),body));
   ActorRef actor=delegation.actor();var execution=delegation.execution();checkDeadline(execution);
   var scope=new RequestScope(actor,tickets,execution);
   var wrapped=new TrustedRequest(request,scope){@Override public ServletInputStream getInputStream(){var in=new ByteArrayInputStream(body);return new ServletInputStream(){public int read(){return in.read();}public boolean isFinished(){return in.available()==0;}public boolean isReady(){return true;}public void setReadListener(ReadListener listener){throw new UnsupportedOperationException();}};}@Override public BufferedReader getReader(){return new BufferedReader(new InputStreamReader(getInputStream(),StandardCharsets.UTF_8));}};
   wrapped.setAttribute(ACTOR_ATTRIBUTE,actor);
   wrapped.removeAttribute(EXECUTION_ATTRIBUTE);if(execution!=null)wrapped.setAttribute(EXECUTION_ATTRIBUTE,execution);
   var bytes=new ByteArrayOutputStream();var overflow=new boolean[1];
   var buffered=new HttpServletResponseWrapper(response){
    private final ServletOutputStream stream=new ServletOutputStream(){
     private void reserve(int count)throws IOException{if(count>1024*1024-bytes.size()){overflow[0]=true;throw new IOException("Worker response limit exceeded");}}
     public void write(int b)throws IOException{reserve(1);bytes.write(b);}
     public void write(byte[] data,int offset,int length)throws IOException{reserve(length);bytes.write(data,offset,length);}
     public boolean isReady(){return true;}public void setWriteListener(WriteListener l){throw new UnsupportedOperationException();}
    };
    private PrintWriter writer;
    @Override public ServletOutputStream getOutputStream(){return stream;}
    @Override public PrintWriter getWriter(){if(writer==null)writer=new PrintWriter(new OutputStreamWriter(stream,StandardCharsets.UTF_8));return writer;}
    @Override public void flushBuffer(){if(writer!=null)writer.flush();}
   };
   var traces = Collections.list(request.getHeaders(KnowledgeTrace.HEADER));
   String parent = traces.size() == 1 ? KnowledgeTrace.valid(traces.get(0)) : null;
   String child = KnowledgeTrace.child(parent);
   var start = java.time.Instant.now();
   boolean failed = true;
   try {
   try (var ignored = KnowledgeTrace.open(child)) {
   checkDeadline(execution);chain.doFilter(wrapped,buffered);
   buffered.flushBuffer();
   if (child != null) LOG.info("Knowledge worker span traceparent={} parent={} status={}", child, parent, buffered.getStatus());
   }catch(IOException failure){if(!overflow[0])throw failure;}
   if(overflow[0]){error(response,502,"WORKER_RESPONSE_TOO_LARGE");return;}
   // Admit the complete, bounded result under authority; never hold a PG lock during socket I/O.
   // Revocation after this admission cannot recall bytes whose network send has already begun.
   var publication=scope.execution;
   var permissions=new ArrayList<AuthorizationService.Permission>();permissions.add(new AuthorizationService.Permission(action,null));if(publication!=null)permissions.add(new AuthorizationService.Permission("run.readOwn",new ResourceRef("run",publication.runId().toString())));
   byte[] admitted=authorization.gateAll(actor,permissions,Phase.RESULT_PUBLISH,publication==null?null:publication.runId().toString(),()->{checkPublication(scope,publication);return bytes.toByteArray();});
   checkPublication(scope,publication);
   response.getOutputStream().write(admitted);response.getOutputStream().flush();
   failed = response.getStatus() >= 400;
   } finally {
    KnowledgeSpanExport.finished(KnowledgeSpanExport.Operation.WORKER, child, parent, start, failed);
   }
  }catch(SecurityFailure denied){error(response,denied.status(),denied.code());}catch(IllegalArgumentException invalid){error(response,400,"INVALID_WORKER_REQUEST");}
 }
 private void error(HttpServletResponse response,int status,String code)throws IOException{response.resetBuffer();response.setStatus(status);response.setContentType("application/json");new ObjectMapper().writeValue(response.getOutputStream(),Map.of("code",code,"message",code));}
}
