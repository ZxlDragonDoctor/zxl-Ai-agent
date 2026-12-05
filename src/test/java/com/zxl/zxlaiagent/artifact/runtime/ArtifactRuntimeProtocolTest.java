package com.zxl.zxlaiagent.artifact.runtime;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ArtifactRuntimeProtocolTest {
 String json(String extra){return "{\"executionId\":\""+UUID.randomUUID()+"\",\"runId\":\""+UUID.randomUUID()+"\",\"inputId\":\""+UUID.randomUUID()+"\",\"inputSha256\":\""+"a".repeat(64)+"\",\"cancelSecret\":\""+"s".repeat(43)+"\",\"budgetMs\":10000"+extra+"}";}
 @Test void acceptsOnlyBoundedIdentifiersAndNeverCallerInputCommandsOrIdentity(){
  assertEquals(10000,ArtifactRuntimeProtocol.parse(json("").getBytes(StandardCharsets.UTF_8)).budgetMs());
  for(String field:List.of("rawinput","tenant","image","path","command"))assertThrows(IllegalArgumentException.class,()->ArtifactRuntimeProtocol.parse(json(",\""+field+"\":\"evil\"").getBytes(StandardCharsets.UTF_8)));
  assertThrows(IllegalArgumentException.class,()->ArtifactRuntimeProtocol.parse(json("").replace("10000","10001").getBytes(StandardCharsets.UTF_8)));
  assertThrows(IllegalArgumentException.class,()->ArtifactRuntimeProtocol.parse(json(",\"budgetMs\":10000").getBytes(StandardCharsets.UTF_8)));
 }
 @Test void excerptUsesUnicodeCodepointsAndMatchesInputExactly(){
  String value="😀".repeat(241);assertTrue(ArtifactRuntimeProtocol.matchesExcerpt(value.getBytes(StandardCharsets.UTF_8),"😀".repeat(240),true));
  assertFalse(ArtifactRuntimeProtocol.matchesExcerpt(value.getBytes(StandardCharsets.UTF_8),"made up",true));
 }
}
