package com.zxl.lesson10;

import io.temporal.client.*;
import io.temporal.failure.ApplicationFailure;
import io.temporal.testing.TestWorkflowEnvironment;
import org.junit.jupiter.api.*;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class TicketWorkflowTest {
    TestWorkflowEnvironment env;
    final AtomicInteger drafts = new AtomicInteger();
    final AtomicInteger writes = new AtomicInteger();
    boolean loseResponse;
    boolean permanent;
    boolean alwaysTransient;
    TicketWorkflow flow;
    @BeforeEach void start() {
        env = TestWorkflowEnvironment.newInstance();
        var worker = env.newWorker("lesson10-test");
        worker.registerWorkflowImplementationTypes(TicketWorkflowImpl.class);
        worker.registerActivitiesImplementations(new TicketActivities() {
            public Draft draft(Request r) { drafts.incrementAndGet(); return new Draft(r.operationId(), r.title(), r.description(), 1); }
            public Receipt create(Draft d, long deadline) {
                int n = writes.incrementAndGet();
                if(permanent) throw ApplicationFailure.newNonRetryableFailure("conflicting operation", "OPERATION_CONFLICT");
                if(alwaysTransient || (loseResponse && n == 1)) throw ApplicationFailure.newFailure("commit acknowledged late", "TRANSIENT");
                return new Receipt(d.operationId(), "ticket-1", n > 1);
            }
        },new ControlledDraftReviewActivities());
        env.start();
        flow = env.getWorkflowClient().newWorkflowStub(TicketWorkflow.class, WorkflowOptions.newBuilder()
            .setWorkflowId("lesson10-operation-1").setTaskQueue("lesson10-test").build());
    }
    @AfterEach void close() { env.close(); }
    void begin(long remaining) {
        WorkflowClient.start(flow::run, new Request("operation-1", "VPN access", "controlled draft", env.currentTimeMillis()+remaining, 1));
    }
    void awaitWaiting() {
        for(int n=0;n<100;n++) {
            if("WAITING_CONFIRMATION".equals(flow.status().state())) return;
            try { Thread.sleep(10); } catch (InterruptedException e) { throw new RuntimeException(e); }
        }
        fail("workflow did not reach confirmation");
    }
    Outcome result() { return WorkflowStub.fromTyped(flow).getResult(Outcome.class); }
    @Test void confirmationCreatesOnceAndDuplicateSignalsAreHarmless() {
        begin(60_000); awaitWaiting(); flow.confirm("operation-1"); flow.confirm("operation-1");
        assertEquals("SUCCEEDED", result().state()); assertEquals(1,drafts.get()); assertEquals(1,writes.get());
    }
    @Test void wrongOperationDoesNotConfirmAndAbsoluteDeadlineExpires() {
        begin(10_000); awaitWaiting(); flow.confirm("another-operation"); env.sleep(Duration.ofSeconds(11));
        assertEquals("EXPIRED",result().state()); assertEquals(0,writes.get());
    }
    @Test void alreadyExpiredInputNeverCallsActivities() {
        begin(-1); assertEquals("EXPIRED",result().state()); assertEquals(0,drafts.get()); assertEquals(0,writes.get());
    }
    @Test void lateConfirmationCannotCreateTicket() {
        begin(10_000); awaitWaiting(); env.sleep(Duration.ofSeconds(11));
        // Closed executions may accept/ignore the signal or report NOT_FOUND, depending on the service.
        try { flow.confirm("operation-1"); } catch(WorkflowNotFoundException closed) { /* no workflow can resume */ }
        assertEquals("EXPIRED",result().state()); assertEquals(0,writes.get());
    }
    @Test void cancellationWhileWaitingPreventsWrites() {
        begin(60_000); awaitWaiting(); WorkflowStub.fromTyped(flow).cancel();
        assertThrows(WorkflowFailedException.class, this::result); assertEquals(0,writes.get());
    }
    @Test void responseLossRetriesSameOperation() {
        loseResponse=true; begin(60_000); awaitWaiting(); flow.confirm("operation-1");
        assertEquals("SUCCEEDED",result().state()); assertEquals(2,writes.get()); assertEquals(1,drafts.get());
    }
    @Test void permanentFailureIsNotRetried() {
        permanent=true; begin(60_000); awaitWaiting(); flow.confirm("operation-1");
        assertEquals("FAILED",result().state()); assertEquals(1,writes.get());
    }
    @Test void duplicateStartIsRejected() {
        begin(60_000); awaitWaiting();
        TicketWorkflow duplicate=env.getWorkflowClient().newWorkflowStub(TicketWorkflow.class,
            WorkflowOptions.newBuilder().setWorkflowId("lesson10-operation-1").setTaskQueue("lesson10-test").build());
        assertThrows(WorkflowExecutionAlreadyStarted.class, () -> WorkflowClient.start(duplicate::run,
            new Request("operation-1","VPN access","controlled draft",env.currentTimeMillis()+60_000,1)));
        WorkflowStub.fromTyped(flow).cancel();
    }
    @Test void transientRetriesAreBoundedToThreeAttempts() {
        alwaysTransient=true; begin(60_000); awaitWaiting(); flow.confirm("operation-1");
        assertEquals("FAILED",result().state()); assertEquals(3,writes.get());
    }
    @Test void newDraftReviewRejectsBlankDescriptionBeforeConfirmationOrWrite() {
        WorkflowClient.start(flow::run,new Request("operation-1","Example","",env.currentTimeMillis()+60_000,1));
        Outcome outcome=result();
        assertEquals("FAILED",outcome.state()); assertEquals("INVALID_TICKET",outcome.errorCode());
        assertEquals(1,drafts.get()); assertEquals(0,writes.get());
    }
    @Test void completedHistoryReplaysWithoutExecutingActivities() throws Exception {
        begin(60_000); awaitWaiting(); flow.confirm("operation-1"); assertEquals("SUCCEEDED",result().state());
        var history=env.getWorkflowClient().fetchHistory("lesson10-operation-1");
        java.nio.file.Files.writeString(java.nio.file.Path.of("target/lesson10-v1-history.json"),history.toJson(true));
        io.temporal.testing.WorkflowReplayer.replayWorkflowExecution(history,TicketWorkflowImpl.class);
        assertEquals(1,drafts.get()); assertEquals(1,writes.get());
    }
}
