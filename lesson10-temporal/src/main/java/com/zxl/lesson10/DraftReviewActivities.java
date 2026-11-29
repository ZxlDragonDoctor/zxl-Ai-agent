package com.zxl.lesson10;

import io.temporal.activity.ActivityInterface;

/** A new workflow step; existing histories must not be forced to schedule it during replay. */
@ActivityInterface
public interface DraftReviewActivities {
    void reviewDraft(Draft draft);
}
