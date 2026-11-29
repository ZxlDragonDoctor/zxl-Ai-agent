package com.zxl.lesson10;
import io.temporal.workflow.*;
@WorkflowInterface
public interface TicketWorkflow {
    @WorkflowMethod Outcome run(Request request);
    @SignalMethod void confirm(String operationId);
    @QueryMethod Snapshot status();
}
