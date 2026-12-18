package com.zxl.zxlaiagent.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.zxl.zxlaiagent.agent.stream.DashScopeAgentStreamer;
import com.zxl.zxlaiagent.multiagent.execution.WorkflowRun;
import com.zxl.zxlaiagent.multiagent.model.Task;
import com.zxl.zxlaiagent.multiagent.model.TaskLifecycle;
import com.zxl.zxlaiagent.multiagent.model.TaskStatus;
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

/** Actual worker executor queue plus independent PostgreSQL revocation and loopback HTTP observation. */
class QueuedWorkerRevocationPgTest {
    @Test void membershipRevokedBeforeWorkerDequeuesNeverStartsSupplierOrHttp() throws Exception {
        String subject="worker-revoke-"+UUID.randomUUID(),tenant=subject+"-tenant";
        var occupied=new CountDownLatch(1);var release=new CountDownLatch(1);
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
                var settings=new RuntimeSettings();settings.setWorkerThreads(1);settings.setWorkerQueueCapacity(1);settings.setQueueTimeoutMs(20000);
                server.start();
                var streamer=new DashScopeAgentStreamer(new ObjectMapper(),"synthetic-token",
                        "http://127.0.0.1:"+server.getAddress().getPort(),"synthetic-model",false,0);
                try(var runtime=new ExecutionRuntime(settings)){
                    try{
                        var holding=runtime.async(Task.create("worker-capacity-occupier"),()->{
                            occupied.countDown();
                            try{if(!release.await(15,TimeUnit.SECONDS))throw new IllegalStateException("occupier release missing");}
                            catch(InterruptedException stopped){Thread.currentThread().interrupt();throw new IllegalStateException(stopped);}
                            return "released";
                        });
                        assertTrue(occupied.await(5,TimeUnit.SECONDS));
                        var run=new WorkflowRun("queued-worker",report->{});
                        var boundary=new ActorBoundary(authorization,actor,List.of(new AuthorizationService.Permission("agent.execute",ResourceRef.tenant())),run.id);
                        var entry=new RunRegistry(settings).register(run,new ExecutionControl(System.currentTimeMillis(),Duration.ofSeconds(20),System::nanoTime),
                                System.nanoTime(),boundary,new TrustedRunContext(actor,run.id,new PrivateRunEvents()));
                        var queued=Task.create("revoked-worker-call");runtime.bind(queued,entry);
                        var waiting=runtime.async(queued,()->{
                            supplierCalls.incrementAndGet();assertTrue(TaskLifecycle.start(queued,"synthetic").applied());
                            return streamer.stream("system",List.of(),new ToolCallback[0],(kind,value)->deltas.incrementAndGet(),()->false,boundary);
                        });
                        assertEquals(1,runtime.metrics().get("workerThreads"));
                        assertEquals(1,runtime.metrics().get("queuedWorkers"));
                        int queuedBefore=((Number)runtime.metrics().get("queuedWorkers")).intValue();
                        assertFalse(holding.isDone());assertFalse(waiting.isDone());
                        assertEquals(0,supplierCalls.get());assertEquals(0,requests.get());
                        new AuthorizationService(revocationDatabase).setMembershipActive(actor,false);
                        assertEquals(1,runtime.metrics().get("queuedWorkers"));
                        int queuedAfterRevoke=((Number)runtime.metrics().get("queuedWorkers")).intValue();
                        assertFalse(holding.isDone());assertFalse(waiting.isDone());
                        assertEquals(0,audits(database,run.id),"The queued task has not executed its DEQUEUE authorization yet");
                        release.countDown();assertEquals("released",holding.get(5,TimeUnit.SECONDS));
                        var failed=assertThrows(ExecutionException.class,()->waiting.get(5,TimeUnit.SECONDS));
                        assertInstanceOf(SecurityFailure.class,failed.getCause());
                        assertEquals(TaskStatus.PENDING,queued.snapshot().status());
                        assertTrue(audits(database,run.id)>0,"Actual dequeue must persist the membership denial");
                        assertEquals(0,supplierCalls.get());assertEquals(0,requests.get());assertEquals(0,deltas.get());
                        assertTrue(entry.trustedContext.events().snapshot().isEmpty());
                        int blockedHttp=requests.get();
                        new AuthorizationService(revocationDatabase).setMembershipActive(actor,true);
                        var control=Task.create("restored-worker-control");runtime.bind(control,entry);
                        var response=runtime.async(control,()->{
                            assertTrue(TaskLifecycle.start(control,"synthetic").applied());
                            return streamer.stream("system",List.of(),new ToolCallback[0],(kind,value)->{},()->false,boundary);
                        }).get(5,TimeUnit.SECONDS);
                        assertEquals("safe",response.getResult().getOutput().getText());assertEquals(1,requests.get());
                        assertEquals(0,runtime.metrics().get("queuedWorkers"));
                        System.out.println("QUEUED_WORKER_REVOCATION_VERIFIED queueBefore="+queuedBefore+
                                " queueAfterRevoke="+queuedAfterRevoke+" blockedSupplier="+supplierCalls.get()+
                                " blockedHttp="+blockedHttp+" blockedDeltas="+deltas.get()+" restoredHttp="+requests.get()+
                                " queueAfter="+runtime.metrics().get("queuedWorkers"));
                    }finally{
                        release.countDown();runtime.close();assertTrue(runtime.awaitTermination(5,TimeUnit.SECONDS),"Owned worker executor must terminate");
                    }
                }
            }finally{
                release.countDown();server.stop(0);
                database.tx(connection->{
                    for(String sql:List.of("DELETE FROM authorization_audit WHERE subject_id=?","DELETE FROM subject WHERE subject_id=?"))
                        try(var statement=SecurityDatabase.statement(connection,sql,subject)){statement.executeUpdate();}
                    try(var statement=SecurityDatabase.statement(connection,"DELETE FROM tenant WHERE tenant_id=?",tenant)){statement.executeUpdate();}
                    return null;
                });
            }
        }finally{release.countDown();server.stop(0);}
    }
    private static long audits(SecurityDatabase db,String run){
        return db.tx(connection->{try(var statement=SecurityDatabase.statement(connection,
                "SELECT count(*) FROM authorization_audit WHERE run_id=? AND phase='DEQUEUE' AND allowed=false",run);var rows=statement.executeQuery()){
            rows.next();return rows.getLong(1);
        }});
    }
}
