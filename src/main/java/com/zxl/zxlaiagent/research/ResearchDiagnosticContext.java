package com.zxl.zxlaiagent.research;

import org.slf4j.MDC;
import java.util.*;
import java.util.function.Supplier;

/** Diagnostic IDs only: never authority, credentials or a general tracing context carrier. */
final class ResearchDiagnosticContext {
 private ResearchDiagnosticContext() {}
 static String id(String value){
  if(value==null)return null;
  try{return UUID.fromString(value).toString();}
  catch(IllegalArgumentException ignored){return "non-uuid";}
 }
 static String runId(){return id(MDC.get("agentRunId"));}
 static String taskId(){return id(MDC.get("agentTaskId"));}
 static Map<String,String> capture(String boundRunId){
  var result=new HashMap<String,String>();
  String run=boundRunId==null?runId():id(boundRunId),task=taskId();
  if(run!=null)result.put("agentRunId",run);
  if(task!=null)result.put("agentTaskId",task);
  return Map.copyOf(result);
 }
 static <T>T call(Map<String,String> context,Supplier<T> action){
  var previous=MDC.getCopyOfContextMap();
  try{
   MDC.clear();if(!context.isEmpty())MDC.setContextMap(context);
   return action.get();
  }finally{if(previous==null)MDC.clear();else MDC.setContextMap(previous);}
 }
}
