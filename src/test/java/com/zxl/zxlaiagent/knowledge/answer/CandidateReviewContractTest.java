package com.zxl.zxlaiagent.knowledge.answer;

import org.junit.jupiter.api.Test;
import java.util.*;
import java.util.stream.Collectors;
import static org.junit.jupiter.api.Assertions.*;

class CandidateReviewContractTest {
 private CandidateReviewContract.Request request(String text) { return CandidateReviewContract.input("当前是否完成？",text,List.of(new JudgeContract.Source("E1","历史案例；仅在核验后执行",false))); }
 private String item(String id,String support,String reason) { return "{\"id\":\""+id+"\",\"support\":\""+support+"\",\"reason\":\""+reason+"\"}"; }
 @Test void preservesCompleteOrderedUtf16Context() {
  for(String text:List.of("  条件：核验后才执行。\r\n\r\n历史：去年完成。\r\n当前😀尚未完成。  ","\nHeader\n\nIf verified, proceed.\nHistorical example only.\n", "很长。".repeat(300),"x".repeat(6000)," ".repeat(1000)+"😀当前")) {
   var r=request(text); int offset=0;
   assertEquals(text,r.segments().stream().map(CandidateReviewContract.Segment::text).collect(Collectors.joining()));
   for(int i=0;i<r.segments().size();i++) { var s=r.segments().get(i); assertEquals("S"+(i+1),s.id()); assertEquals(offset,s.start()); assertEquals(text.substring(s.start(),s.end()),s.text()); assertFalse(s.text().isBlank()); offset=s.end(); if(offset<text.length()) assertFalse(Character.isHighSurrogate(text.charAt(offset-1))&&Character.isLowSurrogate(text.charAt(offset))); }
   assertEquals(text.length(),offset); assertEquals(1,r.evidence().size());
  }
  assertEquals(3,request("条件\r\n\r\n历史\r\n当前").segments().size());
 }
 @Test void rejectsLimitsWithoutTruncation() {
  for(String text:List.of("", "  \r\n", "x".repeat(6001),"段\n".repeat(49))) assertEquals("RESEARCH_INVALID_ANSWER",assertThrows(IllegalStateException.class,()->request(text)).getMessage());
 }
 @Test void requiresEverySegmentButAllowsReordering() {
  var segments=request("条件\n历史\n当前").segments();
  assertDoesNotThrow(()->CandidateReviewContract.verify("{\"assessments\":["+item("S3","SUPPORTED","当前")+","+item("S1","SUPPORTED","条件")+","+item("S2","SUPPORTED","历史")+"]}",segments));
  for(String support:List.of("INSUFFICIENT","CONTRADICTED")) {
   var ex=assertThrows(IllegalStateException.class,()->CandidateReviewContract.verify("{\"assessments\":["+item("S1","SUPPORTED","条件")+","+item("S2","SUPPORTED","历史")+","+item("S3",support,"秘密候选理由")+"]}",segments)); assertEquals("RESEARCH_UNSUPPORTED_ANSWER",ex.getMessage());
  }
 }
 @Test void rejectsMalformedAndIncompleteResponsesWithoutLeaking() {
  var s=request("段落").segments(); String ok=item("S1","SUPPORTED","ok");
  for(String body:List.of("{}","[]","{\"assessments\":[]}","{\"assessments\":["+ok+","+ok+"]}","{\"assessments\":["+item("S2","SUPPORTED","ok")+"]}","{\"assessments\":["+item("S1","YES","ok")+"]}","{\"assessments\":["+item("S1","SUPPORTED","")+"]}","{\"assessments\":["+item("S1","SUPPORTED","x".repeat(101))+"]}","{\"assessments\":["+ok+"]} {}","{\"assessments\":["+ok,
   "{\"assessments\":["+ok+"],\"assessments\":["+ok+"]}","{\"assessments\":[{\"id\":\"S1\",\"id\":\"S1\",\"support\":\"SUPPORTED\",\"reason\":\"secret\"}]}","{\"assessments\":[{\"id\":1,\"support\":true,\"reason\":null}]}","{\"assessments\":["+ok.substring(0,ok.length()-1)+",\"extra\":1}]}"," ".repeat(20001))) {
   assertEquals("RESEARCH_INVALID_JUDGE",assertThrows(IllegalStateException.class,()->CandidateReviewContract.verify(body,s)).getMessage());
  }
 }
 @Test void rejectsForgedSegmentRanges() {
  String response="{\"assessments\":["+item("S1","SUPPORTED","ok")+"]}";
  for(var segment:List.of(new CandidateReviewContract.Segment("S1",1,2,"x"),new CandidateReviewContract.Segment("S1",0,2,"x"),new CandidateReviewContract.Segment("S2",0,1,"x"),new CandidateReviewContract.Segment("S1",0,1," "))) {
   assertEquals("RESEARCH_INVALID_JUDGE",assertThrows(IllegalStateException.class,()->CandidateReviewContract.verify(response,List.of(segment))).getMessage());
  }
  String two="{\"assessments\":["+item("S1","SUPPORTED","ok")+","+item("S2","SUPPORTED","ok")+"]}";
  for(int start:List.of(0,2)) assertThrows(IllegalStateException.class,()->CandidateReviewContract.verify(two,List.of(new CandidateReviewContract.Segment("S1",0,1,"x"),new CandidateReviewContract.Segment("S2",start,start+1,"y"))));
 }
}
