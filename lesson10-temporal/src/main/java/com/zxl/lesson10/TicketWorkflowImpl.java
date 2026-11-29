package com.zxl.lesson10;

import io.temporal.activity.ActivityOptions;
import io.temporal.common.RetryOptions;
import io.temporal.failure.*;
import io.temporal.workflow.Workflow;
import java.time.Duration;

/** Only deterministic workflow operations belong here; JDBC and clocks stay inside Activities. */
public class TicketWorkflowImpl implements TicketWorkflow {
    // Stable history change ID. Unmarked histories must keep the original command sequence.
    static final String DRAFT_REVIEW_CHANGE="lesson10-draft-review";
    private String state="STARTING";
    private Request request;
    private Draft draft;
    private boolean confirmed;
    private ActivityOptions options(long remaining) {
        return ActivityOptions.newBuilder().setStartToCloseTimeout(Duration.ofSeconds(5))
            .setScheduleToCloseTimeout(Duration.ofMillis(Math.max(1,Math.min(30_000,remaining))))
            .setRetryOptions(RetryOptions.newBuilder().setInitialInterval(Duration.ofSeconds(1))
                .setBackoffCoefficient(2).setMaximumInterval(Duration.ofSeconds(4)).setMaximumAttempts(3)
                .setDoNotRetry("OPERATION_CONFLICT","INVALID_TICKET","DEADLINE_EXCEEDED").build()).build();
    }
    private long remaining() { return request.deadlineAt()-Workflow.currentTimeMillis(); }
    private Outcome finish(String next, String ticketId, String error) {
        state=next; return new Outcome(next,request.operationId(),ticketId,error);
    }
    public Outcome run(Request input) {
        request=input;
        if(remaining()<=0) return finish("EXPIRED",null,"DEADLINE_EXCEEDED");
        try {
            state="DRAFTING";
            draft=Workflow.newActivityStub(TicketActivities.class,options(remaining())).draft(input);
            int reviewVersion=Workflow.getVersion(DRAFT_REVIEW_CHANGE,Workflow.DEFAULT_VERSION,1);
            if(reviewVersion>=1) {
                if(remaining()<=0) return finish("EXPIRED",null,"DEADLINE_EXCEEDED");
                state="REVIEWING";
                Workflow.newActivityStub(DraftReviewActivities.class,options(remaining())).reviewDraft(draft);
            }
            state="WAITING_CONFIRMATION";
            if(remaining()<=0 || !Workflow.await(Duration.ofMillis(Math.max(1,remaining())),()->confirmed))
                return finish("EXPIRED",null,"DEADLINE_EXCEEDED");
            if(remaining()<=0) return finish("EXPIRED",null,"DEADLINE_EXCEEDED");
            // Cancellation prevents scheduling a future write. An already committed Activity is not rolled back.
            io.temporal.workflow.CancellationScope.throwCanceled();
            state="CREATING";
            Receipt receipt=Workflow.newActivityStub(TicketActivities.class,options(remaining())).create(draft,input.deadlineAt());
            return finish("SUCCEEDED",receipt.ticketId(),null);
        } catch(CanceledFailure cancelled) { state="CANCELLED"; throw cancelled; }
        catch(ActivityFailure failure) {
            String type=failure.getCause() instanceof ApplicationFailure a ? a.getType() : "ACTIVITY_FAILED";
            return finish(remaining()<=0 || "DEADLINE_EXCEEDED".equals(type)?"EXPIRED":"FAILED",null,type);
        }
    }
    public void confirm(String operationId) {
        if(request!=null && "WAITING_CONFIRMATION".equals(state) && remaining()>0 && request.operationId().equals(operationId)) confirmed=true;
    }
    public Snapshot status() { return new Snapshot(state,draft,request==null?0:request.deadlineAt()); }
}
