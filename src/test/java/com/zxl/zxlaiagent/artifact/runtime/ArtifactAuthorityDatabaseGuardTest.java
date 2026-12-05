package com.zxl.zxlaiagent.artifact.runtime;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class ArtifactAuthorityDatabaseGuardTest {
 @Test void onlyDedicatedLocalOrExplicitLoopbackGithubDatabaseIsAllowed(){
  assertTrue(ArtifactRuntimeAuthorityPgTest.allowedTestDatabase("jdbc:postgresql://127.0.0.1:15497/lesson18_artifacts",false));
  assertTrue(ArtifactRuntimeAuthorityPgTest.allowedTestDatabase("jdbc:postgresql://127.0.0.1:5432/enterprise_ci",true));
  assertFalse(ArtifactRuntimeAuthorityPgTest.allowedTestDatabase("jdbc:postgresql://127.0.0.1:5432/enterprise_ci",false));
  assertFalse(ArtifactRuntimeAuthorityPgTest.allowedTestDatabase("jdbc:postgresql://remote:5432/enterprise_ci",true));
  assertFalse(ArtifactRuntimeAuthorityPgTest.allowedTestDatabase("jdbc:postgresql://127.0.0.1:5432/demo",true));
 }
}
