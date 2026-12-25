#!/bin/sh
# Tests the functions of sync and shared boards on a local Postgres, then the app's own code against them.
# Needs psql, node with the pg package, and DATABASE_URL naming a database that may be wiped.
set -e
cd "$(dirname "$0")/../.."
q() { psql -q -v ON_ERROR_STOP=1 "$DATABASE_URL" "$@"; }
q -c 'drop schema if exists auth, storage, public cascade; create schema public'
q -f supabase/tests/stand-in.sql
for migration in supabase/migrations/*.sql; do q -f "$migration"; done
q -o /dev/null -f supabase/tests/sync.sql
q -o /dev/null -f supabase/tests/boards.sql
node supabase/tests/server.mjs & server=$!
trap 'kill $server' EXIT
sleep 1
SYNC_URL=http://127.0.0.1:8099 ./gradlew testDebugUnitTest --tests '*SyncTest*' --tests '*BoardTest*' --rerun
