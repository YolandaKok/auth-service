#!/bin/bash
# Creates the authz-service and Keycloak databases and owners on first start of the volume.
set -euo pipefail

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres \
  -v authz_db="$AUTHZ_DB_NAME" -v authz_user="$AUTHZ_DB_USERNAME" -v authz_pw="$AUTHZ_DB_PASSWORD" \
  -v kc_db="$KEYCLOAK_DB_NAME" -v kc_user="$KEYCLOAK_DB_USERNAME" -v kc_pw="$KEYCLOAK_DB_PASSWORD" <<'SQL'
CREATE ROLE :"authz_user" LOGIN PASSWORD :'authz_pw';
CREATE DATABASE :"authz_db" OWNER :"authz_user";
CREATE ROLE :"kc_user" LOGIN PASSWORD :'kc_pw';
CREATE DATABASE :"kc_db" OWNER :"kc_user";
SQL
