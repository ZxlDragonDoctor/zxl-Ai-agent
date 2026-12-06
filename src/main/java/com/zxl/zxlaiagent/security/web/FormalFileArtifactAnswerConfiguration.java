package com.zxl.zxlaiagent.security.web;
import com.zxl.zxlaiagent.artifact.*;
import com.zxl.zxlaiagent.artifact.answer.*;
import com.zxl.zxlaiagent.agent.stream.DashScopeAgentStreamer;
import com.zxl.zxlaiagent.conversation.agent.FileArtifactAnswerProvider;
import com.zxl.zxlaiagent.security.AuthorizationService;
import com.zxl.zxlaiagent.usage.ScopedModelBudgetFactory;
import org.springframework.context.annotation.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;

@Configuration(proxyBeanMethods=false)
@ConditionalOnExpression("'${agent.security.mode:legacy-demo}' == 'required' && ${agent.artifact.enabled:false} && ${agent.artifact.file-answer.enabled:false} && ${agent.usage.enabled:false}")
@Import(FileArtifactAnswerController.class)
public class FormalFileArtifactAnswerConfiguration {
 @Bean public FileArtifactAnswerFactory fileArtifactAnswerFactory(ArtifactCoordinator coordinator,ControlledArtifactService artifacts,AuthorizationService authorization,DashScopeAgentStreamer streamer,ScopedModelBudgetFactory budgets){if(!budgets.enabled())throw new IllegalStateException("FILE_MODEL_BUDGET_REQUIRED");return new FileArtifactAnswerFactory(coordinator,artifacts,authorization,streamer,budgets);}
 @Bean public FileArtifactAnswerProvider fileArtifactAnswerProvider(FileArtifactAnswerFactory factory){return new FileArtifactAnswerProvider(factory);}
}
