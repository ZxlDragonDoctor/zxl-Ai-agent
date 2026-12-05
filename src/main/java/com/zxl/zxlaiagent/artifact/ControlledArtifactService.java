package com.zxl.zxlaiagent.artifact;

import com.zxl.zxlaiagent.security.*;
import com.zxl.zxlaiagent.security.execution.OperationBoundary;
import java.nio.*;
import java.nio.charset.*;
import java.security.*;
import java.sql.*;
import java.time.Duration;
import java.util.*;

/** Server-only bounded artifact storage. The supplied runtime is a local cancellation/admission
 * boundary, never an ActorBoundary or another PG authorization transaction. No remote work here. */
public final class ControlledArtifactService {
 public record Policy(int subjectBytes,int tenantBytes,int subjectArtifacts,int tenantArtifacts,Duration ttl){
  public Policy{if(subjectBytes<8192||tenantBytes<subjectBytes||tenantBytes>16*1024*1024||subjectArtifacts<1||tenantArtifacts<subjectArtifacts||tenantArtifacts>4096||ttl==null||ttl.compareTo(Duration.ofSeconds(1))<0||ttl.compareTo(Duration.ofDays(1))>0)throw new IllegalArgumentException("Bounded artifact policy required");}
  public static Policy defaults(){return new Policy(65536,524288,32,256,Duration.ofMinutes(15));}
 }
 public enum CleanupStatus { CONFIRMED, UNCONFIRMED }
 public enum Failure { WORKER_FAILED, CANCELLED, TIMED_OUT, CLEANUP_REQUIRED }
 public record Execution(UUID id,UUID inputId,UUID runId,String inputSha256,String status,UUID resultId,CleanupStatus cleanupStatus,String failureCode){}
 public record ExecutionAdmission(Execution execution,boolean created){}
 private final SecurityDatabase db;private final AuthorizationService authorization;private final Policy policy;private final ControlledArtifactRepository repo=new ControlledArtifactRepository();
 public ControlledArtifactService(SecurityDatabase db,AuthorizationService authorization){this(db,authorization,Policy.defaults());}
 public ControlledArtifactService(SecurityDatabase db,AuthorizationService authorization,Policy policy){this.db=Objects.requireNonNull(db);this.authorization=Objects.requireNonNull(authorization);this.policy=Objects.requireNonNull(policy);}
 static byte[] validatedText(byte[] input){
  if(input==null||input.length==0||input.length>8192)throw new IllegalArgumentException("Bounded UTF-8 text required");
  byte[] copy=input.clone();try{String text=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(copy)).toString();if(text.isBlank()||text.indexOf('\0')>=0)throw new IllegalArgumentException("Bounded UTF-8 text required");}catch(CharacterCodingException invalid){throw new IllegalArgumentException("Bounded UTF-8 text required");}return copy;
 }
 static String sha256(byte[] bytes){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}catch(NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}}
 private List<AuthorizationService.Permission> permissions(UUID run,String action,UUID artifact){Objects.requireNonNull(run);return List.of(new AuthorizationService.Permission("artifact.readOwn".equals(action)?"run.readOwn":"run.writeOwn",new ResourceRef("run",run.toString())),new AuthorizationService.Permission(action,artifact==null?null:new ResourceRef("artifact",artifact.toString())));}
 private <T>T gate(ActorRef actor,UUID run,String action,UUID artifact,Phase phase,OperationBoundary.SqlWork<T> work){return db.tx(c->authorization.sqlGate(c,actor,permissions(run,action,artifact),phase,run.toString(),work)).result();}
 private <T>T local(OperationBoundary runtime,Phase phase,java.util.function.Supplier<T> work){
  Objects.requireNonNull(runtime);if(runtime instanceof com.zxl.zxlaiagent.security.execution.ActorBoundary)throw new IllegalArgumentException("Local execution boundary required");return runtime.start(phase,work);
 }
 public ControlledArtifact createInput(ActorRef actor,UUID run,byte[] utf8,OperationBoundary runtime){byte[] bytes=validatedText(utf8);return local(runtime,Phase.PERSIST,()->gate(actor,run,"artifact.create",null,Phase.PERSIST,c->repo.insert(c,actor,run,ControlledArtifact.Purpose.INPUT,bytes,sha256(bytes),policy)));}
 public ControlledArtifact read(ActorRef actor,UUID run,UUID id){return gate(actor,run,"artifact.readOwn",Objects.requireNonNull(id),Phase.SOURCE_READ,c->repo.artifact(c,actor,run,id,null));}
 public ExecutionAdmission beginExecution(ActorRef actor,UUID run,UUID input,OperationBoundary runtime){return local(runtime,Phase.TOOL_DISPATCH,()->gate(actor,run,"artifact.executeOwn",Objects.requireNonNull(input),Phase.TOOL_DISPATCH,c->repo.begin(c,actor,run,repo.artifact(c,actor,run,input,ControlledArtifact.Purpose.INPUT))));}
 public Execution execution(ActorRef actor,UUID run,UUID id){return db.tx(c->{UUID input=repo.executionInput(c,Objects.requireNonNull(id));return authorization.sqlGate(c,actor,permissions(run,"artifact.readOwn",input),Phase.HISTORY_READ,run.toString(),x->repo.execution(x,actor,run,id));}).result();}
 public ControlledArtifact complete(ActorRef actor,UUID run,UUID id,String expectedInputSha256,byte[] output,CleanupStatus cleanup,OperationBoundary runtime){
  byte[] bytes=validatedText(output);Objects.requireNonNull(cleanup);
  record Completion(ControlledArtifact artifact,boolean cleanupRejected){}
  Completion done=local(runtime,Phase.RESULT_PERSIST,()->db.tx(c->{UUID input=repo.executionInput(c,Objects.requireNonNull(id));return authorization.sqlGate(c,actor,permissions(run,"artifact.executeOwn",input),Phase.RESULT_PERSIST,run.toString(),y->{
   var execution=repo.execution(y,actor,run,id);var source=repo.artifact(y,actor,run,execution.inputId(),ControlledArtifact.Purpose.INPUT);
   if(!Objects.equals(expectedInputSha256,execution.inputSha256())||!source.sha256().equals(execution.inputSha256()))throw ControlledArtifactRepository.unavailable();
   if("SUCCEEDED".equals(execution.status())){var existing=repo.artifact(y,actor,run,execution.resultId(),ControlledArtifact.Purpose.OUTPUT);if(cleanup!=CleanupStatus.CONFIRMED||!existing.sha256().equals(sha256(bytes)))throw new IllegalStateException("ARTIFACT_COMPLETION_CONFLICT");return new Completion(existing,false);}
   if(!"RUNNING".equals(execution.status()))throw new IllegalStateException("ARTIFACT_EXECUTION_TERMINAL");
   if(cleanup!=CleanupStatus.CONFIRMED){repo.fail(y,id,Failure.CLEANUP_REQUIRED,cleanup);return new Completion(null,true);}
   var saved=repo.insert(y,actor,run,ControlledArtifact.Purpose.OUTPUT,bytes,sha256(bytes),policy);repo.finish(y,id,saved.id());return new Completion(saved,false);
  });}).result());
  if(done.cleanupRejected())throw new IllegalStateException("ARTIFACT_CLEANUP_REQUIRED");return done.artifact();
 }
 /** Neutral terminal bookkeeping may finish after runtime cancellation; it can never save body/output.
  * Current actor authorization still applies. Revoked cleanup must use the coordinator's own ledger. */
 public Execution failExecution(ActorRef actor,UUID run,UUID id,Failure failure,CleanupStatus cleanup){
  Objects.requireNonNull(failure);Objects.requireNonNull(cleanup);return db.tx(c->{UUID input=repo.executionInput(c,Objects.requireNonNull(id));return authorization.sqlGate(c,actor,permissions(run,"artifact.executeOwn",input),Phase.PERSIST,run.toString(),x->{var current=repo.execution(x,actor,run,id);if("SUCCEEDED".equals(current.status()))throw new IllegalStateException("ARTIFACT_EXECUTION_TERMINAL");repo.fail(x,id,failure,cleanup);return repo.execution(x,actor,run,id);});}).result();
 }
 /** De-escalation only, for the same-package coordinator holding the genuine created admission.
  * Deliberately confers no current read/publish permission and never accesses content bytes. */
 Execution neutralFailureAfterAdmission(ActorRef actor,UUID run,ExecutionAdmission admission,Failure failure,CleanupStatus cleanup){
  Objects.requireNonNull(actor);Objects.requireNonNull(run);Objects.requireNonNull(failure);Objects.requireNonNull(cleanup);
  if(admission==null||!admission.created()||admission.execution()==null||!run.equals(admission.execution().runId())||!"RUNNING".equals(admission.execution().status())||admission.execution().resultId()!=null)throw new IllegalArgumentException("Captured created admission required");
  var captured=admission.execution();
  return db.tx(c->{repo.requireCapturedOwner(c,actor,run,captured);var current=repo.execution(c,actor,run,captured.id());if("SUCCEEDED".equals(current.status()))throw new IllegalStateException("ARTIFACT_EXECUTION_TERMINAL");repo.fail(c,captured.id(),failure,cleanup);return repo.execution(c,actor,run,captured.id());});
 }
 public void delete(ActorRef actor,UUID run,UUID id){gate(actor,run,"artifact.deleteOwn",Objects.requireNonNull(id),Phase.PERSIST,c->{repo.artifact(c,actor,run,id,null);repo.delete(c,id);return null;});}
 /** At most 100 expired rows for this currently authorized owner/run. No broad admin bypass. */
 public int purgeExpired(ActorRef actor,UUID run){return gate(actor,run,"artifact.purge",null,Phase.PERSIST,c->repo.purgeExpired(c,actor,run));}
}
