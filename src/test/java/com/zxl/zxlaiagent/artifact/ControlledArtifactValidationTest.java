package com.zxl.zxlaiagent.artifact;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import static org.junit.jupiter.api.Assertions.*;
class ControlledArtifactValidationTest {
 @Test void rejectsBlankMalformedAndOversizedUtf8(){for(byte[] bytes:new byte[][]{new byte[0],new byte[]{(byte)255},new byte[8193]," \n".getBytes(StandardCharsets.UTF_8)})assertThrows(IllegalArgumentException.class,()->ControlledArtifactService.validatedText(bytes));}
 @Test void acceptsFull8192ByteBoundaryWithoutTruncation(){byte[] data="x".repeat(8192).getBytes(StandardCharsets.UTF_8);byte[] copy=ControlledArtifactService.validatedText(data);assertArrayEquals(data,copy);data[0]='y';assertEquals('x',copy[0]);}
 @Test void requiresBoundedDeploymentPolicy(){assertThrows(IllegalArgumentException.class,()->new ControlledArtifactService.Policy(1,8192,2,4,Duration.ofMinutes(15)));assertThrows(IllegalArgumentException.class,()->new ControlledArtifactService.Policy(8192,16384,2,4,Duration.ofDays(2)));}
 @Test void pgFixtureGuardAllowsOnlyDedicatedLocalOrExplicitGithubCiDatabase(){
  assertTrue(ControlledArtifactPgTest.allowedTestDatabase("jdbc:postgresql://127.0.0.1:15497/lesson18_artifacts",false));
  assertTrue(ControlledArtifactPgTest.allowedTestDatabase("jdbc:postgresql://127.0.0.1:5432/enterprise_ci",true));
  assertFalse(ControlledArtifactPgTest.allowedTestDatabase("jdbc:postgresql://127.0.0.1:5432/enterprise_ci",false));
  assertFalse(ControlledArtifactPgTest.allowedTestDatabase("jdbc:postgresql://remote:5432/enterprise_ci",true));
  assertFalse(ControlledArtifactPgTest.allowedTestDatabase("jdbc:postgresql://127.0.0.1:5432/production",true));
 }
}
