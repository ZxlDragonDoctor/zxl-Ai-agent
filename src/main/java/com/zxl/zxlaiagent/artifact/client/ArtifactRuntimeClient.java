package com.zxl.zxlaiagent.artifact.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.zxl.zxlaiagent.artifact.runtime.ArtifactRuntimeProtocol;
import com.zxl.zxlaiagent.security.*;
import com.zxl.zxlaiagent.security.execution.OperationBoundary;
import java.io.ByteArrayOutputStream;
import java.net.*;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import static com.zxl.zxlaiagent.artifact.runtime.ArtifactRuntimeProtocol.*;

/** One bounded attempt against a fixed local control service. Never transports input bytes over HTTP. */
public final class ArtifactRuntimeClient implements ArtifactGateway {
    private static final Semaphore CAPACITY = new Semaphore(6);
    private static final ExecutorService IO = new ThreadPoolExecutor(4,4,0,TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(64), r->{var t=new Thread(r,"artifact-client-http");t.setDaemon(true);return t;});
    private final URI origin;
    private final String credential;
    private final ServiceCallAuthorizer tickets;
    private final HttpClient http;

    public ArtifactRuntimeClient(URI origin,String credential,ServiceCallAuthorizer tickets) {
        if(origin==null || !"http".equals(origin.getScheme()) || !"127.0.0.1".equals(origin.getHost())
                || origin.getPort()<1 || origin.getPort()>65535 || origin.getUserInfo()!=null
                || origin.getRawQuery()!=null || origin.getFragment()!=null
                || !(origin.getRawPath().isEmpty() || "/".equals(origin.getRawPath())))
            throw new IllegalArgumentException("Fixed loopback worker origin required");
        if(credential==null || !credential.matches("[A-Za-z0-9_-]{43,256}") || credential.chars().distinct().count()<12)
            throw new IllegalArgumentException("High entropy internal credential required");
        this.origin=URI.create("http://127.0.0.1:"+origin.getPort());this.credential=credential;
        this.tickets=Objects.requireNonNull(tickets);
        this.http=HttpClient.newBuilder().executor(IO).connectTimeout(Duration.ofSeconds(2))
                .followRedirects(HttpClient.Redirect.NEVER).proxy(new ProxySelector(){
                    public List<Proxy> select(URI uri){return List.of(Proxy.NO_PROXY);}
                    public void connectFailed(URI uri,SocketAddress address,java.io.IOException failure){}
                }).build();
    }

    @Override public Reply execute(ActorRef actor,Work work,Duration budget,OperationBoundary local,Consumer<Stage> stages) {
        Objects.requireNonNull(actor);Objects.requireNonNull(local);Objects.requireNonNull(stages);
        if(work==null || work.executionId()==null || work.runId()==null || work.inputId()==null
                || work.input()==null || work.input().length<1 || work.input().length>8192
                || !sha(work.input()).equals(work.inputSha256()) || budget==null
                || budget.compareTo(Duration.ofMillis(100))<0 || budget.compareTo(Duration.ofSeconds(30))>0)
            throw new IllegalArgumentException("Invalid bounded artifact work");
        checkLocal(local);
        if(!CAPACITY.tryAcquire())throw new Failure(FailureCode.WORKER_FAILED,true);
        long end=System.nanoTime()+budget.toNanos();
        byte[] secret=new byte[32];new SecureRandom().nextBytes(secret);
        String cancelSecret=Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
        Request request=new Request(work.executionId(),work.runId(),work.inputId(),work.inputSha256(),cancelSecret,
                (int)Math.min(10000,budget.toMillis()));
        CompletableFuture<HttpResponse<Reply>> pending=null;
        Stream subscriber=new Stream(work,local,stages);
        boolean dispatched=false,finished=false;
        try {
            byte[] body=JSON.writeValueAsBytes(request);
            // Ticket transaction is independent of local admission; READY and publication reauthorize later.
            String ticket=tickets.issue(actor,"artifact-runtime","artifact.executeOwn",new ResourceRef("artifact",work.inputId().toString()),
                    ServiceCallAuthorizer.requestHash("POST",PATH,body));
            var httpRequest=HttpRequest.newBuilder(origin.resolve(PATH)).timeout(remaining(end,local))
                    .header("X-Internal-Service-Token",credential).header("X-Service-Call",ticket)
                    .header("Content-Type","application/json").header("Accept","application/x-ndjson")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body)).build();
            // Only asynchronous dispatch, never a remote wait, is inside the local cancellation gate.
            pending=local.start(Phase.TOOL_DISPATCH,()->http.sendAsync(httpRequest,info->{
                if(info.statusCode()!=200 || !info.headers().firstValue("Content-Type").orElse("").toLowerCase(Locale.ROOT).startsWith("application/x-ndjson"))
                    return new Rejected();
                return subscriber;
            }));
            dispatched=true;
            while(true) {
                try {
                    var response=pending.get(Math.min(50,Math.max(1,remaining(end,local).toMillis())),TimeUnit.MILLISECONDS);
                    remaining(end,local);Reply result=response.body();finished=true;return result;
                } catch(TimeoutException slice){remaining(end,local);}
            }
        } catch(Failure known) {throw known;}
        catch(InterruptedException interrupted) {Thread.currentThread().interrupt();throw new Failure(FailureCode.CANCELLED,false);}
        catch(ExecutionException failed) {
            Throwable cause=failed.getCause();
            while(cause!=null){if(cause instanceof Failure known)throw known;if(cause instanceof HttpTimeoutException)throw new Failure(FailureCode.TIMED_OUT,false);cause=cause.getCause();}
            throw new Failure(FailureCode.WORKER_FAILED,false);
        } catch(RuntimeException failed) {
            // A local cancellation exception has no authority to publish a worker response.
            checkLocal(local);throw new Failure(FailureCode.WORKER_FAILED,!dispatched);
        } catch(Exception failed) {throw new Failure(FailureCode.WORKER_FAILED,!dispatched);}
        finally {
            if(!finished){subscriber.cancel();if(pending!=null)pending.cancel(true);if(dispatched)cancel(request);}
            CAPACITY.release();
        }
    }

    private void cancel(Request work) {
        try {
            var request=HttpRequest.newBuilder(origin.resolve(PATH+"/"+work.executionId()+"/cancel"))
                    .timeout(Duration.ofSeconds(1)).header("X-Internal-Service-Token",credential)
                    .header("X-Artifact-Cleanup",work.cancelSecret()).POST(HttpRequest.BodyPublishers.noBody()).build();
            // Stopping is best effort; a 202 only means accepted, never verified cleanup.
            http.sendAsync(request,ignored->new Discard()).exceptionally(ignored->null);
        } catch(RuntimeException ignored) { /* no new authority, retry or synthetic cleanup acknowledgement */ }
    }
    private static void checkLocal(OperationBoundary local){
        if(Thread.currentThread().isInterrupted())throw new Failure(FailureCode.CANCELLED,false);
        try{local.check(Phase.TOOL_DISPATCH);}catch(RuntimeException closed){throw new Failure(FailureCode.CANCELLED,false);}
    }
    private static Duration remaining(long end,OperationBoundary local){checkLocal(local);long nanos=end-System.nanoTime();if(nanos<=0)throw new Failure(FailureCode.TIMED_OUT,false);return Duration.ofNanos(nanos);}

    private static final class Stream implements HttpResponse.BodySubscriber<Reply> {
        private final Work work;private final OperationBoundary local;private final Consumer<Stage> stages;
        private final CompletableFuture<Reply> body=new CompletableFuture<>();
        private final ByteArrayOutputStream line=new ByteArrayOutputStream();
        private Flow.Subscription subscription;private int bytes,state;private Reply result;private Failure failure;
        Stream(Work work,OperationBoundary local,Consumer<Stage> stages){this.work=work;this.local=local;this.stages=stages;}
        public CompletionStage<Reply> getBody(){return body;}
        public void onSubscribe(Flow.Subscription incoming){subscription=incoming;incoming.request(1);}
        public void onNext(List<ByteBuffer> buffers){
            if(body.isDone())return;
            try{
                checkLocal(local);
                for(var buffer:buffers)while(buffer.hasRemaining()){
                    if(++bytes>8192)throw invalid();int next=buffer.get()&255;
                    if(next=='\n'){frame(line.toByteArray());line.reset();}
                    else {if(line.size()>=4096)throw invalid();line.write(next);}
                }
                subscription.request(1);
            }catch(RuntimeException invalid){cancel();body.completeExceptionally(invalid instanceof Failure?invalid:invalid());}
        }
        private void frame(byte[] raw){
            try{
                if(state==3 || raw.length==0)throw invalid();
                String text=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(raw)).toString();
                JsonNode node=JSON.readTree(text);
                if(node==null || !node.isObject() || !node.path("type").isTextual()
                        || !work.executionId().toString().equals(node.path("executionId").textValue())
                        || !work.inputSha256().equals(node.path("inputSha256").textValue()))throw invalid();
                switch(node.path("type").asText()){
                    case "QUEUED"->{if(state!=0||node.size()!=3)throw invalid();state=1;stages.accept(Stage.QUEUED);}
                    case "DISPATCHED"->{if(state!=1||node.size()!=3)throw invalid();state=2;stages.accept(Stage.DISPATCHED);}
                    case "RESULT"->{
                        if(state!=2||node.size()!=6||!node.path("excerpt").isTextual()||!node.path("truncated").isBoolean()
                                ||!node.path("cleanupConfirmed").isBoolean()||!node.path("cleanupConfirmed").booleanValue()
                                ||!matchesExcerpt(work.input(),node.path("excerpt").textValue(),node.path("truncated").booleanValue()))throw invalid();
                        result=new Reply(node.path("excerpt").textValue(),node.path("truncated").booleanValue(),true);state=3;
                    }
                    case "FAILED"->{
                        if(node.size()!=5||!node.path("code").isTextual()||!node.path("cleanupConfirmed").isBoolean())throw invalid();
                        FailureCode code=switch(node.path("code").asText()){
                            case "CANCELLED"->FailureCode.CANCELLED;
                            case "TIMED_OUT","DEADLINE_EXCEEDED"->FailureCode.TIMED_OUT;
                            case "CLEANUP_REQUIRED"->FailureCode.CLEANUP_REQUIRED;
                            default->FailureCode.WORKER_FAILED;
                        };
                        failure=new Failure(code,node.path("cleanupConfirmed").booleanValue());state=3;
                    }
                    default->throw invalid();
                }
            }catch(Failure invalid){throw invalid;}catch(Exception invalid){throw invalid();}
        }
        public void onComplete(){if(line.size()!=0||state!=3)body.completeExceptionally(invalid());else if(failure!=null)body.completeExceptionally(failure);else body.complete(result);}
        public void onError(Throwable ignored){body.completeExceptionally(invalid());}
        void cancel(){if(subscription!=null)subscription.cancel();}
        private static Failure invalid(){return new Failure(FailureCode.WORKER_FAILED,false);}
    }
    private static class Discard implements HttpResponse.BodySubscriber<Reply>{
        final CompletableFuture<Reply> body=new CompletableFuture<>();
        public CompletionStage<Reply> getBody(){return body;}
        public void onSubscribe(Flow.Subscription subscription){subscription.cancel();body.complete(null);}
        public void onNext(List<ByteBuffer> ignored){}
        public void onError(Throwable ignored){body.complete(null);}
        public void onComplete(){body.complete(null);}
    }
    private static final class Rejected extends Discard {
        @Override public void onSubscribe(Flow.Subscription subscription){subscription.cancel();body.completeExceptionally(new Failure(FailureCode.WORKER_FAILED,false));}
    }
}
