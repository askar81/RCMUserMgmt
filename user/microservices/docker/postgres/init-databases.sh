#!/bin/sh
# Runs once, on an empty data volume: one database and one login per service (database-per-service).
set -e
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres <<SQL
CREATE USER identity WITH PASSWORD '${IDENTITY_DB_PASSWORD}';
CREATE DATABASE identity OWNER identity;
REVOKE ALL ON DATABASE identity FROM PUBLIC;

CREATE USER access WITH PASSWORD '${ACCESS_DB_PASSWORD}';
CREATE DATABASE access OWNER access;
REVOKE ALL ON DATABASE access FROM PUBLIC;

CREATE USER audit WITH PASSWORD '${AUDIT_DB_PASSWORD}';
CREATE DATABASE audit OWNER audit;
REVOKE ALL ON DATABASE audit FROM PUBLIC;
SQL
