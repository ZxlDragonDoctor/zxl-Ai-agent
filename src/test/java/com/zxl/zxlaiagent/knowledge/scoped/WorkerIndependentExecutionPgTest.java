package com.zxl.zxlaiagent.knowledge.scoped;
import com.zxl.zxlaiagent.security.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class WorkerIndependentExecutionPgTest extends ScopedKnowledgePgTest {
 static final String TOKEN="abcdefghijklmnopqrstuvwxyz_0123456789-ABCDEFGHIJKLMNO",PATH=WorkerRequestContract.BASE+"/documents";
 @org.junit.jupiter.api.BeforeAll static void guard(){WorkerExecutionTransportPgTest.guard();}
 ServiceCallAuthorizer tickets(){return new ServiceCallAuthorizer(security,authorization);}
 MockHttpServletRequest request(ServiceExecutionContext.Context context){var r=new MockHttpServletRequest("GET",PATH);r.addHeader("Authorization","Bearer "+TOKEN);String hash=WorkerRequestContract.hash("GET",PATH,null,new byte[0]);r.addHeader(WorkerRequestContract.TICKET_HEADER,context==null?tickets().issue(alice,WorkerRequestContract.AUDIENCE,"knowledge.read",null,hash):tickets().issueForExecution(alice,WorkerRequestContract.AUDIENCE,"knowledge.read",null,hash,context.runId()));return r;}
 @Test void independentlyBoundRunMustRemainOwnedUntilPublication()throws Exception {
  var out=new MockHttpServletResponse();new WorkerAuthenticationFilter(tickets(),authorization,TOKEN).doFilter(request(null),out,(raw,response)->{
   var r=(jakarta.servlet.http.HttpServletRequest)raw;var c=tickets().createIndependentExecution(alice,Instant.now().plusSeconds(10));WorkerAuthenticationFilter.bindExecution(r,c);assertEquals(c,WorkerAuthenticationFilter.execution(r));
   security.tx(x->{try(var s=SecurityDatabase.statement(x,"UPDATE resource_owner SET state='ARCHIVED' WHERE resource_type='run' AND resource_id=?",c.runId().toString())){s.executeUpdate();}return null;});response.getOutputStream().write("secret".getBytes());
  });assertEquals(403,out.getStatus());assertFalse(out.getContentAsString().contains("secret"));
 }
 @Test void independentDeadlineStillAppliesAtFilterPublication()throws Exception {
  var out=new MockHttpServletResponse();new WorkerAuthenticationFilter(tickets(),authorization,TOKEN).doFilter(request(null),out,(raw,response)->{var c=tickets().createIndependentExecution(alice,Instant.now().plusSeconds(1));WorkerAuthenticationFilter.bindExecution((jakarta.servlet.http.HttpServletRequest)raw,c);try{Thread.sleep(1200);}catch(InterruptedException ex){Thread.currentThread().interrupt();throw new java.io.IOException(ex);}response.getOutputStream().write("secret".getBytes());});assertEquals(504,out.getStatus());assertFalse(out.getContentAsString().contains("secret"));
 }
 @Test void originalTicketContextCannotBeReplacedOrExtended()throws Exception {
  var original=tickets().createIndependentExecution(alice,Instant.now().plusSeconds(10));var out=new MockHttpServletResponse();new WorkerAuthenticationFilter(tickets(),authorization,TOKEN).doFilter(request(original),out,(raw,response)->{var r=(jakarta.servlet.http.HttpServletRequest)raw;WorkerAuthenticationFilter.bindExecution(r,original);assertThrows(SecurityFailure.class,()->WorkerAuthenticationFilter.bindExecution(r,new ServiceExecutionContext.Context(original.runId(),original.deadline().plusSeconds(1))));var other=tickets().createIndependentExecution(alice,Instant.now().plusSeconds(10));assertThrows(SecurityFailure.class,()->WorkerAuthenticationFilter.bindExecution(r,other));assertEquals(original,WorkerAuthenticationFilter.execution(r));});assertEquals(200,out.getStatus());
 }
 @Test void unfilteredRequestAttributesCannotCreateTrustedHolder(){var c=tickets().createIndependentExecution(alice,Instant.now().plusSeconds(10));var r=new MockHttpServletRequest();r.setAttribute(WorkerAuthenticationFilter.EXECUTION_ATTRIBUTE,c);assertNull(WorkerAuthenticationFilter.execution(r));assertThrows(SecurityFailure.class,()->WorkerAuthenticationFilter.bindExecution(r,c));}
 @Test void foreignActorContextCannotBeBound()throws Exception {
  var other=tickets().createIndependentExecution(bob,Instant.now().plusSeconds(10));var out=new MockHttpServletResponse();new WorkerAuthenticationFilter(tickets(),authorization,TOKEN).doFilter(request(null),out,(raw,response)->{var r=(jakarta.servlet.http.HttpServletRequest)raw;assertThrows(SecurityFailure.class,()->WorkerAuthenticationFilter.bindExecution(r,other));assertNull(WorkerAuthenticationFilter.execution(r));});assertEquals(200,out.getStatus());
 }
 @Test void shorterLocalRequestDeadlineProtectsPublication()throws Exception {
  var parent=tickets().createIndependentExecution(alice,Instant.now().plusSeconds(25));var out=new MockHttpServletResponse();
  new WorkerAuthenticationFilter(tickets(),authorization,TOKEN).doFilter(request(parent),out,(raw,response)->{
   long localDeadline=System.nanoTime()+Duration.ofMillis(200).toNanos();
   WorkerAuthenticationFilter.bindExecution((jakarta.servlet.http.HttpServletRequest)raw,parent,localDeadline);
   WorkerAuthenticationFilter.bindExecution((jakarta.servlet.http.HttpServletRequest)raw,parent); // compatibility call cannot extend the shorter scope
   try{Thread.sleep(300);}catch(InterruptedException ex){Thread.currentThread().interrupt();throw new java.io.IOException(ex);}
   assertTrue(System.nanoTime()>localDeadline);response.getOutputStream().write("secret".getBytes());
  });assertEquals(504,out.getStatus());assertFalse(out.getContentAsString().contains("secret"));
 }
 @Test void localDeadlineWithoutExecutionStillProtectsPublication()throws Exception {
  var out=new MockHttpServletResponse();new WorkerAuthenticationFilter(tickets(),authorization,TOKEN).doFilter(request(null),out,(raw,response)->{
   var r=(jakarta.servlet.http.HttpServletRequest)raw;long end=System.nanoTime()+Duration.ofMillis(200).toNanos();WorkerAuthenticationFilter.constrainDeadline(r,end);WorkerAuthenticationFilter.constrainDeadline(r,end+Duration.ofSeconds(20).toNanos());assertNull(WorkerAuthenticationFilter.execution(r));
   try{Thread.sleep(300);}catch(InterruptedException ex){Thread.currentThread().interrupt();throw new java.io.IOException(ex);}response.getOutputStream().write("secret".getBytes());
  });assertEquals(504,out.getStatus());assertFalse(out.getContentAsString().contains("secret"));
 }
 @Test void deadlineOnlyCannotBeSetByUnfilteredWrapper(){var r=new jakarta.servlet.http.HttpServletRequestWrapper(new MockHttpServletRequest());assertThrows(SecurityFailure.class,()->WorkerAuthenticationFilter.constrainDeadline(r,System.nanoTime()+Duration.ofSeconds(1).toNanos()));}
}
