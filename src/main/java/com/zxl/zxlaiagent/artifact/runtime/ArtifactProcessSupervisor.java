package com.zxl.zxlaiagent.artifact.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import static com.zxl.zxlaiagent.artifact.runtime.ArtifactRuntimeProtocol.*;

/** Fixed host bridge launcher. Cancellation success requires a cleanup acknowledgement, never CLI kill alone. */
public final class ArtifactProcessSupervisor implements AutoCloseable {
 @FunctionalInterface public interface DispatchGate{void dispatch(Runnable shortPipeWrite);}
 public record Outcome(boolean success,String excerpt,boolean truncated,boolean cleanupConfirmed,String code){}
 public static final class Job {
  private final AtomicBoolean cancelled=new AtomicBoolean();private volatile Process process;private volatile OutputStream stdin;private volatile boolean initialized;
  public boolean cancelled(){return cancelled.get();}
  public void cancel(){if(cancelled.compareAndSet(false,true)&&initialized)send("CANCEL");}
  private synchronized void send(String type){try{if(stdin!=null){stdin.write(("{\"type\":\""+type+"\"}\n").getBytes(StandardCharsets.US_ASCII));stdin.flush();}}catch(IOException ignored){cancelled.set(true);}}
 }
 private final Set<Job> active=ConcurrentHashMap.newKeySet();
 private final Path directory;private final String python;private final ScheduledExecutorService timers=Executors.newScheduledThreadPool(2,r->{var t=new Thread(r,"artifact-cleanup-watchdog");t.setDaemon(true);return t;});
 public ArtifactProcessSupervisor(Path directory,String python){if(directory==null||!directory.isAbsolute()||!Files.isRegularFile(directory.resolve("artifact_bridge.py"))||python==null||python.isBlank())throw new IllegalArgumentException("Trusted bridge deployment required");this.directory=directory;this.python=python;}
 public static Map<String,String> childEnvironment(Map<String,String> source){Map<String,String> result=new HashMap<>();for(String key:List.of("PATH","Path","PATHEXT","SystemRoot","SYSTEMROOT","WINDIR","TEMP","TMP","HOME","USERPROFILE","DOCKER_CONFIG","LESSON18_RUNTIME_DB","LESSON18_RUNTIME_DB_MAX_BYTES"))if(source.containsKey(key))result.put(key,source.get(key));result.put("PYTHONIOENCODING","utf-8");return result;}
 public Outcome execute(Request request,byte[] input,Job job,DispatchGate gate,Consumer<String> events){
  if(input==null||input.length==0||input.length>8192||!sha(input).equals(request.inputSha256()))throw new IllegalArgumentException("INPUT_MISMATCH");
  active.add(job);boolean cleanup=false,success=false,queued=false,dispatched=false,terminal=false;String excerpt=null,code="WORKER_FAILED";boolean truncated=false;long finish=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(request.budgetMs()+15000L);
  ScheduledFuture<?> timeout=null,killer=null;Process process=null;
  try{
   if(job.cancelled())return new Outcome(false,null,false,true,"CANCELLED");
   var builder=new ProcessBuilder(python,"-B",directory.resolve("artifact_bridge.py").toString()).directory(directory.toFile()).redirectError(ProcessBuilder.Redirect.DISCARD);builder.environment().clear();builder.environment().putAll(childEnvironment(System.getenv()));
   process=builder.start();job.process=process;job.stdin=process.getOutputStream();final Process owned=process;
   timeout=timers.schedule(job::cancel,request.budgetMs(),TimeUnit.MILLISECONDS);
   killer=timers.schedule(()->{job.cancelled.set(true);owned.destroyForcibly();},request.budgetMs()+15000L,TimeUnit.MILLISECONDS);
   byte[] initial=JSON.writeValueAsBytes(Map.of("executionId",request.executionId().toString(),"inputSha256",request.inputSha256(),"inputBase64",Base64.getEncoder().encodeToString(input),"budgetMs",request.budgetMs()));
   if(initial.length+1>16384)throw new IOException();job.stdin.write(initial);job.stdin.write('\n');job.stdin.flush();job.initialized=true;if(job.cancelled())job.send("CANCEL");
   for(int frames=0;frames<16;frames++){
    String line=line(process.getInputStream(),4096);if(line==null)break;
    JsonNode frame=JSON.readTree(line);String type=frame.path("type").asText();
    if(terminal){job.cancel();success=false;cleanup=false;code="INVALID_PROTOCOL";break;}
    if("QUEUED".equals(type)&&frame.size()==1&&!queued&&!dispatched){queued=true;events.accept("QUEUED");}
    else if("READY".equals(type)&&frame.size()==1&&queued&&!dispatched){
     if(job.cancelled()){job.send("CANCEL");continue;}
     try{gate.dispatch(()->{if(job.cancelled())throw new IllegalStateException("CANCELLED");job.send("GO");if(job.cancelled())throw new IllegalStateException("CANCELLED");});dispatched=true;events.accept("DISPATCHED");}catch(RuntimeException denied){job.cancel();code="CANCELLED";}
    }else if("RESULT".equals(type)&&frame.size()==4&&frame.path("excerpt").isTextual()&&frame.path("truncated").isBoolean()&&frame.path("cleanupConfirmed").isBoolean()){
     terminal=true;cleanup=frame.path("cleanupConfirmed").asBoolean();excerpt=frame.path("excerpt").asText();truncated=frame.path("truncated").asBoolean();success=dispatched&&!job.cancelled()&&cleanup&&matchesExcerpt(input,excerpt,truncated);code=success?"OK":job.cancelled()?"CANCELLED":"INVALID_RESPONSE";
    }else if("FAILED".equals(type)&&frame.size()==3&&frame.path("code").isTextual()&&frame.path("cleanupConfirmed").isBoolean()){
     terminal=true;cleanup=frame.path("cleanupConfirmed").asBoolean();String received=frame.path("code").asText();code=Set.of("CANCELLED","TIMED_OUT","CAPACITY","CLEANUP_REQUIRED","CREATE_UNCONFIRMED","INVALID_PROTOCOL","WORKER_FAILED").contains(received)?received:"WORKER_FAILED";
    }else{job.cancel();code="INVALID_PROTOCOL";}
   }
   if(!terminal){success=false;cleanup=false;job.cancel();}
  }catch(Exception failure){job.cancel();success=false;cleanup=false;if(process!=null)cleanup=awaitCleanup(process.getInputStream());}
  finally{
   if(process!=null){try{process.getOutputStream().close();long remaining=Math.max(1,TimeUnit.NANOSECONDS.toMillis(finish-System.nanoTime()));if(!process.waitFor(remaining,TimeUnit.MILLISECONDS)){process.destroyForcibly();cleanup=false;success=false;}else if(process.exitValue()!=0){success=false;cleanup=false;}}catch(Exception interrupted){process.destroyForcibly();cleanup=false;success=false;Thread.currentThread().interrupt();}finally{try{process.getInputStream().close();}catch(IOException ignored){}}}
   if(timeout!=null)timeout.cancel(false);if(killer!=null)killer.cancel(false);
   active.remove(job);
  }
  if(job.cancelled())success=false;
  return new Outcome(success,success?excerpt:null,success&&truncated,cleanup,success?"OK":cleanup?code:"CLEANUP_REQUIRED");
 }
 private static String line(InputStream input,int maximum)throws IOException{var out=new ByteArrayOutputStream();for(int next;(next=input.read())!=-1;){if(next=='\n')return out.toString(StandardCharsets.UTF_8);if(out.size()>=maximum)throw new IOException("INVALID_PROTOCOL");out.write(next);}if(out.size()!=0)throw new IOException("INVALID_PROTOCOL");return null;}
 private static boolean awaitCleanup(InputStream input){for(int attempts=0;attempts<8;attempts++){try{String line=line(input,4096);if(line==null)return false;JsonNode frame=JSON.readTree(line);if(frame.path("cleanupConfirmed").isBoolean()&&frame.path("cleanupConfirmed").asBoolean()&&(("FAILED".equals(frame.path("type").asText())&&frame.size()==3&&frame.path("code").isTextual())||("RESULT".equals(frame.path("type").asText())&&frame.size()==4&&frame.path("excerpt").isTextual()&&frame.path("truncated").isBoolean())))return true;}catch(Exception ignored){}}return false;}
 @Override public void close(){var stopping=List.copyOf(active);stopping.forEach(Job::cancel);long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);for(Job job:stopping){Process p=job.process;if(p==null)continue;try{if(!p.waitFor(Math.max(1,TimeUnit.NANOSECONDS.toMillis(end-System.nanoTime())),TimeUnit.MILLISECONDS))p.destroyForcibly();}catch(InterruptedException interrupted){p.destroyForcibly();Thread.currentThread().interrupt();}}timers.shutdownNow();}
}
