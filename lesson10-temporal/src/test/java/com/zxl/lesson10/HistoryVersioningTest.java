package com.zxl.lesson10;

import io.temporal.activity.ActivityOptions;
import io.temporal.client.*;
import io.temporal.common.WorkflowExecutionHistory;
import io.temporal.testing.*;
import io.temporal.workflow.Workflow;
import org.junit.jupiter.api.Test;
import java.time.Duration;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;

class HistoryVersioningTest {
    static final String FIXTURE="history/ticket-workflow-v1.json";

    @Test void fixedFixtureIsUnmodifiedPreVersionHistory() throws Exception {
        byte[] bytes;
        try(var input=getClass().getClassLoader().getResourceAsStream(FIXTURE)) {
            assertNotNull(input); bytes=input.readAllBytes();
        }
        assertEquals("c233f00b8fb3f5903fba19d8562beb0e2c153404dc9ca0ae910249e360cc7fdb",
            java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes)));
        var history=WorkflowExecutionHistory.fromJson(new String(bytes,java.nio.charset.StandardCharsets.UTF_8));
        assertFalse(history.getEvents().stream().anyMatch(e->e.hasMarkerRecordedEventAttributes()
            && "Version".equals(e.getMarkerRecordedEventAttributes().getMarkerName())));
        assertFalse(history.getEvents().stream().anyMatch(e->e.hasActivityTaskScheduledEventAttributes()
            && "ReviewDraft".equals(e.getActivityTaskScheduledEventAttributes().getActivityType().getName())));
    }

    @Test void unversionedActivityInsertionCannotReplayFixedV1() throws Exception {
        Exception error=assertThrows(Exception.class,()->WorkflowReplayer.replayWorkflowExecutionFromResource(FIXTURE,UnversionedInsertion.class));
        // The embedded service serializes the replay error through gRPC, so its remote type is in the message.
        String message=error.toString();
        assertTrue(message.contains("io.temporal.worker.NonDeterministicException"),message);
        assertTrue(message.contains("TMPRL1100") && message.contains("activityType"),message);
    }

    @Test void fixedV1HistoryRemainsReplayable() throws Exception {
        WorkflowReplayer.replayWorkflowExecutionFromResource(FIXTURE,TicketWorkflowImpl.class);
    }

    @Test void newExecutionSchedulesReviewAndKeepsBusinessOperationId() throws Exception {
        AtomicInteger reviews=new AtomicInteger(); AtomicReference<String> operationWritten=new AtomicReference<>();
        AtomicLong deadlineWritten=new AtomicLong();
        try(var env=TestWorkflowEnvironment.newInstance()) {
            var worker=env.newWorker("lesson10-version-test");
            worker.registerWorkflowImplementationTypes(TicketWorkflowImpl.class);
            worker.registerActivitiesImplementations(new TicketActivities() {
                public Draft draft(Request r) { return new Draft(r.operationId(),r.title(),r.description(),r.version()); }
                public Receipt create(Draft d,long deadline) { operationWritten.set(d.operationId()); deadlineWritten.set(deadline); return new Receipt(d.operationId(),"version-test-ticket",false); }
            },new DraftReviewActivities() {
                public void reviewDraft(Draft d) { reviews.incrementAndGet(); assertEquals("same-business-operation",d.operationId()); }
            });
            env.start();
            var workflow=env.getWorkflowClient().newWorkflowStub(TicketWorkflow.class,WorkflowOptions.newBuilder()
                .setWorkflowId("lesson10-new-version").setTaskQueue("lesson10-version-test").build());
            long originalDeadline=env.currentTimeMillis()+60_000;
            WorkflowClient.start(workflow::run,new Request("same-business-operation","Example","Versioned draft",originalDeadline,1));
            for(int n=0;n<100 && !"WAITING_CONFIRMATION".equals(workflow.status().state());n++) Thread.sleep(10);
            assertEquals("WAITING_CONFIRMATION",workflow.status().state());
            assertEquals(originalDeadline,workflow.status().deadlineAt());
            workflow.confirm("same-business-operation");
            Outcome result=WorkflowStub.fromTyped(workflow).getResult(Outcome.class);
            assertEquals("SUCCEEDED",result.state());
            assertEquals("same-business-operation",result.operationId());
            assertEquals("same-business-operation",operationWritten.get());
            assertEquals(originalDeadline,deadlineWritten.get(),"a new workflow step must not renew the business deadline");
            assertEquals(1,reviews.get(),"new executions must call the new Activity");
            WorkflowExecutionHistory history=env.getWorkflowClient().fetchHistory("lesson10-new-version");
            assertEquals(1,history.getEvents().stream().filter(e->e.hasActivityTaskScheduledEventAttributes()
                && "ReviewDraft".equals(e.getActivityTaskScheduledEventAttributes().getActivityType().getName())).count());
            var marker=history.getEvents().stream().filter(e->e.hasMarkerRecordedEventAttributes()
                && "Version".equals(e.getMarkerRecordedEventAttributes().getMarkerName()))
                .findFirst().orElseThrow().getMarkerRecordedEventAttributes();
            var converter=io.temporal.common.converter.DefaultDataConverter.STANDARD_INSTANCE;
            assertEquals("lesson10-draft-review",converter.fromPayloads(0,java.util.Optional.of(marker.getDetailsOrThrow("changeId")),String.class,String.class));
            assertEquals(1,converter.fromPayloads(0,java.util.Optional.of(marker.getDetailsOrThrow("version")),Integer.class,Integer.class));
            WorkflowReplayer.replayWorkflowExecution(history,TicketWorkflowImpl.class);
            assertEquals(1,reviews.get(),"replay must not execute an external Activity again");
        }
    }

    /** Intentionally unsafe mutation, registered only by the negative replay test. */
    public static class UnversionedInsertion implements TicketWorkflow {
        final TicketWorkflowImpl delegate=new TicketWorkflowImpl();
        public Outcome run(Request r) {
            Workflow.newActivityStub(DraftReviewActivities.class,ActivityOptions.newBuilder()
                .setStartToCloseTimeout(Duration.ofSeconds(5)).build())
                .reviewDraft(new Draft(r.operationId(),r.title(),r.description(),r.version()));
            return delegate.run(r);
        }
        public void confirm(String operation) { delegate.confirm(operation); }
        public Snapshot status() { return delegate.status(); }
    }
}
