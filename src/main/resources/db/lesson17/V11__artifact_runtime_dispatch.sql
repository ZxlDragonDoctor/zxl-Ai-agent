-- Trusted runtime once-only dispatch ledger. UNKNOWN never permits automatic redispatch.
CREATE TABLE artifact_runtime_dispatch (
 execution_id uuid PRIMARY KEY REFERENCES controlled_artifact_execution(execution_id) ON DELETE CASCADE,
 tenant_id varchar(150) NOT NULL,
 subject_id varchar(150) NOT NULL,
 run_id uuid NOT NULL,
 input_id uuid NOT NULL,
 input_sha256 char(64) NOT NULL CHECK(input_sha256 ~ '^[0-9a-f]{64}$'),
 cleanup_status varchar(12) NOT NULL DEFAULT 'UNKNOWN' CHECK(cleanup_status IN ('UNKNOWN','CONFIRMED')),
 claimed_at timestamptz NOT NULL DEFAULT clock_timestamp(),
 cleanup_confirmed_at timestamptz,
 CHECK ((cleanup_status='UNKNOWN' AND cleanup_confirmed_at IS NULL) OR (cleanup_status='CONFIRMED' AND cleanup_confirmed_at IS NOT NULL))
);
CREATE INDEX artifact_runtime_dispatch_cleanup ON artifact_runtime_dispatch(cleanup_status,claimed_at);
