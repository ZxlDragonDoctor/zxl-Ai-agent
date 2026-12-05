CREATE TABLE controlled_artifact (
 artifact_id uuid PRIMARY KEY,
 tenant_id varchar(150) NOT NULL,
 subject_id varchar(150) NOT NULL,
 run_id uuid NOT NULL,
 purpose varchar(10) NOT NULL CHECK (purpose IN ('INPUT','OUTPUT')),
 state varchar(10) NOT NULL DEFAULT 'ACTIVE' CHECK (state IN ('ACTIVE','DELETED')),
 sha256 char(64) NOT NULL CHECK (sha256 ~ '^[0-9a-f]{64}$'),
 size_bytes integer NOT NULL CHECK (size_bytes BETWEEN 1 AND 8192),
 content bytea,
 created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
 expires_at timestamptz NOT NULL,
 resource_type varchar(80) NOT NULL DEFAULT 'artifact' CHECK(resource_type='artifact'),
 owner_resource_id varchar(150) GENERATED ALWAYS AS (artifact_id::text) STORED,
 FOREIGN KEY (tenant_id,subject_id) REFERENCES membership ON DELETE CASCADE,
 FOREIGN KEY (resource_type,owner_resource_id) REFERENCES resource_owner(resource_type,resource_id) ON DELETE CASCADE,
 UNIQUE (tenant_id,subject_id,run_id,artifact_id),
 CHECK ((state='ACTIVE' AND content IS NOT NULL AND octet_length(content)=size_bytes) OR (state='DELETED' AND content IS NULL))
);
CREATE INDEX controlled_artifact_subject ON controlled_artifact(subject_id);
CREATE INDEX controlled_artifact_tenant ON controlled_artifact(tenant_id);
CREATE TABLE controlled_artifact_execution (
 execution_id uuid PRIMARY KEY,
 tenant_id varchar(150) NOT NULL,
 subject_id varchar(150) NOT NULL,
 run_id uuid NOT NULL,
 input_id uuid NOT NULL UNIQUE,
 input_sha256 char(64) NOT NULL CHECK (input_sha256 ~ '^[0-9a-f]{64}$'),
 status varchar(12) NOT NULL DEFAULT 'RUNNING' CHECK(status IN ('RUNNING','SUCCEEDED','FAILED','CANCELLED')),
 cleanup_status varchar(12) NOT NULL DEFAULT 'UNCONFIRMED' CHECK(cleanup_status IN ('CONFIRMED','UNCONFIRMED')),
 failure_code varchar(30),
 result_id uuid UNIQUE REFERENCES controlled_artifact(artifact_id),
 created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
 FOREIGN KEY(tenant_id,subject_id,run_id,input_id) REFERENCES controlled_artifact(tenant_id,subject_id,run_id,artifact_id) ON DELETE CASCADE,
 CHECK ((status='SUCCEEDED' AND result_id IS NOT NULL AND cleanup_status='CONFIRMED' AND failure_code IS NULL) OR (status<>'SUCCEEDED' AND result_id IS NULL))
);
