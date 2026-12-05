package com.zxl.zxlaiagent.security.web;

import com.zxl.zxlaiagent.artifact.*;
import com.zxl.zxlaiagent.artifact.client.ArtifactRuntimeClient;
import com.zxl.zxlaiagent.conversation.agent.IsolatedExcerptProvider;
import com.zxl.zxlaiagent.security.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class FormalArtifactConfigurationTest {
 private final ApplicationContextRunner context=new ApplicationContextRunner().withUserConfiguration(FormalArtifactConfiguration.class)
  .withBean(SecurityDatabase.class,()->mock(SecurityDatabase.class))
  .withBean(AuthorizationService.class,()->mock(AuthorizationService.class))
  .withBean(ServiceCallAuthorizer.class,()->mock(ServiceCallAuthorizer.class));
 @Test void explicitFormalOptInRegistersWholeClosedLoopWithoutOpeningNetwork(){
  context.withPropertyValues("agent.security.mode=required","agent.artifact.enabled=true","agent.artifact.worker-origin=http://127.0.0.1:18138",
    "agent.artifact.internal-service-token=Fixture-only-AbCdEfGhIjKlMnOpQrStUvWxYz_0123456789")
   .run(c->assertThat(c).hasNotFailed().hasSingleBean(ControlledArtifactService.class).hasSingleBean(ArtifactRuntimeClient.class)
    .hasSingleBean(ArtifactCoordinator.class).hasSingleBean(IsolatedExcerptProvider.class).hasSingleBean(ArtifactController.class));
 }
 @Test void disabledAndLegacyConfigurationsDoNotRegisterArtifactCapabilities(){
  for(String mode:new String[]{"legacy-demo","required"})for(String enabled:new String[]{"false","true"}){
   if(mode.equals("required")&&enabled.equals("true"))continue;
   context.withPropertyValues("agent.security.mode="+mode,"agent.artifact.enabled="+enabled)
    .run(c->assertThat(c).hasNotFailed().doesNotHaveBean(ControlledArtifactService.class).doesNotHaveBean(ArtifactRuntimeClient.class)
     .doesNotHaveBean(ArtifactCoordinator.class).doesNotHaveBean(IsolatedExcerptProvider.class).doesNotHaveBean(ArtifactController.class));
  }
  context.withPropertyValues("agent.security.mode=required").run(c->assertThat(c).hasNotFailed().doesNotHaveBean(ArtifactController.class));
 }
 @Test void enabledConfigurationWithoutExplicitOriginOrCredentialFailsClosed(){
  context.withPropertyValues("agent.security.mode=required","agent.artifact.enabled=true").run(c->assertThat(c).hasFailed());
 }
 @Test void existingServiceCredentialIsCompatibleAndControllerDiscoveryDoesNotDuplicate(){
  context.withUserConfiguration(ArtifactController.class).withPropertyValues("agent.security.mode=required","agent.artifact.enabled=true",
    "agent.artifact.worker-origin=http://127.0.0.1:18138","agent.security.internal-service-token=Fixture-only-AbCdEfGhIjKlMnOpQrStUvWxYz_0123456789")
   .run(c->assertThat(c).hasNotFailed().hasSingleBean(ArtifactRuntimeClient.class).hasSingleBean(ArtifactController.class));
 }
}
