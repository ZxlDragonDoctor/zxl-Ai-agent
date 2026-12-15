package com.zxl.zxlaiagent.knowledge.mcp;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Pure startup-policy tests: no database, environment credentials, HTTP server or model. */
class Lesson18McpEvaluationMainGuardTest {
 private static final String PREFIX="jdbc:postgresql://127.0.0.1:15497/lesson18_mcp_eval_";
 @Test void requiresExactExplicitOptIn(){
  for(String flag:new String[]{null,"","false","TRUE","True"," true","true ","1"})
   assertFalse(Lesson18McpEvaluationServer.allowedMainDatabase(PREFIX+"20261215",flag),"Unexpected opt-in: "+flag);
 }
 @Test void acceptsOnlyValidDatedDedicatedDatabase(){
  for(String date:new String[]{"20261215","20240229","20000229"})
   assertTrue(Lesson18McpEvaluationServer.allowedMainDatabase(PREFIX+date,"true"),date);
 }
 @Test void rejectsInvalidDatesAndSimilarDatabaseNames(){
  for(String suffix:new String[]{"20260229","19000229","20261301","20260001","20261200","20260431","00000101","2026121","202612150","2026-12-15","20261215_extra","20261215\n","２０２６１２１５"})
   assertFalse(Lesson18McpEvaluationServer.allowedMainDatabase(PREFIX+suffix,"true"),suffix);
 }
 @Test void refusesOldDatabasesAndAllAlternateConnectionForms(){
  for(String url:new String[]{null,"", "jdbc:postgresql://127.0.0.1:15497/lesson18_artifacts",
    "jdbc:postgresql://127.0.0.1:5432/enterprise_ci",PREFIX+"20261215?ssl=false",PREFIX+"20261215#fragment",
    PREFIX+"20261215/",PREFIX.replace("lesson18_mcp_eval_","lesson18_mcp_evaluation_")+"20261215",
    PREFIX.replace("127.0.0.1","localhost")+"20261215",PREFIX.replace("127.0.0.1","192.0.2.1")+"20261215",
    PREFIX.replace("15497","5432")+"20261215",PREFIX.replace("127.0.0.1","user@127.0.0.1")+"20261215",
    PREFIX.replace("127.0.0.1","127.0.0.1.evil.example")+"20261215"," "+PREFIX+"20261215"})
   assertFalse(Lesson18McpEvaluationServer.allowedMainDatabase(url,"true"),url);
 }
}
