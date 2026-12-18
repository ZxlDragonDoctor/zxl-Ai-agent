package com.zxl.zxlaiagent.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.zxl.zxlaiagent.agent.stream.DashScopeAgentStreamer;
import com.zxl.zxlaiagent.multiagent.execution.WorkflowRun;
import com.zxl.zxlaiagent.multiagent.model.Task;
import com.zxl.zxlaiagent.multiagent.model.TaskLifecycle;
import com.zxl.zxlaiagent.multiagent.runtime.*;
import com.zxl.zxlaiagent.security.execution.ActorBoundary;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

/** Real PG revocation while the actual model semaphore is occupied; no provider credentials. */
class QueuedModelRevocationPgTest {
    @Test void membershipRevokedWhileModelPermitIsOccupiedNeverDispatchesHttp() throws Exception {
        String subject="queued-revoke-"+UUID.randomUUID(),tenant=subject+"-tenant";
        var occupied=new CountDownLatch(1);var release=new CountDownLatch(1);
        var executor=Executors.newFixedThreadPool(2);
        var requests=new AtomicInteger();var supplierCalls=new AtomicInteger();var deltas=new AtomicInteger();
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/chat/completions",exchange->{
            exchange.getRequestBody().readAllBytes();requests.incrementAndGet();
            byte[] body=("data: {\"choices\":[{\"delta\":{\"content\":\"safe\"},\"finish_reason\":\"stop\"}]}\n\n"+
                    "data: [DONE]\n\n").getBytes(StandardCharsets.UTF_8);
            try{exchange.getResponseHeaders().set("Content-Type","text/event-stream");exchange.sendResponseHeaders(200,body.length);exchange.getResponseBody().write(body);}
            finally{exchange.close();}
        });
        try(var database=SecurityDatabase.fromEnvironment();var revocationDatabase=SecurityDatabase.fromEnvironment()){
            var authentication=new AuthenticationService(database);
            try{
                authentication.provision(subject,subject,"synthetic-password",tenant,"employee");
                var actor=authentication.login(subject,"synthetic-password",tenant).actor().ref();
                var authorization=new AuthorizationService(database);
                var settings=new RuntimeSettings();settings.setModelConcurrency(1);settings.setQueueTimeoutMs(20000);
                server.start();
                var streamer=new DashScopeAgentStreamer(new ObjectMapper(),"synthetic-token",
                        "http://127.0.0.1:"+server.getAddress().getPort(),"synthetic-model",false,0);
                try(var runtime=new ExecutionRuntime(settings)){
                    var occupier=Task.create("capacity-occupier");assertTrue(TaskLifecycle.start(occupier,"synthetic").applied());
                    var holding=executor.submit(()->runtime.modelCall(occupier,()->{
                        occupied.countDown();
                        try{if(!release.await(15,TimeUnit.SECONDS))throw new IllegalStateException("occupier release missing");}
                        catch(InterruptedException stopped){Thread.currentThread().interrupt();throw new IllegalStateException(stopped);}
                        return "released";
                    }));
                    assertTrue(occupied.await(5,TimeUnit.SECONDS));
                    var run=new WorkflowRun("queued-model",report->{});
                    var boundary=new ActorBoundary(authorization,actor,List.of(new AuthorizationService.Permission("agent.execute",ResourceRef.tenant())),run.id);
                    var entry=new RunRegistry(settings).register(run,new ExecutionControl(System.currentTimeMillis(),Duration.ofSeconds(20),System::nanoTime),
                            System.nanoTime(),boundary,new TrustedRunContext(actor,run.id,new PrivateRunEvents()));
                    var queued=Task.create("revoked-queued-call");assertTrue(TaskLifecycle.start(queued,"synthetic").applied());runtime.bind(queued,entry);
                    var waiting=executor.submit(()->runtime.modelCall(queued,()->{
                        supplierCalls.incrementAndGet();
                        return streamer.stream("system",List.of(),new ToolCallback[0],(kind,value)->deltas.incrementAndGet(),()->false,boundary);
                    }));
                    long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
                    while(audits(database,run.id,true)<2&&System.nanoTime()<until)Thread.sleep(10);
                    long queuedChecks=audits(database,run.id,true);
                    assertTrue(queuedChecks>=2,"Second PG DEQUEUE check proves at least one actual permit-acquisition timeout");
                    assertFalse(holding.isDone());assertFalse(waiting.isDone());assertEquals(0,supplierCalls.get());assertEquals(0,requests.get());
                    new AuthorizationService(revocationDatabase).setMembershipActive(actor,false);
                    var failed=assertThrows(ExecutionException.class,()->waiting.get(5,TimeUnit.SECONDS));
                    assertInstanceOf(SecurityFailure.class,failed.getCause());
                    assertTrue(audits(database,run.id,false)>0,"PG must audit denial while the actual model permit is still occupied");
                    assertFalse(holding.isDone());assertEquals(0,supplierCalls.get());assertEquals(0,requests.get());assertEquals(0,deltas.get());
                    int blockedHttp=requests.get();
                    assertEquals(0,queued.snapshot().modelCalls());assertTrue(entry.trustedContext.events().snapshot().isEmpty());
                    release.countDown();assertEquals("released",holding.get(5,TimeUnit.SECONDS));
                    new AuthorizationService(revocationDatabase).setMembershipActive(actor,true);
                    var control=Task.create("restored-positive-control");assertTrue(TaskLifecycle.start(control,"synthetic").applied());runtime.bind(control,entry);
                    var response=runtime.modelCall(control,()->streamer.stream("system",List.of(),new ToolCallback[0],(kind,value)->{},()->false,boundary));
                    assertEquals("safe",response.getResult().getOutput().getText());assertEquals(1,requests.get(),"Restored actor must reach the actual receiver exactly once");
                    assertEquals(0,runtime.metrics().get("actualModelCalls"));
                    System.out.println("QUEUED_MODEL_REVOCATION_VERIFIED queuedChecks="+queuedChecks+" blockedSupplier="+supplierCalls.get()+
                            " blockedHttp="+blockedHttp+" blockedDeltas="+deltas.get()+" restoredHttp="+requests.get()+
                            " modelLeasesAfter="+runtime.metrics().get("actualModelCalls"));
                }
            }finally{
                release.countDown();executor.shutdownNow();assertTrue(executor.awaitTermination(5,TimeUnit.SECONDS));server.stop(0);
                database.tx(connection->{
                    for(String sql:List.of("DELETE FROM authorization_audit WHERE subject_id=?","DELETE FROM subject WHERE subject_id=?"))
                        try(var statement=SecurityDatabase.statement(connection,sql,subject)){statement.executeUpdate();}
                    try(var statement=SecurityDatabase.statement(connection,"DELETE FROM tenant WHERE tenant_id=?",tenant)){statement.executeUpdate();}
                    return null;
                });
            }
        }finally{release.countDown();executor.shutdownNow();server.stop(0);}
    }
    private static long audits(SecurityDatabase db,String run,boolean allowed){
        return db.tx(connection->{try(var statement=SecurityDatabase.statement(connection,
                "SELECT count(*) FROM authorization_audit WHERE run_id=? AND phase='DEQUEUE' AND allowed=?",run,allowed);var rows=statement.executeQuery()){
            rows.next();return rows.getLong(1);
        }});
    }
}
