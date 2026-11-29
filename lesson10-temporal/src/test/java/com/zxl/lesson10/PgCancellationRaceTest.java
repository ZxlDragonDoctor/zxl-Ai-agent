package com.zxl.lesson10;

import io.temporal.activity.ActivityCancellationType;
import io.temporal.activity.ActivityOptions;
import io.temporal.client.*;
import io.temporal.failure.ApplicationFailure;
import io.temporal.failure.CanceledFailure;
import io.temporal.testing.TestWorkflowEnvironment;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;

/** Real PG commit races; local write guard is a fixture, not provider cancellation or transaction compensation. */
@EnabledIfEnvironmentVariable(named="LESSON10_PG_URL",matches="jdbc:postgresql:.*")
class PgCancellationRaceTest {
    @Test void cancellationAfterPgCommitPreservesReceiptEvenBeforeActivityReturns() throws Exception {
        assertDefaultTryCancel();
        var store=store();store.migrate();String operation="cancel-committed-"+UUID.randomUUID();
        var draft=new Draft(operation,"Committed cancellation","Commit precedes activity acknowledgement",1);
        var committed=new CountDownLatch(1);var release=new CountDownLatch(1);var returned=new CountDownLatch(1);
        var receipt=new AtomicReference<Receipt>();var attempts=new AtomicInteger();
        try(var env=TestWorkflowEnvironment.newInstance()) {
            var worker=env.newWorker("lesson10-cancel-committed");
            worker.registerWorkflowImplementationTypes(TicketWorkflowImpl.class);
            worker.registerActivitiesImplementations(new ControlledDraftReviewActivities());
            worker.registerActivitiesImplementations(new TicketActivities(){
                public Draft draft(Request r){return new Draft(r.operationId(),r.title(),r.description(),r.version());}
                public Receipt create(Draft d,long deadline){
                    attempts.incrementAndGet();
                    try {
                        receipt.set(store.create(d,deadline)); // Returns only after the actual PG commit.
                        committed.countDown();awaitRelease(release);
                        return receipt.get();
                    } finally { returned.countDown(); }
                }
            });
            env.start();var flow=start(env,"lesson10-cancel-committed",operation,draft);
            try {
                awaitWaiting(flow);flow.confirm(operation);assertTrue(committed.await(5,TimeUnit.SECONDS));
                assertNotNull(receipt.get());assertEquals(1,store.ticketCount(operation));assertEquals(1,returned.getCount());
                var stub=WorkflowStub.fromTyped(flow);stub.cancel();assertCancelled(stub);
                assertEquals(1,returned.getCount(),"TRY_CANCEL must not imply the blocked Activity has returned");
                assertEquals(1,store.ticketCount(operation),"workflow cancellation cannot roll back a committed ticket");
                var replay=store.create(draft,0); // Original receipt remains readable even after its business deadline.
                assertTrue(replay.replayed());assertEquals(receipt.get().ticketId(),replay.ticketId());
                release.countDown();assertTrue(returned.await(5,TimeUnit.SECONDS));
                assertEquals(1,attempts.get());assertEquals(1,store.ticketCount(operation));
                assertEquals(replay.ticketId(),store.create(draft,0).ticketId());
            } finally { release.countDown();if(committed.getCount()==0)assertTrue(returned.await(5,TimeUnit.SECONDS)); }
        } finally { release.countDown();PgTestSupport.clean(operation); }
    }

    @Test void explicitFixtureGuardAtPrewriteControlPointPreventsPgWriteAfterCancellation() throws Exception {
        assertDefaultTryCancel();
        var store=store();store.migrate();String operation="cancel-before-write-"+UUID.randomUUID();
        var draft=new Draft(operation,"Prewrite cancellation","Fixture-owned permission to begin store transaction",1);
        var prewrite=new CountDownLatch(1);var release=new CountDownLatch(1);var returned=new CountDownLatch(1);
        var writeAllowed=new AtomicBoolean(true);var actualStoreCalls=new AtomicInteger();
        try(var env=TestWorkflowEnvironment.newInstance()) {
            var worker=env.newWorker("lesson10-cancel-before");worker.registerWorkflowImplementationTypes(TicketWorkflowImpl.class);
            worker.registerActivitiesImplementations(new ControlledDraftReviewActivities());
            worker.registerActivitiesImplementations(new TicketActivities(){
                public Draft draft(Request r){return new Draft(r.operationId(),r.title(),r.description(),r.version());}
                public Receipt create(Draft d,long deadline){
                    prewrite.countDown();
                    try {
                        awaitRelease(release);
                        // This is deliberately a test-owned control point. TRY_CANCEL alone does not stop arbitrary I/O.
                        if(!writeAllowed.get())throw ApplicationFailure.newNonRetryableFailure("Fixture prewrite guard closed","FIXTURE_WRITE_GUARD_CLOSED");
                        actualStoreCalls.incrementAndGet();return store.create(d,deadline);
                    } finally { returned.countDown(); }
                }
            });
            env.start();var flow=start(env,"lesson10-cancel-before",operation,draft);
            try {
                awaitWaiting(flow);flow.confirm(operation);assertTrue(prewrite.await(5,TimeUnit.SECONDS));
                var stub=WorkflowStub.fromTyped(flow);stub.cancel();assertCancelled(stub);
                writeAllowed.set(false);release.countDown();assertTrue(returned.await(5,TimeUnit.SECONDS));
                assertEquals(0,actualStoreCalls.get());assertEquals(0,store.ticketCount(operation));assertEquals(0,operationCount(operation));
            } finally { writeAllowed.set(false);release.countDown();if(prewrite.getCount()==0)assertTrue(returned.await(5,TimeUnit.SECONDS)); }
        } finally { release.countDown();PgTestSupport.clean(operation); }
    }

    private static void assertDefaultTryCancel(){
        // Verified against the pinned SDK: an unspecified cancellation policy is normalized to TRY_CANCEL.
        assertEquals(ActivityCancellationType.TRY_CANCEL,ActivityOptions.newBuilder().setStartToCloseTimeout(Duration.ofSeconds(5)).validateAndBuildWithDefaults().getCancellationType());
    }
    private static PgTicketStore store(){return new PgTicketStore(System.getenv("LESSON10_PG_URL"),System.getenv("LESSON10_PG_USER"),System.getenv("LESSON10_PG_PASSWORD"));}
    private static TicketWorkflow start(TestWorkflowEnvironment env,String queue,String operation,Draft draft){
        var flow=env.getWorkflowClient().newWorkflowStub(TicketWorkflow.class,WorkflowOptions.newBuilder().setWorkflowId(operation).setTaskQueue(queue).build());
        WorkflowClient.start(flow::run,new Request(operation,draft.title(),draft.description(),env.currentTimeMillis()+60_000,1));return flow;
    }
    private static void awaitWaiting(TicketWorkflow flow)throws Exception{
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
        while(System.nanoTime()<end){if(flow.status().state().equals("WAITING_CONFIRMATION"))return;Thread.sleep(10);}fail("workflow did not reach confirmation");
    }
    private static void assertCancelled(WorkflowStub stub){
        var error=assertThrows(ExecutionException.class,()->stub.getResultAsync(Outcome.class).get(3,TimeUnit.SECONDS));
        var workflow=assertInstanceOf(WorkflowFailedException.class,error.getCause());assertInstanceOf(CanceledFailure.class,workflow.getCause());
    }
    private static void awaitRelease(CountDownLatch release){
        try {if(!release.await(10,TimeUnit.SECONDS))throw new AssertionError("fixture release timeout");}
        catch(InterruptedException e){Thread.currentThread().interrupt();throw new AssertionError("fixture interrupted before explicit release",e);}
    }
    private static long operationCount(String operation)throws Exception{
        try(var c=java.sql.DriverManager.getConnection(System.getenv("LESSON10_PG_URL"),System.getenv("LESSON10_PG_USER"),System.getenv("LESSON10_PG_PASSWORD"));var s=c.prepareStatement("SELECT count(*) FROM lesson10_demo.operation WHERE scope='lesson10-demo' AND operation_id=?")){
            s.setString(1,operation);try(var r=s.executeQuery()){r.next();return r.getLong(1);}
        }
    }
}
