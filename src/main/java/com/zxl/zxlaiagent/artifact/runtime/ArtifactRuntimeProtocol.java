package com.zxl.zxlaiagent.artifact.runtime;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Infrastructure contract only. No actor identity, raw input, path, command or image is accepted. */
public final class ArtifactRuntimeProtocol {
 public static final String PATH="/internal/artifact-executions";
 public static final ObjectMapper JSON=new ObjectMapper().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION).enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
 private ArtifactRuntimeProtocol(){}
 public record Request(UUID executionId,UUID runId,UUID inputId,String inputSha256,String cancelSecret,int budgetMs){
  public Request{if(executionId==null||runId==null||inputId==null||inputSha256==null||!inputSha256.matches("[0-9a-f]{64}")||cancelSecret==null||!cancelSecret.matches("[A-Za-z0-9_-]{32,128}")||budgetMs<1||budgetMs>10000)throw new IllegalArgumentException("INVALID_ARTIFACT_REQUEST");}
  @Override public String toString(){return "ArtifactRuntimeRequest["+executionId+"]";}
 }
 public static Request parse(byte[] body){
  try{if(body==null||body.length>2048)throw new IllegalArgumentException();JsonNode n=JSON.readTree(body);if(n==null||!n.isObject()||n.size()!=6||!n.path("budgetMs").isIntegralNumber()||!n.path("budgetMs").canConvertToInt())throw new IllegalArgumentException();
   for(String k:List.of("executionId","runId","inputId","inputSha256","cancelSecret"))if(!n.path(k).isTextual())throw new IllegalArgumentException();
   UUID execution=UUID.fromString(n.path("executionId").asText()),run=UUID.fromString(n.path("runId").asText()),input=UUID.fromString(n.path("inputId").asText());
   if(!execution.toString().equals(n.path("executionId").asText())||!run.toString().equals(n.path("runId").asText())||!input.toString().equals(n.path("inputId").asText()))throw new IllegalArgumentException();
   return new Request(execution,run,input,n.path("inputSha256").asText(),n.path("cancelSecret").asText(),n.path("budgetMs").asInt());
  }catch(Exception invalid){throw new IllegalArgumentException("INVALID_ARTIFACT_REQUEST");}
 }
 public static String sha(byte[] bytes){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}catch(Exception impossible){throw new IllegalStateException(impossible);}}
 public static boolean matchesExcerpt(byte[] input,String excerpt,boolean truncated){String text=new String(input,StandardCharsets.UTF_8);int count=text.codePointCount(0,text.length());return excerpt!=null&&excerpt.equals(text.substring(0,text.offsetByCodePoints(0,Math.min(240,count))))&&truncated==(count>240);}
 public static boolean equalSecret(String supplied,String expected){return supplied!=null&&expected!=null&&supplied.length()<=256&&MessageDigest.isEqual(supplied.getBytes(StandardCharsets.UTF_8),expected.getBytes(StandardCharsets.UTF_8));}
}
