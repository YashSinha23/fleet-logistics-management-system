#!/usr/bin/env bash

psql -v ON_ERROR_STOP=1 \
  --username "$POSTGRES_USER" \
  --dbname "$POSTGRES_DB" \
  --set=auth_password="$AUTH_DB_PASSWORD" \
  --set=order_password="$ORDER_DB_PASSWORD" \
  --set=fleet_password="$FLEET_DB_PASSWORD" \
  --set=tracking_password="$TRACKING_DB_PASSWORD" <<'SQL'
CREATE ROLE auth_app LOGIN PASSWORD :'auth_password';
CREATE ROLE order_app LOGIN PASSWORD :'order_password';
CREATE ROLE fleet_app LOGIN PASSWORD :'fleet_password';
CREATE ROLE tracking_app LOGIN PASSWORD :'tracking_password';

CREATE DATABASE auth_db OWNER auth_app;
CREATE DATABASE order_db OWNER order_app;
CREATE DATABASE fleet_assignment_db OWNER fleet_app;
CREATE DATABASE tracking_db OWNER tracking_app;

REVOKE CONNECT ON DATABASE auth_db FROM PUBLIC;
REVOKE CONNECT ON DATABASE order_db FROM PUBLIC;
REVOKE CONNECT ON DATABASE fleet_assignment_db FROM PUBLIC;
REVOKE CONNECT ON DATABASE tracking_db FROM PUBLIC;

GRANT CONNECT ON DATABASE auth_db TO auth_app;
GRANT CONNECT ON DATABASE order_db TO order_app;
GRANT CONNECT ON DATABASE fleet_assignment_db TO fleet_app;
GRANT CONNECT ON DATABASE tracking_db TO tracking_app;
SQL