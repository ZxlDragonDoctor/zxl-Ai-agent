package com.zxl.zxlaiagent.artifact;
import java.time.Instant;
import java.util.UUID;
/** Small UTF-8 content with no host path or credentials. Copies prevent post-validation mutation. */
public record ControlledArtifact(UUID id,UUID runId,Purpose purpose,String state,String sha256,int sizeBytes,Instant expiresAt,byte[] content) {
 public enum Purpose { INPUT, OUTPUT }
 public ControlledArtifact {content=content==null?null:content.clone();}
 @Override public byte[] content(){return content==null?null:content.clone();}
}
