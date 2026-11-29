CREATE SCHEMA IF NOT EXISTS lesson10_demo;
CREATE TABLE IF NOT EXISTS lesson10_demo.schema_version(version INTEGER PRIMARY KEY);
CREATE TABLE IF NOT EXISTS lesson10_demo.operation (
  scope VARCHAR(40) NOT NULL CHECK(scope='lesson10-demo'),
  operation_id VARCHAR(128) NOT NULL,
  fingerprint VARCHAR(64) NOT NULL,
  ticket_id VARCHAR(36),
  PRIMARY KEY(scope,operation_id)
);
CREATE TABLE IF NOT EXISTS lesson10_demo.ticket (
  ticket_id VARCHAR(36) PRIMARY KEY,
  operation_id VARCHAR(128) NOT NULL UNIQUE,
  title VARCHAR(200) NOT NULL,
  description VARCHAR(10000) NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);
INSERT INTO lesson10_demo.schema_version VALUES(1) ON CONFLICT DO NOTHING;
