package com.zxl.zxlaiagent.security.web;
import com.zxl.zxlaiagent.artifact.*;
import com.zxl.zxlaiagent.artifact.answer.*;
import com.zxl.zxlaiagent.agent.stream.DashScopeAgentStreamer;
import com.zxl.zxlaiagent.conversation.agent.FileArtifactAnswerProvider;
import com.zxl.zxlaiagent.conversation.service.AgentConversationService;
import com.zxl.zxlaiagent.security.AuthorizationService;
import com.zxl.zxlaiagent.usage.ScopedModelBudgetFactory;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class FormalFileArtifactAnswerConfigurationTest {
 ApplicationContextRunner context(boolean enabled){var budgets=mock(ScopedModelBudgetFactory.class);when(budgets.enabled()).thenReturn(enabled);return new ApplicationContextRunner().withUserConfiguration(FormalFileArtifactAnswerConfiguration.class).withBean(ArtifactCoordinator.class,()->mock(ArtifactCoordinator.class)).withBean(ControlledArtifactService.class,()->mock(ControlledArtifactService.class)).withBean(AuthorizationService.class,()->mock(AuthorizationService.class)).withBean(DashScopeAgentStreamer.class,()->mock(DashScopeAgentStreamer.class)).withBean(AgentConversationService.class,()->mock(AgentConversationService.class)).withBean(ScopedModelBudgetFactory.class,()->budgets);}
 @Test void fourExplicitSwitchesRequired(){for(String mode:new String[]{"required","legacy-demo"})for(boolean artifact:new boolean[]{true,false})for(boolean feature:new boolean[]{true,false})for(boolean usage:new boolean[]{true,false}){var c=context(true).withPropertyValues("agent.security.mode="+mode,"agent.artifact.enabled="+artifact,"agent.artifact.file-answer.enabled="+feature,"agent.usage.enabled="+usage);if(mode.equals("required")&&artifact&&feature&&usage)c.run(v->assertThat(v).hasNotFailed().hasSingleBean(FileArtifactAnswerProvider.class).hasSingleBean(FileArtifactAnswerController.class));else c.run(v->assertThat(v).hasNotFailed().doesNotHaveBean(FileArtifactAnswerProvider.class).doesNotHaveBean(FileArtifactAnswerController.class));}}
 @Test void disabledFactoryCannotOverrideEnabledAccountingProperty(){context(false).withPropertyValues("agent.security.mode=required","agent.artifact.enabled=true","agent.artifact.file-answer.enabled=true","agent.usage.enabled=true").run(v->assertThat(v).hasFailed());}
 @Test void defaultDoesNotRegisterFileAnswer(){context(true).run(v->assertThat(v).hasNotFailed().doesNotHaveBean(FileArtifactAnswerProvider.class));}
}
