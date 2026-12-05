package com.zxl.zxlaiagent.artifact.client;

import com.zxl.zxlaiagent.security.ActorRef;
import com.zxl.zxlaiagent.security.execution.OperationBoundary;
import java.time.Duration;
import java.util.UUID;
import java.util.function.Consumer;

/** Infrastructure-only work description, constructed from a committed server admission. */
public interface ArtifactGateway {
    record Work(UUID executionId, UUID runId, UUID inputId, String inputSha256, byte[] input) {
        public Work { input = input.clone(); }
        @Override public byte[] input() { return input.clone(); }
        @Override public String toString() { return "ArtifactWork[" + executionId + "]"; }
    }
    enum Stage { QUEUED, DISPATCHED }
    record Reply(String excerpt, boolean truncated, boolean cleanupConfirmed) {
        @Override public String toString() { return "ArtifactReply[redacted]"; }
    }
    enum FailureCode { WORKER_FAILED, CANCELLED, TIMED_OUT, CLEANUP_REQUIRED }
    final class Failure extends RuntimeException {
        private final FailureCode code;
        private final boolean cleanupConfirmed;
        public Failure(FailureCode code, boolean cleanupConfirmed) {
            super("ARTIFACT_" + code.name()); this.code=code; this.cleanupConfirmed=cleanupConfirmed;
        }
        public FailureCode code() { return code; }
        public boolean cleanupConfirmed() { return cleanupConfirmed; }
    }
    Reply execute(ActorRef actor, Work work, Duration budget, OperationBoundary local,
                  Consumer<Stage> stages);
}
