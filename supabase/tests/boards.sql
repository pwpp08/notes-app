-- Who can read and change a shared board, and who cannot.
\set ON_ERROR_STOP on
insert into auth.users values ('00000000-0000-0000-0000-0000000000c1'), ('00000000-0000-0000-0000-0000000000c2'), ('00000000-0000-0000-0000-0000000000c3');
create function pg_temp.is(what text, got anyelement, wanted anyelement) returns void language plpgsql as
  $$ begin if got is distinct from wanted then raise exception '%: got %, wanted %', what, got, wanted; end if; end $$;
create function pg_temp.be(who text) returns void language sql as
  $$ select set_config('request.jwt.sub', '00000000-0000-0000-0000-0000000000' || who, false) $$;
create function pg_temp.row(id text, gone boolean, data jsonb) returns jsonb language sql as
  $$ select jsonb_build_array(jsonb_build_object('tbl', 'strokes', 'id', id, 'gone', gone, 'data', data)) $$;

set role authenticated;
select pg_temp.be('c1');
select board_start('d1', 'Maths', 'Canvas', 'Host') as made \gset
select :'made'::jsonb ->> 'id' as board, :'made'::jsonb ->> 'code' as code \gset
select pg_temp.is('a code of eight', :'code' ~ '^[A-HJ-NP-Z2-9]{8}$', true);
select pg_temp.is('starting twice finds the same board', board_start('d1', 'Maths', 'Canvas', 'Host') ->> 'code', :'code');
select pg_temp.is('first push', board_push(:'board', pg_temp.row('k', false, '{"z":1,"mood":"x"}')), '{"before":0,"head":1}'::jsonb);
select pg_temp.is('a file', board_put_file(:'board', 'a.webp', 'AAAA'), true);

select pg_temp.be('c2');
select pg_temp.is('no rows for others', board_pull(:'board', 0), null::jsonb);
select pg_temp.is('no pushing for others', board_push(:'board', pg_temp.row('x', false, '{}')), null::jsonb);
select pg_temp.is('no files for others', board_get_file(:'board', 'a.webp'), null::jsonb);
select pg_temp.is('no putting files for others', board_put_file(:'board', 'b.webp', 'AAAA'), null::boolean);
select pg_temp.is('a wrong code', board_join('ABCDEFGH', 'Guest'), null::jsonb);
do $$ begin perform 1 from boards; raise exception 'read the table'; exception when insufficient_privilege then null; end $$;
do $$ begin perform 1 from board_rows; raise exception 'read the rows'; exception when insufficient_privilege then null; end $$;

select pg_temp.is('joining', board_join(lower(substr(:'code', 1, 4) || ' ' || substr(:'code', 5)), 'Guest') ->> 'own', 'false');
select pg_temp.is('sees the rows', board_pull(:'board', 0) -> 'rows' -> 0 -> 'data', '{"z":1,"mood":"x"}'::jsonb);
select pg_temp.is('sees who is there', board_pull(:'board', 0) -> 'people', '["Host"]'::jsonb);
select pg_temp.is('sees the file', board_get_file(:'board', 'a.webp'), '"AAAA"'::jsonb);
select pg_temp.is('unknown columns stay', board_push(:'board', pg_temp.row('k', false, '{"z":2}')), '{"before":1,"head":2}'::jsonb);
select pg_temp.is('the same again is no change', board_push(:'board', pg_temp.row('k', false, '{"z":2}')), '{"before":2,"head":2}'::jsonb);
select pg_temp.is('only what is new', jsonb_array_length(board_pull(:'board', 2) -> 'rows'), 0);
select pg_temp.is('deleting', board_push(:'board', pg_temp.row('k', true, '{}')), '{"before":2,"head":3}'::jsonb);
select pg_temp.is('a deleted row holds nothing', board_pull(:'board', 2) -> 'rows' -> 0 -> 'data', '{}'::jsonb);
do $$ begin
  perform board_push((board_start('d1', '', 'Canvas', '') ->> 'id')::uuid, '[{"tbl":"docs","id":"x","gone":false,"data":{}}]');
  raise exception 'wrote into another table';
exception when check_violation then null; end $$;
select pg_temp.is('a guest leaves', board_leave(:'board'), true);
select pg_temp.is('and is out', board_pull(:'board', 0), null::jsonb);

select pg_temp.be('c1');
select pg_temp.is('the board goes on', board_pull(:'board', 0) -> 'people', '[]'::jsonb);
select pg_temp.is('ending it', board_leave(:'board'), true);
select pg_temp.is('it is gone', board_join(:'code', 'Host'), null::jsonb);

set role anon;
do $$ begin perform board_join('x', 'y'); raise exception 'joined while signed out'; exception when insufficient_privilege then null; end $$;
reset role;
select pg_temp.is('nothing is left behind', (select count(*) from board_rows) + (select count(*) from board_files) + (select count(*) from board_people), 0::bigint);
\echo Boards good
