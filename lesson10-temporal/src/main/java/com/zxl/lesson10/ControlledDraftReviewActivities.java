package com.zxl.lesson10;

import io.temporal.failure.ApplicationFailure;

/** New-execution demo policy; does not mutate the draft or grant production approval. */
public final class ControlledDraftReviewActivities implements DraftReviewActivities {
    public void reviewDraft(Draft draft) {
        if(draft.description().isBlank())
            throw ApplicationFailure.newNonRetryableFailure("A new draft requires a nonblank description","INVALID_TICKET");
    }
}
