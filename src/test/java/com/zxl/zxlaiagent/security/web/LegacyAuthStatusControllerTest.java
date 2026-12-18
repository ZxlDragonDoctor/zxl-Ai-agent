package com.zxl.zxlaiagent.security.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zxl.zxlaiagent.security.AuthenticationService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class LegacyAuthStatusControllerTest {
 private final ApplicationContextRunner contexts=new ApplicationContextRunner()
  .withUserConfiguration(SecurityModeConfiguration.class,AuthController.class,LegacyAuthStatusController.class);

 @Test void absentModeRegistersOnlyExplicitDemoStatusWithoutAuthenticationDependency(){
  contexts.run(context->{
   assertNull(context.getStartupFailure());assertEquals(1,context.getBeansOfType(LegacyAuthStatusController.class).size());
   assertTrue(context.getBeansOfType(AuthController.class).isEmpty());assertTrue(context.getBeansOfType(AuthenticationService.class).isEmpty());
  });
 }
 @Test void explicitLegacyModeRegistersOnlyDemoStatusWithoutAuthenticationDependency(){
  contexts.withPropertyValues("agent.security.mode=legacy-demo").run(context->{
   assertNull(context.getStartupFailure());assertEquals(1,context.getBeansOfType(LegacyAuthStatusController.class).size());
   assertTrue(context.getBeansOfType(AuthController.class).isEmpty());assertTrue(context.getBeansOfType(AuthenticationService.class).isEmpty());
  });
 }
 @Test void requiredModeRegistersOnlyFormalControllerUsingMockAuthentication(){
  var authentication=mock(AuthenticationService.class);
  contexts.withPropertyValues("agent.security.mode=required").withBean(AuthenticationService.class,()->authentication).run(context->{
   assertNull(context.getStartupFailure());assertEquals(1,context.getBeansOfType(AuthController.class).size());
   assertTrue(context.getBeansOfType(LegacyAuthStatusController.class).isEmpty());verifyNoInteractions(authentication);
  });
 }
 @Test void invalidModeFailsStartupInsteadOfSelectingDemo(){
  for(String mode:new String[]{"requird","false","REQUIRED","legacy",""}){
   contexts.withPropertyValues("agent.security.mode="+mode).run(context->{
    assertNotNull(context.getStartupFailure());Throwable cause=context.getStartupFailure();
    while(cause.getCause()!=null)cause=cause.getCause();
    assertEquals("Unsupported agent security mode",cause.getMessage());
   });
  }
 }
 private MockMvc demoMvc(){
  var mapper=new ObjectMapper().setSerializationInclusion(JsonInclude.Include.NON_NULL);
  return MockMvcBuilders.standaloneSetup(new LegacyAuthStatusController())
   .setMessageConverters(new MappingJackson2HttpMessageConverter(mapper)).build();
 }
 @Test void httpStatusKeepsExplicitNullFieldsUnderGlobalNonNullAndDoesNotCreateCookies()throws Exception{
  var response=demoMvc().perform(get("/auth/status").cookie(new Cookie("ZXL_SESSION","synthetic-ignored")))
   .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
   .andExpect(header().doesNotExist("Set-Cookie")).andExpect(content().contentTypeCompatibleWith("application/json"))
   .andReturn().getResponse();
  var body=new ObjectMapper().readTree(response.getContentAsByteArray());
  var fields=new java.util.HashSet<String>();body.fieldNames().forEachRemaining(fields::add);
  assertEquals(4,body.size());assertEquals(Set.of("mode","authenticated","principal","csrfToken"),fields);
  assertEquals("legacy-demo",body.get("mode").textValue());assertFalse(body.get("authenticated").booleanValue());
  assertTrue(body.has("principal")&&body.get("principal").isNull());assertTrue(body.has("csrfToken")&&body.get("csrfToken").isNull());
 }
 @Test void demoControllerHasNoLoginLogoutRoutesAndStatusIsGetOnly()throws Exception{
  var mvc=demoMvc();
  mvc.perform(post("/auth/login")).andExpect(status().isNotFound());
  mvc.perform(post("/auth/logout")).andExpect(status().isNotFound());
  mvc.perform(get("/auth/login")).andExpect(status().isNotFound());
  mvc.perform(post("/auth/status")).andExpect(status().isMethodNotAllowed());
 }
 @Test void requiredHttpStatusRemainsFormalAndDoesNotCallDatabase()throws Exception{
  var authentication=mock(AuthenticationService.class);
  contexts.withPropertyValues("agent.security.mode=required").withBean(AuthenticationService.class,()->authentication).run(context->{
   var mvc=MockMvcBuilders.standaloneSetup(context.getBean(AuthController.class)).build();
   mvc.perform(get("/auth/status")).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
    .andExpect(jsonPath("$.mode").value("required")).andExpect(jsonPath("$.authenticated").value(false))
    .andExpect(jsonPath("$.csrfToken").isString());
   verifyNoInteractions(authentication);
  });
 }
}
