package com.zxl.zxlaiagent.conversation.service;

import com.zxl.zxlaiagent.agent.BaseAgent;
import com.zxl.zxlaiagent.security.*;
import org.springframework.stereotype.Component;
import java.util.*;

/** Local request signals only. No authorization transaction, cleanup claim or background thread. */
@Component
public final class AgentCancellationRegistry {
 public record Cancellation(UUID runId,boolean requested){}
 private final Map<UUID,Entry> entries=new HashMap<>();
 private static final class Entry {
  final String tenant,subject;final BaseAgent agent;boolean attempted,accepted;
  Entry(ActorRef actor,BaseAgent agent){tenant=actor.tenantId();subject=actor.subjectId();this.agent=agent;}
  synchronized boolean cancel(){if(!attempted){attempted=true;accepted=agent.requestCancellation();}return accepted;}
 }
 public final class Lease implements AutoCloseable {
  private final UUID run;private final Entry entry;
  private Lease(UUID run,Entry entry){this.run=run;this.entry=entry;}
  public void close(){synchronized(AgentCancellationRegistry.this){entries.remove(run,entry);}}
 }
 public synchronized Lease register(ActorRef actor,UUID run,BaseAgent agent){
  Objects.requireNonNull(actor);Objects.requireNonNull(run);Objects.requireNonNull(agent);
  if(entries.containsKey(run))throw new IllegalStateException("AGENT_RUN_ALREADY_REGISTERED");
  if(entries.size()>=64)throw new IllegalStateException("AGENT_CANCEL_CAPACITY");
  var entry=new Entry(actor,agent);entries.put(run,entry);return new Lease(run,entry);
 }
 public Cancellation cancel(ActorRef actor,UUID run){
  Objects.requireNonNull(actor);Objects.requireNonNull(run);Entry entry;
  synchronized(this){entry=entries.get(run);if(entry!=null&&(!entry.tenant.equals(actor.tenantId())||!entry.subject.equals(actor.subjectId())))throw new SecurityFailure("RESOURCE_UNAVAILABLE",404);}
  return new Cancellation(run,entry!=null&&entry.cancel());
 }
}
