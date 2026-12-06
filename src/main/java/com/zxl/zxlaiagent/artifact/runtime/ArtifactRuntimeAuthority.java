package com.zxl.zxlaiagent.artifact.runtime;

import com.zxl.zxlaiagent.artifact.*;
import com.zxl.zxlaiagent.security.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static com.zxl.zxlaiagent.artifact.runtime.ArtifactRuntimeProtocol.*;

/** Short PG authority/ownership transactions; no process, queue wait or remote call under an authority lock. */
public final class ArtifactRuntimeAuthority {
 private final SecurityDatabase db;private final AuthorizationService auth;private final ServiceCallAuthorizer tickets;private final ControlledArtifactService artifacts;
 public ArtifactRuntimeAuthority(SecurityDatabase db,AuthorizationService auth,ServiceCallAuthorizer tickets,ControlledArtifactService artifacts){this.db=db;this.auth=auth;this.tickets=tickets;this.artifacts=artifacts;}
 public record Admission(ActorRef actor,byte[] input){public Admission{input=input.clone();}@Override public byte[] input(){return input.clone();}}
 public Admission admit(String ticket,byte[] body,Request request){
  // consume authorizes the ticket's original resource. Explicitly bind that resource to this input too.
  if(ticket==null||ticket.length()>256)throw new SecurityFailure("INVALID_SERVICE_TICKET",401);
  db.tx(c->{try(var s=SecurityDatabase.statement(c,"SELECT resource_type,resource_id FROM service_call_ticket WHERE ticket_hash=?",sha(ticket.getBytes(StandardCharsets.UTF_8)));var r=s.executeQuery()){if(!r.next()||!"artifact".equals(r.getString(1))||!request.inputId().toString().equals(r.getString(2)))throw new SecurityFailure("INVALID_SERVICE_TICKET",401);}return null;});
  var actor=tickets.consume(ticket,"artifact-runtime","artifact.executeOwn",ServiceCallAuthorizer.requestHash("POST",PATH,body));
  var input=artifacts.read(actor,request.runId(),request.inputId());var execution=artifacts.execution(actor,request.runId(),request.executionId());
  if(input.purpose()!=ControlledArtifact.Purpose.INPUT||!input.sha256().equals(request.inputSha256())||!execution.inputId().equals(input.id())||!execution.inputSha256().equals(request.inputSha256())||!"RUNNING".equals(execution.status())||execution.resultId()!=null)throw new SecurityFailure("RESOURCE_UNAVAILABLE",404);
  db.tx(c->{
   // Tiny bounded control ledger. Never delete UNKNOWN records or make a second attempt.
   try(var s=c.createStatement()){s.execute("LOCK TABLE artifact_runtime_dispatch IN SHARE ROW EXCLUSIVE MODE");s.executeUpdate("DELETE FROM artifact_runtime_dispatch WHERE cleanup_status='CONFIRMED' AND claimed_at<clock_timestamp()-interval '1 day'");}
   try(var s=c.createStatement();var r=s.executeQuery("SELECT count(*) FROM artifact_runtime_dispatch")){r.next();if(r.getInt(1)>=8192)throw new SecurityFailure("ARTIFACT_RUNTIME_CAPACITY",429);}
   try(var s=SecurityDatabase.statement(c,"INSERT INTO artifact_runtime_dispatch(execution_id,tenant_id,subject_id,run_id,input_id,input_sha256) SELECT execution_id,tenant_id,subject_id,run_id,input_id,input_sha256 FROM controlled_artifact_execution WHERE execution_id=? AND tenant_id=? AND subject_id=? AND run_id=? AND input_id=? AND input_sha256=? AND status='RUNNING' AND result_id IS NULL ON CONFLICT DO NOTHING",request.executionId(),actor.tenantId(),actor.subjectId(),request.runId(),request.inputId(),request.inputSha256())){if(s.executeUpdate()!=1)throw new SecurityFailure("ARTIFACT_ALREADY_DISPATCHED",409);}return null;
  });
  return new Admission(actor,input.content());
 }
 private List<AuthorizationService.Permission> permissions(Request r){return List.of(new AuthorizationService.Permission("artifact.executeOwn",new ResourceRef("artifact",r.inputId().toString())),new AuthorizationService.Permission("run.readOwn",new ResourceRef("run",r.runId().toString())));}
 private void currentInput(ActorRef actor,Request request){var source=artifacts.read(actor,request.runId(),request.inputId());var execution=artifacts.execution(actor,request.runId(),request.executionId());if(source.purpose()!=ControlledArtifact.Purpose.INPUT||!source.sha256().equals(request.inputSha256())||!execution.inputId().equals(request.inputId())||!execution.inputSha256().equals(request.inputSha256())||!"RUNNING".equals(execution.status())||execution.resultId()!=null)throw new SecurityFailure("RESOURCE_UNAVAILABLE",404);}
 public void dispatch(ActorRef actor,Request request,Runnable go){currentInput(actor,request);auth.gateAll(actor,permissions(request),Phase.TOOL_DISPATCH,request.runId().toString(),()->{go.run();return null;});}
 public void checkPublish(ActorRef actor,Request request){currentInput(actor,request);auth.gateAll(actor,permissions(request),Phase.RESULT_PUBLISH,request.runId().toString(),()->null);}
 /** Trusted worker removal fact only, not business authority or permission to publish content. */
 public void confirmCleanup(Request request){
  Objects.requireNonNull(request);
  db.tx(c->{
   // Match purge's execution -> dispatch order; never lock dispatch before its parent.
   String tenant,subject;
   try(var s=SecurityDatabase.statement(c,"SELECT tenant_id,subject_id FROM controlled_artifact_execution WHERE execution_id=? AND run_id=? AND input_id=? AND input_sha256=? FOR UPDATE",request.executionId(),request.runId(),request.inputId(),request.inputSha256());var r=s.executeQuery()){
    if(!r.next())return null;tenant=r.getString(1);subject=r.getString(2);
   }
   try(var s=SecurityDatabase.statement(c,"SELECT cleanup_status FROM artifact_runtime_dispatch WHERE execution_id=? AND tenant_id=? AND subject_id=? AND run_id=? AND input_id=? AND input_sha256=? FOR UPDATE",request.executionId(),tenant,subject,request.runId(),request.inputId(),request.inputSha256());var r=s.executeQuery()){if(!r.next())return null;}
   try(var s=SecurityDatabase.statement(c,"UPDATE artifact_runtime_dispatch SET cleanup_status='CONFIRMED',cleanup_confirmed_at=clock_timestamp() WHERE execution_id=? AND cleanup_status='UNKNOWN'",request.executionId())){s.executeUpdate();}
   try(var s=SecurityDatabase.statement(c,"UPDATE controlled_artifact_execution SET cleanup_status='CONFIRMED' WHERE execution_id=? AND cleanup_status='UNCONFIRMED'",request.executionId())){s.executeUpdate();}
   return null;
  });
 }
}
