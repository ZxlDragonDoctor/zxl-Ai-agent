package com.zxl.zxlaiagent.artifact;

import com.zxl.zxlaiagent.security.SecurityFailure;
import com.zxl.zxlaiagent.security.web.AuthenticatedRequest;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

/** Current-authority content endpoint. No paths or worker credentials enter the browser contract. */
@RestController
@RequestMapping("/ai/learning/artifacts")
@ConditionalOnExpression("'${agent.security.mode:legacy-demo}' == 'required' && ${agent.artifact.enabled:false}")
public final class ArtifactController {
 private final ControlledArtifactService artifacts;
 public ArtifactController(ControlledArtifactService artifacts){this.artifacts=Objects.requireNonNull(artifacts);}
 private static UUID canonical(String value){
  try{UUID id=UUID.fromString(value);if(!id.toString().equals(value))throw new IllegalArgumentException();return id;}
  catch(RuntimeException invalid){throw new SecurityFailure("INVALID_ARTIFACT_REQUEST",400);}
 }
 private static UUID checkedRun(HttpServletRequest request,String value){
  var parameters=request.getParameterMap();
  if(parameters.size()!=1||!parameters.containsKey("runId")||parameters.get("runId").length!=1||!Objects.equals(parameters.get("runId")[0],value))
   throw new SecurityFailure("INVALID_ARTIFACT_REQUEST",400);
  return canonical(value);
 }
 private static HttpHeaders headers(){
  var headers=new HttpHeaders();headers.setCacheControl("no-store");headers.set("X-Content-Type-Options","nosniff");return headers;
 }
 @GetMapping("/{id}")
 public ResponseEntity<byte[]> read(HttpServletRequest request,@PathVariable("id") String id,@RequestParam("runId") String runId){
  var actor=AuthenticatedRequest.require(request).ref();UUID resource=canonical(id),run=checkedRun(request,runId);
  var artifact=artifacts.read(actor,run,resource);byte[] bytes=artifact.content();
  try{
   if(!resource.equals(artifact.id())||!run.equals(artifact.runId())||!"ACTIVE".equals(artifact.state())||artifact.expiresAt()==null||!artifact.expiresAt().isAfter(Instant.now())
       ||bytes==null||bytes.length==0||bytes.length>8192||bytes.length!=artifact.sizeBytes())throw new IllegalArgumentException();
   StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes));
   if(!HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)).equals(artifact.sha256()))throw new IllegalArgumentException();
  }catch(Exception invalid){throw new SecurityFailure("ARTIFACT_UNAVAILABLE",404);}
  var headers=headers();headers.setContentType(new MediaType("text","plain",StandardCharsets.UTF_8));headers.setContentLength(bytes.length);
  return new ResponseEntity<>(bytes,headers,HttpStatus.OK);
 }
 @DeleteMapping("/{id}")
 public ResponseEntity<Void> delete(HttpServletRequest request,@PathVariable("id") String id,@RequestParam("runId") String runId){
  var actor=AuthenticatedRequest.require(request).ref();UUID resource=canonical(id),run=checkedRun(request,runId);
  artifacts.delete(actor,run,resource);return new ResponseEntity<>(headers(),HttpStatus.NO_CONTENT);
 }
}
