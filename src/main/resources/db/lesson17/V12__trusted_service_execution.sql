CREATE TABLE service_execution_context (
 run_id uuid PRIMARY KEY,
 actor_session_id varchar(80) NOT NULL REFERENCES auth_session ON DELETE CASCADE,
 authentication_version bigint NOT NULL,
 tenant_id varchar(150) NOT NULL,
 subject_id varchar(150) NOT NULL,
 deadline timestamptz NOT NULL,
 created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
 FOREIGN KEY(tenant_id,subject_id) REFERENCES membership ON DELETE CASCADE
);
ALTER TABLE service_call_ticket ADD COLUMN execution_run_id uuid REFERENCES service_execution_context(run_id);
