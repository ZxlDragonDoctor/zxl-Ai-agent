package com.zxl.zxlaiagent.conversation.agent;

import com.zxl.zxlaiagent.agent.ToolCallAgent;
import com.zxl.zxlaiagent.agent.model.*;
import com.zxl.zxlaiagent.artifact.ArtifactCoordinator;
import com.zxl.zxlaiagent.security.*;
import org.springframework.ai.chat.messages.*;
import org.springframework.ai.tool.ToolCallback;
import java.nio.*;
import java.nio.charset.*;
import java.time.Duration;
import java.util.*;

/** Registered by formal configuration; ordinary chat has no Docker/model capability. */
public final class IsolatedExcerptProvider implements ConversationAgentProvider {
 private final ArtifactCoordinator coordinator;
 public IsolatedExcerptProvider(ArtifactCoordinator coordinator){this.coordinator=Objects.requireNonNull(coordinator);}
 public AgentDefinition definition(){return new AgentDefinition("isolated-excerpt","隔离文本摘录","Isolated excerpt","固定worker生成受授权小文本产物","Fixed worker creates an authorized small-text artifact");}
 public List<String> executionPermissions(){return List.of("artifact.create");}
 public boolean supportsAuthenticatedExecution(){return true;}
 public ToolCallAgent create(){throw new SecurityFailure("UNAUTHENTICATED",401);}
 public ToolCallAgent create(ActorRef actor,AgentRunOptions options){
  if(actor==null)throw new SecurityFailure("UNAUTHENTICATED",401);if(options!=null&&!options.isEmpty())throw new IllegalArgumentException("AGENT_DOES_NOT_ACCEPT_SKILL_SELECTION");
  var agent=new ToolCallAgent(new ToolCallback[0]){public String step(){
   if(!hasOperationBoundary()||getRunId()==null||getConversationId()==null)throw new SecurityFailure("SCOPED_EXECUTION_CONTEXT_REQUIRED",403);
   String input=getMessageList().stream().filter(UserMessage.class::isInstance).reduce((a,b)->b).orElseThrow().getText();byte[] bytes;
   try{ByteBuffer encoded=StandardCharsets.UTF_8.newEncoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).encode(CharBuffer.wrap(input));bytes=new byte[encoded.remaining()];encoded.get(bytes);}catch(CharacterCodingException invalid){throw new IllegalArgumentException("ARTIFACT_INVALID_UTF8");}
   var result=coordinator.execute(actor,UUID.fromString(getRunId()),bytes,Duration.ofSeconds(30),localExecutionBoundary(),this::isStreamClosed,this::emitExecutionEvent);
   if(isStreamClosed())throw new java.util.concurrent.CancellationException("ARTIFACT_CANCELLED");
   String text=switch(result.status()){case SUCCEEDED->"摘录产物已保存，请通过授权读取查看。 / Excerpt saved; use authorized read to view it.";case PENDING->"执行已登记，未重复派发。 / Execution already admitted; no duplicate dispatch.";default->"摘录未完成，未发布正文。 / Excerpt incomplete; no content published.";};
   getMessageList().add(new AssistantMessage(text));emitExecutionEvent(AgentExecutionEvent.of("ANSWER_DELTA",getCurrentStep(),text,"running"));finishRun(switch(result.status()){case SUCCEEDED,PENDING->AgentEndReason.ANSWER_READY;case CANCELLED->AgentEndReason.OUTPUT_INTERRUPTED;default->AgentEndReason.EXECUTION_ERROR;});return text;
  }};
  agent.setName("IsolatedExcerpt");agent.setMaxSteps(1);agent.setSystemPrompt("固定摘录执行，无模型调用。正文仅经授权产物接口读取。");return agent;
 }
}
