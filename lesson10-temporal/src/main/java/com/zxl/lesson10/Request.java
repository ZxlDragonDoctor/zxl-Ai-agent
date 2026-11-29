package com.zxl.lesson10;

/** Versioned, bounded input. Deadline is absolute epoch milliseconds, never renewed by retry. */
public record Request(String operationId, String title, String description, long deadlineAt, int version) {
    public Request {
        operationId = operationId == null ? "" : operationId.strip();
        title = title == null ? "" : title.strip();
        description = description == null ? "" : description.strip();
        if (version != 1 || operationId.isEmpty() || operationId.length()>128 || title.isEmpty()
            || title.length()>200 || description.length()>10_000 || deadlineAt<0)
            throw new IllegalArgumentException("Invalid version-1 ticket request");
    }
}
