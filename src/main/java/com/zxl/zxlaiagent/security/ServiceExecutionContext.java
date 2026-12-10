package com.zxl.zxlaiagent.security;
import java.sql.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
/** Trusted Java infrastructure only. No public DTO or trace-header conversion exists. */
public final class ServiceExecutionContext {
 private ServiceExecutionContext() {}
 public record Context(UUID runId,Instant deadline) {
  public Context {Objects.requireNonNull(runId);Objects.requireNonNull(deadline);}
  @Override public String toString(){return "ServiceExecutionContext[redacted]";}
 }
 /** Expected authorization/context rejection is data until the ticket transaction commits. */
 record Validation(Context context,AuthorizationDecision decision,boolean valid) {
  Context require(){decision.requireAllowed();if(!valid)throw new SecurityFailure("INVALID_SERVICE_EXECUTION",401);return context;}
 }
 static Context require(Connection c,AuthorizationService auth,ActorRef actor,UUID run)throws SQLException {return validate(c,auth,actor,run).require();}
 static Validation validate(Connection c,AuthorizationService auth,ActorRef actor,UUID run)throws SQLException {
  var decision=auth.decide(c,actor,"run.readOwn",new ResourceRef("run",run.toString()),Phase.TOOL_DISPATCH,null);
  if(!decision.allowed())return new Validation(null,decision,false);
  try(var s=SecurityDatabase.statement(c,"SELECT deadline,actor_session_id,authentication_version,tenant_id,subject_id,deadline>clock_timestamp() FROM service_execution_context WHERE run_id=?",run);var r=s.executeQuery()) {
   if(!r.next()||!r.getBoolean(6)||!actor.sessionId().equals(r.getString(2))||actor.authenticationVersion()!=r.getLong(3)||!actor.tenantId().equals(r.getString(4))||!actor.subjectId().equals(r.getString(5)))return new Validation(null,decision,false);
   return new Validation(new Context(run,r.getTimestamp(1).toInstant()),decision,true);
  }
 }
 static Instant canonicalDeadline(Instant deadline){if(deadline==null)throw new SecurityFailure("INVALID_SERVICE_EXECUTION",401);return deadline.truncatedTo(ChronoUnit.MICROS);}
}
