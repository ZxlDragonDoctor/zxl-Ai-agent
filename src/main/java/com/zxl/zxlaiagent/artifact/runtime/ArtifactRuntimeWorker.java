package com.zxl.zxlaiagent.artifact.runtime;

import com.sun.net.httpserver.*;
import com.zxl.zxlaiagent.artifact.ControlledArtifactService;
import com.zxl.zxlaiagent.security.*;
import com.zxl.zxlaiagent.persistence.DatabaseSchemaLifecycle;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import static com.zxl.zxlaiagent.artifact.runtime.ArtifactRuntimeProtocol.*;

/** Dedicated loopback runtime service. Explicit wiring; no application controller scan or model credentials. */
public final class ArtifactRuntimeWorker implements AutoCloseable {
 private record Registered(Request request,ArtifactProcessSupervisor.Job job){}
 private final ArtifactRuntimeAuthority authority;private final ArtifactProcessSupervisor supervisor;private final String token;
 private final Semaphore capacity=new Semaphore(6);private final ConcurrentMap<UUID,Registered> jobs=new ConcurrentHashMap<>();
 private final ExecutorService threads=new ThreadPoolExecutor(8,8,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(16),r->{var t=new Thread(r,"artifact-runtime-http");t.setDaemon(true);return t;});private HttpServer server;
 public ArtifactRuntimeWorker(ArtifactRuntimeAuthority authority,ArtifactProcessSupervisor supervisor,String token){if(token==null||!token.matches("[A-Za-z0-9_-]{43,256}")||token.chars().distinct().count()<12)throw new IllegalArgumentException("High entropy internal service token required");this.authority=authority;this.supervisor=supervisor;this.token=token;}
 public synchronized int start(int port)throws IOException{if(server!=null)throw new IllegalStateException();server=HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"),port),16);server.createContext(PATH,this::handle);server.setExecutor(threads);server.start();return server.getAddress().getPort();}
 private static String header(HttpExchange exchange,String name){var values=exchange.getRequestHeaders().get(name);return values!=null&&values.size()==1?values.get(0):null;}
 private void handle(HttpExchange exchange)throws IOException{
  Registered registered=null;boolean streaming=false,reserved=false,cleanupConfirmed=false;
  try{
   if(!equalSecret(header(exchange,"X-Internal-Service-Token"),token)||exchange.getRequestHeaders().containsKey("Cookie"))throw new SecurityFailure("SERVICE_UNAUTHENTICATED",401);
   if(!"POST".equals(exchange.getRequestMethod())||exchange.getRequestURI().getRawQuery()!=null)throw new IllegalArgumentException("INVALID_ARTIFACT_REQUEST");
   String path=exchange.getRequestURI().getRawPath();
   if(path.startsWith(PATH+"/")&&path.endsWith("/cancel")){
    String id=path.substring(PATH.length()+1,path.length()-7);UUID execution=UUID.fromString(id);if(!execution.toString().equals(id)||exchange.getRequestBody().readNBytes(1).length!=0)throw new IllegalArgumentException();
    var target=jobs.get(execution);if(target==null||!equalSecret(header(exchange,"X-Artifact-Cleanup"),target.request().cancelSecret()))throw new SecurityFailure("RESOURCE_UNAVAILABLE",404);
    target.job().cancel();exchange.sendResponseHeaders(202,-1);return;
   }
   if(!PATH.equals(path))throw new SecurityFailure("RESOURCE_UNAVAILABLE",404);
   byte[] body=exchange.getRequestBody().readNBytes(2049);Request request=parse(body);
   if(!capacity.tryAcquire())throw new SecurityFailure("ARTIFACT_RUNTIME_CAPACITY",429);reserved=true;
   registered=new Registered(request,new ArtifactProcessSupervisor.Job());if(jobs.putIfAbsent(request.executionId(),registered)!=null)throw new SecurityFailure("ARTIFACT_ALREADY_DISPATCHED",409);
   var admission=authority.admit(header(exchange,"X-Service-Call"),body,request);
   exchange.getResponseHeaders().set("Content-Type","application/x-ndjson; charset=utf-8");exchange.getResponseHeaders().set("Cache-Control","no-store");exchange.sendResponseHeaders(200,0);streaming=true;
   var output=exchange.getResponseBody();var active=registered;
   var outcome=supervisor.execute(request,admission.input(),active.job(),go->authority.dispatch(admission.actor(),request,go),type->{try{frame(output,request,type,Map.of());}catch(IOException disconnected){active.job().cancel();}});
   if(outcome.cleanupConfirmed()){authority.confirmCleanup(request);cleanupConfirmed=true;}
   if(outcome.success()&&!active.job().cancelled()){
    authority.checkPublish(admission.actor(),request);
    if(active.job().cancelled())frame(output,request,"FAILED",Map.of("code","CANCELLED","cleanupConfirmed",outcome.cleanupConfirmed()));
    else frame(output,request,"RESULT",Map.of("excerpt",outcome.excerpt(),"truncated",outcome.truncated(),"cleanupConfirmed",true));
   }else frame(output,request,"FAILED",Map.of("code",outcome.code(),"cleanupConfirmed",outcome.cleanupConfirmed()));
  }catch(Exception failure){
   if(registered!=null)registered.job().cancel();
   if(!streaming){int status=failure instanceof SecurityFailure security?security.status():400;byte[] body=JSON.writeValueAsBytes(Map.of("code",status==401?"SERVICE_UNAUTHENTICATED":"ARTIFACT_RUNTIME_REJECTED"));exchange.getResponseHeaders().set("Content-Type","application/json");exchange.sendResponseHeaders(status,body.length);exchange.getResponseBody().write(body);}
   else if(registered!=null){try{frame(exchange.getResponseBody(),registered.request(),"FAILED",Map.of("code","ARTIFACT_RUNTIME_FAILED","cleanupConfirmed",cleanupConfirmed));}catch(IOException ignored){}}
  }finally{if(registered!=null)jobs.remove(registered.request().executionId(),registered);if(reserved)capacity.release();exchange.close();}
 }
 private static void frame(OutputStream output,Request request,String type,Map<String,Object> fields)throws IOException{var row=new LinkedHashMap<String,Object>();row.put("type",type);row.put("executionId",request.executionId());row.put("inputSha256",request.inputSha256());row.putAll(fields);output.write(JSON.writeValueAsBytes(row));output.write('\n');output.flush();}
 @Override public synchronized void close(){jobs.values().forEach(job->job.job().cancel());if(server!=null)server.stop(jobs.isEmpty()?0:15);threads.shutdownNow();supervisor.close();}
 public static void main(String[] args)throws Exception{
  if(args.length!=0)throw new IllegalArgumentException("No caller configuration accepted");
  var db=new SecurityDatabase(System.getenv("LESSON12_DB_URL"),System.getenv("LESSON12_DB_USER"),System.getenv("LESSON12_DB_PASSWORD"),DatabaseSchemaLifecycle.Mode.VALIDATE);
  var authorization=new AuthorizationService(db);var artifacts=new ControlledArtifactService(db,authorization);
  var directory=Path.of(System.getenv().getOrDefault("AGENT_ARTIFACT_RUNTIME_DIR","scripts/lesson18-runtime")).toAbsolutePath().normalize();
  var supervisor=new ArtifactProcessSupervisor(directory,System.getenv().getOrDefault("AGENT_ARTIFACT_PYTHON","python3"));
  var worker=new ArtifactRuntimeWorker(new ArtifactRuntimeAuthority(db,authorization,new ServiceCallAuthorizer(db,authorization),artifacts),supervisor,System.getenv("LESSON17_INTERNAL_SERVICE_TOKEN"));
  try{worker.start(Integer.parseInt(System.getenv().getOrDefault("AGENT_ARTIFACT_WORKER_PORT","18138")));Runtime.getRuntime().addShutdownHook(new Thread(()->{worker.close();db.close();}));}catch(Exception failure){worker.close();db.close();throw failure;}
 }
}
