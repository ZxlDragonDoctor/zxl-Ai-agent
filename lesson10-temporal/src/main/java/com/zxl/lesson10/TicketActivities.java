package com.zxl.lesson10;
import io.temporal.activity.ActivityInterface;
@ActivityInterface
public interface TicketActivities {
    Draft draft(Request request);
    Receipt create(Draft draft, long deadlineAt);
}
