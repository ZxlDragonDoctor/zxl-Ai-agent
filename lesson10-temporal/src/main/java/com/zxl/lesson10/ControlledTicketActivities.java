package com.zxl.lesson10;

import io.temporal.failure.ApplicationFailure;

/** Controlled local demo: no paid model and no production approval authority. */
public final class ControlledTicketActivities implements TicketActivities {
    private final PgTicketStore store;
    private final boolean loseFirstCommittedResponse;
    private final java.util.function.Consumer<Receipt> afterCommit;
    public ControlledTicketActivities(PgTicketStore store,boolean loseFirstCommittedResponse) {
        this(store,loseFirstCommittedResponse,receipt -> {});
    }
    public ControlledTicketActivities(PgTicketStore store,boolean loseFirstCommittedResponse,java.util.function.Consumer<Receipt> afterCommit) {
        this.store=java.util.Objects.requireNonNull(store); this.loseFirstCommittedResponse=loseFirstCommittedResponse;
        this.afterCommit=java.util.Objects.requireNonNull(afterCommit);
    }
    public Draft draft(Request request) { return new Draft(request.operationId(),request.title(),request.description(),request.version()); }
    public Receipt create(Draft draft,long deadlineAt) {
        Receipt receipt=store.create(draft,deadlineAt);
        if(!receipt.replayed())afterCommit.accept(receipt);
        // Fail AFTER the transaction. Retried Activities use the same operationId, even in a new Worker.
        if(loseFirstCommittedResponse && !receipt.replayed())
            throw ApplicationFailure.newFailure("Injected lost response after committed business write","RESPONSE_LOST");
        return receipt;
    }
}
