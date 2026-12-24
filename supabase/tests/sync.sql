-- What one person may not do to another, and what happens when two tablets clash.
\set ON_ERROR_STOP on
insert into auth.users values ('00000000-0000-0000-0000-00000000000a'), ('00000000-0000-0000-0000-00000000000b');
insert into storage.objects (bucket_id, name) values ('files', '00000000-0000-0000-0000-00000000000a/pictures/x.jpg');

create function pg_temp.row(rev int, born int, dead int, data jsonb) returns jsonb language sql as
  $$ select jsonb_build_array(jsonb_build_object('tbl', 'docs', 'id', 'd', 'rev', rev, 'born', born, 'dead', dead, 'data', data, 'at', '{}'::jsonb)) $$;
create function pg_temp.is(what text, got anyelement, wanted anyelement) returns void language plpgsql as
  $$ begin if got is distinct from wanted then raise exception '%: got %, wanted %', what, got, wanted; end if; end $$;

set role authenticated;
select set_config('request.jwt.sub', '00000000-0000-0000-0000-00000000000a', false);
select pg_temp.is('first push', sync_push(pg_temp.row(0, 5, 0, '{"name":"A","mood":"x"}')), '{"before":0,"head":1,"taken":[1]}'::jsonb);
select pg_temp.is('out of date', sync_push(pg_temp.row(0, 5, 0, '{"name":"B"}')), '{"before":1,"head":1,"taken":[null]}'::jsonb);
select pg_temp.is('up to date', sync_push(pg_temp.row(1, 5, 0, '{"name":"C"}')), '{"before":1,"head":2,"taken":[2]}'::jsonb);
select pg_temp.is('unknown columns stay', sync_pull(0) -> 0 -> 'data', '{"name":"C","mood":"x"}'::jsonb);
select pg_temp.is('own file', (select count(*) from storage.objects), 1::bigint);

select set_config('request.jwt.sub', '00000000-0000-0000-0000-00000000000b', false);
select pg_temp.is('nobody else''s rows', sync_pull(0), '[]'::jsonb);
select pg_temp.is('nobody else''s table', (select count(*) from sync_rows), 0::bigint);
select pg_temp.is('nobody else''s files', (select count(*) from storage.objects), 0::bigint);
select pg_temp.is('the same id is theirs too', sync_push(pg_temp.row(0, 5, 0, '{"name":"Mine"}')) -> 'taken', '[1]'::jsonb);
do $$ begin
  insert into sync_rows values ('00000000-0000-0000-0000-00000000000a', 'docs', 'z', 99, 1, 0, '{}', '{}');
  raise exception 'wrote into another account';
exception when insufficient_privilege then null; end $$;
do $$ begin
  insert into storage.objects (bucket_id, name) values ('files', '00000000-0000-0000-0000-00000000000a/pictures/y.jpg');
  raise exception 'wrote into another folder';
exception when insufficient_privilege then null; end $$;

select set_config('request.jwt.sub', '00000000-0000-0000-0000-00000000000a', false);
select pg_temp.is('deleting', sync_push(pg_temp.row(2, 5, 9, '{}')) -> 'taken', '[3]'::jsonb);
select pg_temp.is('deleted rows hold nothing', sync_pull(2) -> 0 -> 'data', '{}'::jsonb);

set role anon;
do $$ begin perform sync_pull(0); raise exception 'read while signed out'; exception when insufficient_privilege then null; end $$;
do $$ begin perform sync_push('[]'); raise exception 'wrote while signed out'; exception when insufficient_privilege then null; end $$;

reset role;
delete from auth.users where id = '00000000-0000-0000-0000-00000000000a';
select pg_temp.is('the account takes its rows along', (select count(*) from sync_rows), 1::bigint);
select pg_temp.is('and its head', (select count(*) from sync_heads), 1::bigint);
\echo All good
