package com.zxl.zxlaiagent.artifact.answer;
import com.zxl.zxlaiagent.artifact.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
/** Model projection has no actor, run, private locator or knowledge-chunk impersonation. */
public record FileArtifactEvidence(String sourceKind,String citation,String contentSha256,boolean truncated,String text){
 public FileArtifactEvidence{if(!"FILE_ARTIFACT".equals(sourceKind)||!"F1".equals(citation)||text==null||text.isBlank()||text.codePointCount(0,text.length())>240||!sha(text.getBytes(StandardCharsets.UTF_8)).equals(contentSha256))throw new IllegalArgumentException("FILE_EVIDENCE_INVALID");}
 public static FileArtifactEvidence from(ControlledArtifact output,UUID run,ArtifactCoordinator.Metadata expected,FileArtifactInput input){
  if(output==null||output.purpose()!=ControlledArtifact.Purpose.OUTPUT||!"ACTIVE".equals(output.state())||output.expiresAt()==null||!java.time.Instant.now().isBefore(output.expiresAt())||!run.equals(output.runId())||!output.id().equals(expected.artifactId())||!run.equals(expected.runId())||!output.sha256().equals(expected.sha256())||!"OUTPUT".equals(expected.purpose())||!sha(output.content()).equals(output.sha256())||output.sizeBytes()!=output.content().length||output.sizeBytes()!=expected.sizeBytes())throw new IllegalStateException("FILE_OUTPUT_MISMATCH");
  String original=input.document();int count=original.codePointCount(0,original.length());String prefix=original.substring(0,original.offsetByCodePoints(0,Math.min(240,count)));byte[] bytes=prefix.getBytes(StandardCharsets.UTF_8);if(!Arrays.equals(bytes,output.content()))throw new IllegalStateException("FILE_OUTPUT_MISMATCH");
  return new FileArtifactEvidence("FILE_ARTIFACT","F1",output.sha256(),count>240,prefix);
 }
 static String sha(byte[] input){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(input));}catch(Exception impossible){throw new IllegalStateException(impossible);}}
 @Override public String toString(){return "FileArtifactEvidence[FILE_ARTIFACT,F1,body=REDACTED]";}
}
