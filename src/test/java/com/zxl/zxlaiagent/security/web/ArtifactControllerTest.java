package com.zxl.zxlaiagent.security.web;

import com.zxl.zxlaiagent.artifact.*;
import com.zxl.zxlaiagent.security.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ArtifactControllerTest {
 private final UUID id=UUID.fromString("af91ca33-ef21-4b83-9261-e6c299de1e68"),run=UUID.randomUUID();
 private final ControlledArtifactService service=mock(ControlledArtifactService.class);
 private final ArtifactController controller=new ArtifactController(service);
 private final ActorRef actor=new ActorRef("subject","tenant","session",1);
 private MockHttpServletRequest request(){
  var request=new MockHttpServletRequest();request.addParameter("runId",run.toString());
  request.setAttribute(AuthenticatedRequest.ACTOR,new AuthenticatedActor(actor.subjectId(),actor.tenantId(),actor.sessionId(),actor.authenticationVersion(),"employee",1));return request;
 }
 @Test void readReturnsOnlyBoundedUtf8WithPrivateResponseHeaders() throws Exception {
  byte[] body="摘录".getBytes(StandardCharsets.UTF_8);
  String digest=java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(body));
  when(service.read(actor,run,id)).thenReturn(new ControlledArtifact(id,run,ControlledArtifact.Purpose.OUTPUT,"ACTIVE",digest,body.length,Instant.now().plusSeconds(60),body));
  var response=controller.read(request(),id.toString(),run.toString());
  assertArrayEquals(body,response.getBody());assertEquals("no-store",response.getHeaders().getFirst("Cache-Control"));
  assertEquals("nosniff",response.getHeaders().getFirst("X-Content-Type-Options"));assertEquals("text/plain;charset=UTF-8",response.getHeaders().getFirst("Content-Type"));
  verify(service).read(actor,run,id);
 }
 @Test void eachReadAndDeleteUsesTheRequestedRunAndCurrentActor(){
  doThrow(new SecurityFailure("ARTIFACT_UNAVAILABLE",404)).when(service).read(actor,run,id);
  assertThrows(SecurityFailure.class,()->controller.read(request(),id.toString(),run.toString()));
  assertEquals(204,controller.delete(request(),id.toString(),run.toString()).getStatusCode().value());
  verify(service).delete(actor,run,id);
 }
 @Test void malformedCanonicalIdsAndUnexpectedOrRepeatedQueryNeverReachStorage(){
  for(String invalid:new String[]{"1-1-1-1-1",id.toString().toUpperCase(),"../file"})
   assertThrows(SecurityFailure.class,()->controller.read(request(),invalid,run.toString()));
  var extra=request();extra.addParameter("path","secret");assertThrows(SecurityFailure.class,()->controller.read(extra,id.toString(),run.toString()));
  var repeated=request();repeated.addParameter("runId",run.toString());assertThrows(SecurityFailure.class,()->controller.delete(repeated,id.toString(),run.toString()));
  verifyNoInteractions(service);
 }
 @Test void unauthenticatedOrOversizedDataCannotBeReturned(){
  assertThrows(SecurityFailure.class,()->controller.read(new MockHttpServletRequest(),id.toString(),run.toString()));
  when(service.read(actor,run,id)).thenReturn(new ControlledArtifact(id,run,ControlledArtifact.Purpose.OUTPUT,"ACTIVE","a".repeat(64),8193,Instant.now().plusSeconds(60),new byte[8193]));
  assertThrows(SecurityFailure.class,()->controller.read(request(),id.toString(),run.toString()));
 }
 @Test void endpointCatalogueHasExplicitArtifactActionsAndMutationCsrf(){
  String path="/ai/learning/artifacts/"+id;
  var read=EndpointPolicy.classify("GET",path);assertFalse(read.blocked());assertEquals("artifact.readOwn",read.action());assertEquals("artifact",read.resourceType());assertEquals(id.toString(),read.resourceId());assertFalse(read.csrf());
  var delete=EndpointPolicy.classify("DELETE",path);assertEquals("artifact.deleteOwn",delete.action());assertTrue(delete.csrf());
  for(String method:new String[]{"POST","PUT","PATCH","HEAD"})assertTrue(EndpointPolicy.classify(method,path).blocked());
  assertTrue(EndpointPolicy.classify("GET",path.toUpperCase()).blocked());
  assertTrue(EndpointPolicy.classify("GET","/ai/learning/artifacts/1-1-1-1-1").blocked());
 }
 @Test void wrongRunIsPassedToAuthorityAndCannotBorrowOriginalRun(){
  UUID other=UUID.randomUUID();var request=request();request.setParameter("runId",other.toString());
  when(service.read(actor,other,id)).thenThrow(new SecurityFailure("ARTIFACT_UNAVAILABLE",404));
  assertThrows(SecurityFailure.class,()->controller.read(request,id.toString(),other.toString()));
  verify(service).read(actor,other,id);verify(service,never()).read(actor,run,id);
 }
 @Test void missingCsrfStopsArtifactDeleteBeforeController()throws Exception {
  var authentication=mock(AuthenticationService.class);var authorization=mock(AuthorizationService.class);
  var principal=new AuthenticatedActor(actor.subjectId(),actor.tenantId(),actor.sessionId(),1,"employee",1);
  when(authentication.authenticate("cookie")).thenReturn(principal);
  doThrow(new SecurityFailure("CSRF_INVALID",403)).when(authentication).validateCsrf(actor,null);
  var filter=new WebSecurityFilter(authentication,authorization,java.util.Set.of());
  var request=new MockHttpServletRequest("DELETE","/api/ai/learning/artifacts/"+id);request.setContextPath("/api");
  request.setCookies(new jakarta.servlet.http.Cookie("ZXL_SESSION","cookie"));
  var response=new org.springframework.mock.web.MockHttpServletResponse();
  filter.doFilter(request,response,(q,s)->fail("delete reached controller"));
  assertEquals(403,response.getStatus());verifyNoInteractions(service,authorization);
 }
 @Test void productionInterceptorRegistrationAllowsOnlyReviewedArtifactHandler()throws Exception {
  class Registry extends org.springframework.web.servlet.config.annotation.InterceptorRegistry {
   java.util.List<Object> entries(){return getInterceptors();}
  }
  var registry=new Registry();new FormalSecurityConfiguration(new org.springframework.mock.env.MockEnvironment()).addInterceptors(registry);
  var mvc=org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup(controller).setControllerAdvice(new WebSecurityAdvice())
   .addInterceptors(registry.entries().toArray(new org.springframework.web.servlet.HandlerInterceptor[0])).build();
  var principal=new AuthenticatedActor(actor.subjectId(),actor.tenantId(),actor.sessionId(),1,"employee",1);
  mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/ai/learning/artifacts/"+id)
    .param("runId",run.toString()).requestAttr(AuthenticatedRequest.ACTOR,principal))
   .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isNoContent());
  verify(service).delete(actor,run,id);
 }
}
