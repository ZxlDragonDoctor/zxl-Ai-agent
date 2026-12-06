package com.zxl.zxlaiagent.artifact.answer;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.*;
import com.zxl.zxlaiagent.agent.stream.*;
import com.zxl.zxlaiagent.conversation.agent.AgentRunOptions;
import com.zxl.zxlaiagent.conversation.service.AgentConversationService;
import com.zxl.zxlaiagent.security.SecurityFailure;
import com.zxl.zxlaiagent.security.web.AuthenticatedRequest;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.MediaType;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import java.util.*;

@RestController
@ConditionalOnExpression("'${agent.security.mode:legacy-demo}' == 'required' && ${agent.artifact.enabled:false} && ${agent.artifact.file-answer.enabled:false} && ${agent.usage.enabled:false}")
public final class FileArtifactAnswerController {
 private final AgentConversationService service;
 public FileArtifactAnswerController(AgentConversationService service){this.service=service;}
 public record Input(UUID conversationId,String question,FileArtifactInput file){@Override public String toString(){return "FileAnswerInput[REDACTED]";}}
 public static Input parse(byte[] body){try{
  if(body==null||body.length==0||body.length>65536)throw new IllegalArgumentException();
  var json=new ObjectMapper().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION).enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);JsonNode n=json.readTree(body);
  if(n==null||!n.isObject()||n.size()!=3)throw new IllegalArgumentException();for(String field:List.of("conversationId","question","document"))if(!n.path(field).isTextual())throw new IllegalArgumentException();
  var id=UUID.fromString(n.path("conversationId").asText());String question=n.path("question").asText();if(!id.toString().equals(n.path("conversationId").asText())||question.isBlank()||question.length()>2000||question.indexOf('\0')>=0)throw new IllegalArgumentException();new FileArtifactInput(question);
  return new Input(id,question,new FileArtifactInput(n.path("document").asText()));
 }catch(Exception invalid){throw new SecurityFailure("INVALID_FILE_ANSWER_REQUEST",400);}}
 @PostMapping(value="/ai/agent/file-answer",consumes=MediaType.APPLICATION_JSON_VALUE,produces=MediaType.TEXT_EVENT_STREAM_VALUE)
 public PreparedAgentStream answer(HttpServletRequest request)throws java.io.IOException{
  var actor=AuthenticatedRequest.require(request).ref();Input input=parse(request.getInputStream().readNBytes(65537));
  if(request.getQueryString()!=null)throw new SecurityFailure("INVALID_FILE_ANSWER_REQUEST",400);
  var stream=service.prepareChat(actor,input.question(),input.conversationId().toString(),new AgentRunOptions(null,null,input.file()));return PreparedAgentStreamInterceptor.attach(request,stream);
 }
}
