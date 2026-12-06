package com.zxl.zxlaiagent.artifact;

import com.zxl.zxlaiagent.security.*;
import java.sql.*;
import java.util.*;

/** Caller-owned short transactions only; never opens another connection or authorizes implicitly. */
final class ControlledArtifactRepository {
 void quota(Connection c,ActorRef actor,int bytes,ControlledArtifactService.Policy policy)throws SQLException{
  try(var s=SecurityDatabase.statement(c,"SELECT 1 FROM tenant WHERE tenant_id=? FOR UPDATE",actor.tenantId());var r=s.executeQuery()){if(!r.next())throw unavailable();}
  try(var s=SecurityDatabase.statement(c,"SELECT 1 FROM subject WHERE subject_id=? FOR UPDATE",actor.subjectId());var r=s.executeQuery()){if(!r.next())throw unavailable();}
  try(var s=SecurityDatabase.statement(c,"SELECT count(*),coalesce(sum(octet_length(content)),0) FROM controlled_artifact WHERE tenant_id=?",actor.tenantId());var r=s.executeQuery()){r.next();if(r.getLong(1)>=policy.tenantArtifacts()||r.getLong(2)+bytes>policy.tenantBytes())throw new IllegalStateException("ARTIFACT_QUOTA");}
  try(var s=SecurityDatabase.statement(c,"SELECT count(*),coalesce(sum(octet_length(content)),0) FROM controlled_artifact WHERE subject_id=?",actor.subjectId());var r=s.executeQuery()){r.next();if(r.getLong(1)>=policy.subjectArtifacts()||r.getLong(2)+bytes>policy.subjectBytes())throw new IllegalStateException("ARTIFACT_QUOTA");}
 }
 ControlledArtifact insert(Connection c,ActorRef actor,UUID run,ControlledArtifact.Purpose purpose,byte[] bytes,String sha,ControlledArtifactService.Policy policy)throws SQLException{
  quota(c,actor,bytes.length,policy);UUID id=UUID.randomUUID();
  try(var s=SecurityDatabase.statement(c,"INSERT INTO resource_owner(resource_type,resource_id,tenant_id,subject_id) VALUES ('artifact',?,?,?)",id.toString(),actor.tenantId(),actor.subjectId())){s.executeUpdate();}
  try(var s=SecurityDatabase.statement(c,"INSERT INTO controlled_artifact(artifact_id,tenant_id,subject_id,run_id,purpose,sha256,size_bytes,content,expires_at) VALUES (?,?,?,?,?,?,?,?,clock_timestamp()+(? * interval '1 second'))",id,actor.tenantId(),actor.subjectId(),run,purpose.name(),sha,bytes.length,bytes,policy.ttl().toSeconds())){s.executeUpdate();}
  return artifact(c,actor,run,id,null);
 }
 ControlledArtifact artifact(Connection c,ActorRef actor,UUID run,UUID id,ControlledArtifact.Purpose purpose)throws SQLException{
  try(var s=SecurityDatabase.statement(c,"SELECT run_id,purpose,state,sha256,size_bytes,expires_at,content,expires_at>clock_timestamp() FROM controlled_artifact WHERE artifact_id=? AND tenant_id=? AND subject_id=? AND run_id=? FOR UPDATE",id,actor.tenantId(),actor.subjectId(),run);var r=s.executeQuery()){
   if(!r.next()||!r.getBoolean(8)||!"ACTIVE".equals(r.getString(3)))throw unavailable();
   var kind=ControlledArtifact.Purpose.valueOf(r.getString(2));if(purpose!=null&&kind!=purpose)throw unavailable();
   byte[] bytes=r.getBytes(7);String sha=r.getString(4);if(bytes==null||!ControlledArtifactService.sha256(bytes).equals(sha)||bytes.length!=r.getInt(5))throw unavailable();
   return new ControlledArtifact(id,r.getObject(1,UUID.class),kind,r.getString(3),sha,r.getInt(5),r.getTimestamp(6).toInstant(),bytes);
  }
 }
 UUID executionInput(Connection c,UUID execution)throws SQLException{
  try(var s=SecurityDatabase.statement(c,"SELECT input_id FROM controlled_artifact_execution WHERE execution_id=?",execution);var r=s.executeQuery()){return r.next()?r.getObject(1,UUID.class):execution;}
 }
 ControlledArtifactService.Execution execution(Connection c,ActorRef actor,UUID run,UUID id)throws SQLException{
  try(var s=SecurityDatabase.statement(c,"SELECT execution_id,input_id,input_sha256,status,result_id,cleanup_status,failure_code FROM controlled_artifact_execution WHERE execution_id=? AND tenant_id=? AND subject_id=? AND run_id=? FOR UPDATE",id,actor.tenantId(),actor.subjectId(),run);var r=s.executeQuery()){
   if(!r.next())throw unavailable();return new ControlledArtifactService.Execution(r.getObject(1,UUID.class),r.getObject(2,UUID.class),run,r.getString(3),r.getString(4),r.getObject(5,UUID.class),ControlledArtifactService.CleanupStatus.valueOf(r.getString(6)),r.getString(7));
  }
 }
 ControlledArtifactService.ExecutionAdmission begin(Connection c,ActorRef actor,UUID run,ControlledArtifact input)throws SQLException{
  try(var s=SecurityDatabase.statement(c,"SELECT execution_id FROM controlled_artifact_execution WHERE input_id=?",input.id());var r=s.executeQuery()){if(r.next())return new ControlledArtifactService.ExecutionAdmission(execution(c,actor,run,r.getObject(1,UUID.class)),false);}
  UUID id=UUID.randomUUID();try(var s=SecurityDatabase.statement(c,"INSERT INTO controlled_artifact_execution(execution_id,tenant_id,subject_id,run_id,input_id,input_sha256) VALUES (?,?,?,?,?,?)",id,actor.tenantId(),actor.subjectId(),run,input.id(),input.sha256())){s.executeUpdate();}
  return new ControlledArtifactService.ExecutionAdmission(execution(c,actor,run,id),true);
 }
 void finish(Connection c,UUID id,UUID output)throws SQLException{try(var s=SecurityDatabase.statement(c,"UPDATE controlled_artifact_execution SET status='SUCCEEDED',result_id=?,cleanup_status='CONFIRMED' WHERE execution_id=? AND status='RUNNING'",output,id)){if(s.executeUpdate()!=1)throw unavailable();}}
 void fail(Connection c,UUID id,ControlledArtifactService.Failure failure,ControlledArtifactService.CleanupStatus cleanup)throws SQLException{
  try(var s=SecurityDatabase.statement(c,"UPDATE controlled_artifact_execution SET status=?,failure_code=?,cleanup_status=CASE WHEN cleanup_status='CONFIRMED' THEN 'CONFIRMED' ELSE ? END WHERE execution_id=? AND status='RUNNING'",failure==ControlledArtifactService.Failure.CANCELLED?"CANCELLED":"FAILED",failure.name(),cleanup.name(),id)){s.executeUpdate();}
  // Explicit verified removal may clear maintenance debt, never rewrite the original outcome.
  if(cleanup==ControlledArtifactService.CleanupStatus.CONFIRMED)try(var s=SecurityDatabase.statement(c,"UPDATE controlled_artifact_execution SET cleanup_status='CONFIRMED' WHERE execution_id=? AND status IN ('FAILED','CANCELLED') AND cleanup_status='UNCONFIRMED'",id)){s.executeUpdate();}
 }
 void requireCapturedOwner(Connection c,ActorRef actor,UUID run,ControlledArtifactService.Execution captured)throws SQLException{
  try(var s=SecurityDatabase.statement(c,"SELECT e.execution_id FROM controlled_artifact_execution e JOIN controlled_artifact a ON a.artifact_id=e.input_id JOIN resource_owner o ON o.resource_type='artifact' AND o.resource_id=a.artifact_id::text WHERE e.execution_id=? AND e.tenant_id=? AND e.subject_id=? AND e.run_id=? AND e.input_id=? AND e.input_sha256=? AND a.tenant_id=e.tenant_id AND a.subject_id=e.subject_id AND a.run_id=e.run_id AND a.sha256=e.input_sha256 AND o.tenant_id=e.tenant_id AND o.subject_id=e.subject_id FOR UPDATE OF e",captured.id(),actor.tenantId(),actor.subjectId(),run,captured.inputId(),captured.inputSha256());var r=s.executeQuery()){if(!r.next())throw unavailable();}
 }
 void delete(Connection c,UUID id)throws SQLException{
  try(var s=SecurityDatabase.statement(c,"UPDATE controlled_artifact SET state='DELETED',content=NULL WHERE artifact_id=?",id)){s.executeUpdate();}
  try(var s=SecurityDatabase.statement(c,"UPDATE resource_owner SET state='DELETED',version=version+1 WHERE resource_type='artifact' AND resource_id=?",id.toString())){s.executeUpdate();}
 }
 int purgeExpired(Connection c,ActorRef actor,UUID run)throws SQLException{
  var ids=new ArrayList<UUID>();
  boolean dispatchInstalled;
  try(var s=c.createStatement();var r=s.executeQuery("SELECT to_regclass('lesson17.artifact_runtime_dispatch') IS NOT NULL")){r.next();dispatchInstalled=r.getBoolean(1);}
  // Fixed optional V11 dependency: never create a worker table during a request.
  String unknownDispatch=dispatchInstalled?" OR EXISTS(SELECT 1 FROM artifact_runtime_dispatch d WHERE d.execution_id=e.execution_id AND d.cleanup_status<>'CONFIRMED')":"";
  String eligible="SELECT a.artifact_id FROM controlled_artifact a WHERE a.tenant_id=? AND a.subject_id=? AND a.run_id=? AND a.expires_at<=clock_timestamp() AND NOT EXISTS (SELECT 1 FROM controlled_artifact_execution e WHERE (e.input_id=a.artifact_id OR e.result_id=a.artifact_id) AND (e.status='RUNNING' OR e.cleanup_status<>'CONFIRMED' OR EXISTS(SELECT 1 FROM controlled_artifact i WHERE i.artifact_id=e.input_id AND i.expires_at>clock_timestamp()) OR EXISTS(SELECT 1 FROM controlled_artifact o WHERE o.artifact_id=e.result_id AND o.expires_at>clock_timestamp())"+unknownDispatch+")) ORDER BY a.created_at,a.artifact_id LIMIT 100 FOR UPDATE OF a";
  try(var s=SecurityDatabase.statement(c,eligible,actor.tenantId(),actor.subjectId(),run);var r=s.executeQuery()){while(r.next())ids.add(r.getObject(1,UUID.class));}
  if(ids.isEmpty())return 0;
  var uuids=c.createArrayOf("uuid",ids.toArray());var owners=c.createArrayOf("varchar",ids.stream().map(UUID::toString).toArray());
  try{
   try(var s=SecurityDatabase.statement(c,"DELETE FROM controlled_artifact_execution WHERE tenant_id=? AND subject_id=? AND run_id=? AND status<>'RUNNING' AND cleanup_status='CONFIRMED' AND (input_id=ANY(?) OR result_id=ANY(?))",actor.tenantId(),actor.subjectId(),run,uuids,uuids)){s.executeUpdate();}
   try(var s=SecurityDatabase.statement(c,"DELETE FROM resource_owner WHERE resource_type='artifact' AND tenant_id=? AND subject_id=? AND resource_id=ANY(?)",actor.tenantId(),actor.subjectId(),owners)){return s.executeUpdate();}
  }finally{uuids.free();owners.free();}
 }
 static SecurityFailure unavailable(){return new SecurityFailure("RESOURCE_UNAVAILABLE",404);}
}
