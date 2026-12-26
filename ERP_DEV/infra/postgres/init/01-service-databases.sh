#!/bin/bash
# Runs once, on the first start of an empty volume.
# One database plus one least-privilege login per owner (Blueprint §6; ARCHITECTURE §4).
# guest_db added for guest-service (Loyalty Membership, D-120), lead_db for lead-service, pms_db for pms-service
# (2.3-M2, ADR-009).
# An existing volume does not re-run this file: create new databases by hand (DAY-ONE).
set -euo pipefail
for v in ACCESS_DB_PASSWORD GUEST_DB_PASSWORD LEAD_DB_PASSWORD PMS_DB_PASSWORD; do
  if [ -z "${!v:-}" ]; then echo "set $v in ERP_DEV/.env" >&2; exit 1; fi
done
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres \
     -v access_pw="$ACCESS_DB_PASSWORD" -v guest_pw="$GUEST_DB_PASSWORD" -v lead_pw="$LEAD_DB_PASSWORD" -v pms_pw="$PMS_DB_PASSWORD" <<'SQL'
CREATE ROLE access_svc LOGIN PASSWORD :'access_pw';
CREATE ROLE guest_svc  LOGIN PASSWORD :'guest_pw';
CREATE ROLE lead_svc   LOGIN PASSWORD :'lead_pw';
CREATE ROLE pms_svc    LOGIN PASSWORD :'pms_pw';
CREATE DATABASE access_db OWNER access_svc;
CREATE DATABASE guest_db  OWNER guest_svc;
CREATE DATABASE lead_db   OWNER lead_svc;
CREATE DATABASE pms_db    OWNER pms_svc;
REVOKE ALL ON DATABASE access_db FROM PUBLIC;
REVOKE ALL ON DATABASE guest_db  FROM PUBLIC;
REVOKE ALL ON DATABASE lead_db   FROM PUBLIC;
REVOKE ALL ON DATABASE pms_db    FROM PUBLIC;
SQL
