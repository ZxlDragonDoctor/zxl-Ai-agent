package com.zxl.zxlaiagent.security;
import java.sql.*;
import java.time.*;
import java.util.UUID;
/** Infrastructure-only opaque delegation; never expose tickets to model tool schemas or public events. */
public final class ServiceCallAuthorizer {
 private final SecurityDatabase db;private final AuthorizationService authorization;
 public ServiceCallAuthorizer(SecurityDatabase db,AuthorizationService authorization){this.db=db;this.authorization=authorization;}
 public static String requestHash(String method,String path,byte[] body){return CredentialDigests.hash(method+"\n"+path+"\n"+java.util.Base64.getEncoder().encodeToString(body));}
 public String issue(ActorRef ref,String audience,String action,ResourceRef resource,String requestHash){return issue(ref,audience,action,resource,requestHash,Duration.ofSeconds(30));}
 public ServiceExecutionContext.Context bindOwnedExecution(ActorRef ref,UUID run,Instant deadline){
  if(run==null)throw new SecurityFailure("INVALID_SERVICE_EXECUTION",401);Instant fixed=ServiceExecutionContext.canonicalDeadline(deadline);
  record Binding(AuthorizationDecision decision,ServiceExecutionContext.Context context,boolean invalid){}
  var binding=db.tx(c->{var decision=authorization.decide(c,ref,"run.readOwn",new ResourceRef("run",run.toString()),Phase.ENTRY,null);
   if(!decision.allowed())return new Binding(decision,null,false);
   try(var q=SecurityDatabase.statement(c,"SELECT ?::timestamptz>clock_timestamp() AND ?::timestamptz<=clock_timestamp()+interval '60 seconds'",Timestamp.from(fixed),Timestamp.from(fixed));var r=q.executeQuery()){r.next();if(!r.getBoolean(1))return new Binding(decision,null,true);}
   try(var q=SecurityDatabase.statement(c,"INSERT INTO service_execution_context(run_id,actor_session_id,authentication_version,tenant_id,subject_id,deadline) VALUES (?,?,?,?,?,?) ON CONFLICT DO NOTHING",run,ref.sessionId(),ref.authenticationVersion(),ref.tenantId(),ref.subjectId(),Timestamp.from(fixed))){q.executeUpdate();}
   var validation=ServiceExecutionContext.validate(c,authorization,ref,run);var context=validation.context();
   return new Binding(validation.decision(),context,!validation.valid()||!fixed.equals(context.deadline()));
  });
  binding.decision().requireAllowed();if(binding.invalid())throw new SecurityFailure("INVALID_SERVICE_EXECUTION",401);return binding.context();
 }
 public ServiceExecutionContext.Context createIndependentExecution(ActorRef ref,Instant deadline){
  UUID run=UUID.randomUUID();authorization.registerResourceAuthorized(ref,new ResourceRef("run",run.toString()),java.util.List.of(new AuthorizationService.Permission("knowledge.read",null)),run.toString());
  try{return bindOwnedExecution(ref,run,deadline);}catch(RuntimeException failure){authorization.discardUnstartedRun(ref,run.toString());throw failure;}
 }
 public String issueForExecution(ActorRef ref,String audience,String action,ResourceRef resource,String requestHash,UUID run){if(run==null)throw new SecurityFailure("INVALID_SERVICE_EXECUTION",401);return issueInternal(ref,audience,action,resource,requestHash,Duration.ofSeconds(30),run);}
 public String issue(ActorRef ref,String audience,String action,ResourceRef resource,String requestHash,Duration lifetime){return issueInternal(ref,audience,action,resource,requestHash,lifetime,null);}
 private String issueInternal(ActorRef ref,String audience,String action,ResourceRef resource,String requestHash,Duration lifetime,UUID run){if(lifetime==null||lifetime.isNegative()||lifetime.isZero()||lifetime.compareTo(Duration.ofSeconds(60))>0||audience==null||audience.isBlank()||audience.length()>80||requestHash==null||!requestHash.matches("[0-9a-f]{64}"))throw new SecurityFailure("INVALID_SERVICE_TICKET",401);
  record Issued(AuthorizationDecision decision,String token,ServiceExecutionContext.Validation validation){}var issued=db.tx(c->{var d=authorization.decide(c,ref,action,resource,Phase.TOOL_DISPATCH,null);if(!d.allowed())return new Issued(d,null,null);var validation=run==null?null:ServiceExecutionContext.validate(c,authorization,ref,run);if(validation!=null&&!validation.valid())return new Issued(d,null,validation);String token=CredentialDigests.random();try(var s=SecurityDatabase.statement(c,"DELETE FROM service_call_ticket WHERE ticket_hash IN (SELECT ticket_hash FROM service_call_ticket WHERE expires_at<now() ORDER BY expires_at LIMIT 100)")){s.executeUpdate();}try(var s=SecurityDatabase.statement(c,"INSERT INTO service_call_ticket(ticket_hash,audience,action,actor_session_id,authentication_version,resource_type,resource_id,request_sha256,expires_at,execution_run_id) VALUES (?,?,?,?,?,?,?,?,?,?)",CredentialDigests.hash(token),audience,action,ref.sessionId(),ref.authenticationVersion(),resource==null?null:resource.type(),resource==null?null:resource.id(),requestHash,Timestamp.from(Instant.now().plus(lifetime)),run)){s.executeUpdate();}return new Issued(d,token,validation);});issued.decision().requireAllowed();if(issued.validation()!=null)issued.validation().require();return issued.token();}
 public record Delegation(ActorRef actor,ServiceExecutionContext.Context execution){@Override public String toString(){return "ServiceDelegation[redacted]";}}
 public ActorRef consume(String ticket,String audience,String action,String requestHash){return consumeDelegation(ticket,audience,action,requestHash).actor();}
 public Delegation consumeDelegation(String ticket,String audience,String action,String requestHash){if(ticket==null||ticket.length()>256||audience==null||audience.length()>80||action==null||action.length()>80||requestHash==null||!requestHash.matches("[0-9a-f]{64}"))throw new SecurityFailure("INVALID_SERVICE_TICKET",401);record Consumed(ActorRef ref,AuthorizationDecision decision,ServiceExecutionContext.Validation validation){}var consumed=db.tx(c->{ActorRef ref;ResourceRef resource;UUID execution;
  // Epoch first, then session/ticket: all paths share one lock order and serialize same-subject revocation.
  try(var s=SecurityDatabase.statement(c,"SELECT s.subject_id,s.tenant_id,s.session_id,t.authentication_version,t.resource_type,t.resource_id,t.execution_run_id FROM service_call_ticket t JOIN auth_session s ON s.session_id=t.actor_session_id WHERE ticket_hash=? AND audience=? AND action=? AND request_sha256=? AND consumed_at IS NULL",CredentialDigests.hash(ticket),audience,action,requestHash);var r=s.executeQuery()){if(!r.next())throw new SecurityFailure("INVALID_SERVICE_TICKET",401);ref=new ActorRef(r.getString(1),r.getString(2),r.getString(3),r.getLong(4));resource=r.getString(5)==null?null:new ResourceRef(r.getString(5),r.getString(6));execution=r.getObject(7,UUID.class);}
  AuthenticationService.lockEpoch(c,ref);
  try(var lock=SecurityDatabase.statement(c,"SELECT ticket_hash FROM service_call_ticket WHERE ticket_hash=? FOR UPDATE",CredentialDigests.hash(ticket));var locked=lock.executeQuery()){if(!locked.next())throw new SecurityFailure("INVALID_SERVICE_TICKET",401);}
  try(var s=SecurityDatabase.statement(c,"UPDATE service_call_ticket SET consumed_at=clock_timestamp() WHERE ticket_hash=? AND consumed_at IS NULL AND expires_at>clock_timestamp()",CredentialDigests.hash(ticket))){if(s.executeUpdate()!=1)throw new SecurityFailure("INVALID_SERVICE_TICKET",401);}var decision=authorization.decide(c,ref,action,resource,Phase.TOOL_DISPATCH,null);return new Consumed(ref,decision,!decision.allowed()||execution==null?null:ServiceExecutionContext.validate(c,authorization,ref,execution));});consumed.decision().requireAllowed();return new Delegation(consumed.ref(),consumed.validation()==null?null:consumed.validation().require());}
}
