package com.zxl.zxlaiagent.conversation.agent;
import com.zxl.zxlaiagent.agent.ToolCallAgent;
import com.zxl.zxlaiagent.agent.model.*;
import com.zxl.zxlaiagent.artifact.answer.FileArtifactAnswerFactory;
import com.zxl.zxlaiagent.security.*;
import org.springframework.ai.chat.messages.*;
import org.springframework.ai.tool.ToolCallback;
import java.time.Duration;
import java.util.*;

public final class FileArtifactAnswerProvider implements ConversationAgentProvider {
 private final FileArtifactAnswerFactory factory;
 public FileArtifactAnswerProvider(FileArtifactAnswerFactory factory){this.factory=Objects.requireNonNull(factory);}
 public AgentDefinition definition(){return new AgentDefinition("file-artifact-answer","文件摘录问答","File artifact answer","授权固定Docker摘录后基于文件来源回答","Answer from an authorized fixed-worker file excerpt");}
 public List<String> executionPermissions(){return List.of("artifact.create");}
 public boolean supportsAuthenticatedExecution(){return true;}
 public ToolCallAgent create(){throw new SecurityFailure("UNAUTHENTICATED",401);}
 public ToolCallAgent create(ActorRef actor,AgentRunOptions options){
  if(actor==null)throw new SecurityFailure("UNAUTHENTICATED",401);
  if(options==null||options.fileInput()==null||options.skillId()!=null||options.skillVersion()!=null)throw new IllegalArgumentException("FILE_INPUT_REQUIRED");var document=options.fileInput();
  var agent=new ToolCallAgent(new ToolCallback[0]){public String step(){
   if(!hasOperationBoundary()||getRunId()==null||getConversationId()==null)throw new SecurityFailure("SCOPED_EXECUTION_CONTEXT_REQUIRED",403);
   String question=getMessageList().stream().filter(UserMessage.class::isInstance).reduce((a,b)->b).orElseThrow().getText();
   long deadline=System.nanoTime()+Duration.ofSeconds(30).toNanos();
   java.util.function.BooleanSupplier stopped=()->isStreamClosed()||System.nanoTime()>=deadline;
   var runner=factory.create(actor,UUID.fromString(getConversationId()),UUID.fromString(getRunId()),localExecutionBoundary(),stopped);
   long remaining=deadline-System.nanoTime();if(remaining<=0)throw new java.util.concurrent.CancellationException("FILE_ANSWER_DEADLINE");
   String answer=runner.answer(question,document,Duration.ofNanos(remaining),this::emitExecutionEvent);
   if(isStreamClosed())throw new java.util.concurrent.CancellationException("FILE_ANSWER_CANCELLED");
   getMessageList().add(new AssistantMessage(answer));emitExecutionEvent(AgentExecutionEvent.of("ANSWER_DELTA",getCurrentStep(),answer,"running"));finishRun(AgentEndReason.ANSWER_READY);return answer;
  }};
  agent.setName("FileArtifactAnswer");agent.setMaxSteps(1);agent.setSystemPrompt("文件由正式授权摘录链提供，不从历史消息取得文件正文或权限。");return agent;
 }
}
