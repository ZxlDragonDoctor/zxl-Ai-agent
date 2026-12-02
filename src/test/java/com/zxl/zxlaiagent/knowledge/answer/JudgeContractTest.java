package com.zxl.zxlaiagent.knowledge.answer;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class JudgeContractTest {
 @Test void strictVerdictRejectsAmbiguousOrUnknownData(){
  assertEquals("SUPPORTED",JudgeContract.parse("{\"support\":\"SUPPORTED\",\"reason\":\"ok\"}").support());
  for(String input:new String[]{"{\"support\":\"SUPPORTED\",\"support\":\"INSUFFICIENT\",\"reason\":\"x\"}","{\"support\":\"YES\",\"reason\":\"x\"}","{\"support\":\"SUPPORTED\",\"reason\":\"x\"} {}","{\"support\":\"SUPPORTED\",\"reason\":\"x\",\"extra\":true}"})assertThrows(IllegalStateException.class,()->JudgeContract.parse(input));
 }
}
