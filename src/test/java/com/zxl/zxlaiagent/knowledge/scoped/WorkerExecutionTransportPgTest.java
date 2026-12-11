package com.zxl.zxlaiagent.knowledge.scoped;
import com.zxl.zxlaiagent.security.*;
import com.zxl.zxlaiagent.knowledge.gateway.ScopedKnowledgeClient;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import static org.junit.jupiter.api.Assertions.*;
class WorkerExecutionTransportPgTest extends ScopedKnowledgePgTest {
 static final String TOKEN="abcdefghijklmnopqrstuvwxyz_0123456789-ABCDEFGHIJKLMNO",PATH=WorkerRequestContract.BASE+"/documents";
 @org.junit.jupiter.api.BeforeAll static void guard(){String u=System.getenv("LESSON12_DB_URL");if(u==null||!(u.matches("jdbc:postgresql://127\\.0\\.0\\.1:15497/lesson18_artifacts(?:\\?.*)?")||("true".equals(System.getenv("GITHUB_ACTIONS"))&&u.matches("jdbc:postgresql://(?:127\\.0\\.0\\.1|localhost):5432/enterprise_ci(?:\\?.*)?"))))throw new IllegalStateException("Dedicated DB required");}
 ServiceCallAuthorizer tickets(){return new ServiceCallAuthorizer(security,authorization);}
 ServiceExecutionContext.Context context(){UUID run=UUID.randomUUID();authorization.registerResource(alice,new ResourceRef("run",run.toString()));return tickets().bindOwnedExecution(alice,run,Instant.now().plusSeconds(20));}
 MockHttpServletRequest request(String ticket){var r=new MockHttpServletRequest("GET",PATH);r.addHeader("Authorization","Bearer "+TOKEN);r.addHeader(WorkerRequestContract.TICKET_HEADER,ticket);r.addHeader("traceparent","00-"+"a".repeat(32)+"-"+"b".repeat(16)+"-01");return r;}
 String ticket(ServiceExecutionContext.Context c){return tickets().issueForExecution(alice,WorkerRequestContract.AUDIENCE,"knowledge.read",null,WorkerRequestContract.hash("GET",PATH,null,new byte[0]),c.runId());}
 @Test void filterRecoversOnlyTicketContextAndLegacyHasNone()throws Exception {
  var f=new WorkerAuthenticationFilter(tickets(),authorization,TOKEN);var c=context();var result=new MockHttpServletResponse();
  f.doFilter(request(ticket(c)),result,(a,b)->{assertEquals(c,WorkerAuthenticationFilter.execution((jakarta.servlet.http.HttpServletRequest)a));assertEquals(alice,WorkerAuthenticationFilter.actor((jakarta.servlet.http.HttpServletRequest)a));b.getOutputStream().write(1);});assertEquals(200,result.getStatus());
  String old=tickets().issue(alice,WorkerRequestContract.AUDIENCE,"knowledge.read",null,WorkerRequestContract.hash("GET",PATH,null,new byte[0]));var r=request(old);r.setAttribute(WorkerAuthenticationFilter.EXECUTION_ATTRIBUTE,c);
  f.doFilter(r,new MockHttpServletResponse(),(a,b)->assertNull(WorkerAuthenticationFilter.execution((jakarta.servlet.http.HttpServletRequest)a)));
 }
 @Test void filterRejectsExpiryBeforeWorkAndBeforePublication()throws Exception {
  var f=new WorkerAuthenticationFilter(tickets(),authorization,TOKEN);var c=context();String t=ticket(c);expire(c);var calls=new AtomicInteger();var out=new MockHttpServletResponse();f.doFilter(request(t),out,(a,b)->calls.incrementAndGet());assertEquals(401,out.getStatus());assertEquals(0,calls.get());
  UUID secondRun=UUID.randomUUID();authorization.registerResource(alice,new ResourceRef("run",secondRun.toString()));var second=tickets().bindOwnedExecution(alice,secondRun,Instant.now().plusSeconds(1));out=new MockHttpServletResponse();f.doFilter(request(ticket(second)),out,(a,b)->{try{Thread.sleep(1200);}catch(InterruptedException interrupted){Thread.currentThread().interrupt();throw new java.io.IOException(interrupted);}b.getOutputStream().write("secret".getBytes());});assertEquals(504,out.getStatus());assertFalse(out.getContentAsString().contains("secret"));
 }
 void expire(ServiceExecutionContext.Context c){security.tx(x->{try(var s=SecurityDatabase.statement(x,"UPDATE service_execution_context SET deadline=clock_timestamp()-interval '1 second' WHERE run_id=?",c.runId())){s.executeUpdate();}return null;});}
 @Test void runRevokedDuringWorkPreventsPublication()throws Exception {
  var c=context();var out=new MockHttpServletResponse();var f=new WorkerAuthenticationFilter(tickets(),authorization,TOKEN);
  f.doFilter(request(ticket(c)),out,(a,b)->{security.tx(x->{try(var s=SecurityDatabase.statement(x,"UPDATE resource_owner SET state='ARCHIVED' WHERE resource_type='run' AND resource_id=?",c.runId().toString())){s.executeUpdate();}return null;});b.getOutputStream().write("unpublished-secret".getBytes());});
  assertEquals(403,out.getStatus());assertFalse(out.getContentAsString().contains("unpublished-secret"));
 }
 @Test void clientSendsOpaqueTicketBoundToContextAndExpiredNeverDispatches()throws Exception {
  var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);var calls=new AtomicInteger();var revoked=new AtomicBoolean();var c=context();server.createContext(PATH,e->{calls.incrementAndGet();var got=tickets().consumeDelegation(e.getRequestHeaders().getFirst(WorkerRequestContract.TICKET_HEADER),WorkerRequestContract.AUDIENCE,"knowledge.read",WorkerRequestContract.hash("GET",PATH,null,e.getRequestBody().readAllBytes()));assertEquals(c,got.execution());assertNull(e.getRequestHeaders().getFirst("X-Execution-Run"));if(revoked.get())security.tx(x->{try(var q=SecurityDatabase.statement(x,"UPDATE resource_owner SET state='ARCHIVED' WHERE resource_type='run' AND resource_id=?",c.runId().toString())){q.executeUpdate();}return null;});e.sendResponseHeaders(200,2);e.getResponseBody().write("{}".getBytes());e.close();});server.start();
  try{var client=new ScopedKnowledgeClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),TOKEN,tickets(),authorization);assertEquals(200,client.exchangeForExecution(alice,"GET",PATH,null,new byte[0],Duration.ofSeconds(5),c).status());revoked.set(true);assertEquals(403,assertThrows(SecurityFailure.class,()->client.exchangeForExecution(alice,"GET",PATH,null,new byte[0],Duration.ofSeconds(5),c)).status());expire(c);assertThrows(SecurityFailure.class,()->client.exchangeForExecution(alice,"GET",PATH,null,new byte[0],Duration.ofSeconds(5),c));assertEquals(2,calls.get());}finally{server.stop(0);}
 }
 @Test void shorterExecutionDeadlineBoundsActuallyStartedResponse()throws Exception {
  var received=new java.util.concurrent.CountDownLatch(1);var release=new java.util.concurrent.CountDownLatch(1);
  var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  server.createContext(PATH,e->{tickets().consumeDelegation(e.getRequestHeaders().getFirst(WorkerRequestContract.TICKET_HEADER),WorkerRequestContract.AUDIENCE,"knowledge.read",WorkerRequestContract.hash("GET",PATH,null,e.getRequestBody().readAllBytes()));try{e.sendResponseHeaders(200,4);received.countDown();release.await(10,java.util.concurrent.TimeUnit.SECONDS);e.getResponseBody().write("body".getBytes());}catch(Exception ignored){}finally{e.close();}});server.start();
  UUID run=UUID.randomUUID();authorization.registerResource(alice,new ResourceRef("run",run.toString()));var c=tickets().bindOwnedExecution(alice,run,Instant.now().plusSeconds(2));
  try{var client=new ScopedKnowledgeClient(URI.create("http://127.0.0.1:"+server.getAddress().getPort()),TOKEN,tickets(),authorization);long before=System.nanoTime();assertTimeoutPreemptively(Duration.ofSeconds(4),()->{var failure=assertThrows(SecurityFailure.class,()->client.exchangeForExecution(alice,"GET",PATH,null,new byte[0],Duration.ofSeconds(5),c));assertEquals(504,failure.status());});assertEquals(0,received.getCount());assertTrue(Duration.ofNanos(System.nanoTime()-before).compareTo(Duration.ofMillis(3500))<0);}finally{release.countDown();server.stop(0);}
 }
}
