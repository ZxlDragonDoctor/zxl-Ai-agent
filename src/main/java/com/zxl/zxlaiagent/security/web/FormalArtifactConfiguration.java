package com.zxl.zxlaiagent.security.web;

import com.zxl.zxlaiagent.artifact.*;
import com.zxl.zxlaiagent.artifact.client.ArtifactRuntimeClient;
import com.zxl.zxlaiagent.conversation.agent.IsolatedExcerptProvider;
import com.zxl.zxlaiagent.security.*;
import java.net.URI;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;

/** Opt-in only. The main JVM calls a fixed controller service and never owns a Docker socket. */
@Configuration(proxyBeanMethods=false)
@ConditionalOnExpression("'${agent.security.mode:legacy-demo}' == 'required' && ${agent.artifact.enabled:false}")
@Import(ArtifactController.class)
public class FormalArtifactConfiguration {
 @Bean public ControlledArtifactService controlledArtifactService(SecurityDatabase db,AuthorizationService authorization){
  return new ControlledArtifactService(db,authorization);
 }
 @Bean public ArtifactRuntimeClient artifactRuntimeClient(Environment environment,ServiceCallAuthorizer tickets){
  String token=environment.getProperty("agent.artifact.internal-service-token",
   environment.getProperty("LESSON18_INTERNAL_SERVICE_TOKEN",environment.getProperty("agent.security.internal-service-token",environment.getProperty("LESSON17_INTERNAL_SERVICE_TOKEN"))));
  return new ArtifactRuntimeClient(URI.create(environment.getRequiredProperty("agent.artifact.worker-origin")),token,tickets);
 }
 @Bean public ArtifactCoordinator artifactCoordinator(ControlledArtifactService artifacts,ArtifactRuntimeClient client){return new ArtifactCoordinator(artifacts,client);}
 @Bean public IsolatedExcerptProvider isolatedExcerptProvider(ArtifactCoordinator coordinator){return new IsolatedExcerptProvider(coordinator);}
}
