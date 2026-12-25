-- Pages that several people write on at once. Everybody's tablet keeps a whole copy of its own;
-- this only passes on what changed. Like sync, it does not know the app's tables.
-- Nobody reads these tables directly: the functions below check who takes part.

create table public.boards (
  id uuid primary key default gen_random_uuid(),
  owner uuid not null references auth.users (id) on delete cascade,
  -- The document's id in the app, the same for everybody, so nobody gets it twice.
  doc text not null check (length(doc) between 1 and 200),
  -- What others type in to take part.
  code text not null unique,
  name text not null check (length(name) <= 200),
  type text not null check (type in ('Canvas', 'Notebook')),
  -- Goes up by one with every change by anybody.
  rev bigint not null default 0,
  -- How much its rows and pictures take up.
  bytes bigint not null default 0,
  used_at timestamptz not null default now()
);
create index boards_by_owner on public.boards (owner);

create table public.board_people (
  board uuid not null references public.boards (id) on delete cascade,
  user_id uuid not null references auth.users (id) on delete cascade,
  name text not null,
  seen_at timestamptz not null default now(),
  primary key (board, user_id)
);
create index board_people_by_user on public.board_people (user_id);

create table public.board_rows (
  board uuid not null references public.boards (id) on delete cascade,
  tbl text not null check (tbl in ('pages', 'strokes', 'items')),
  id text not null check (length(id) between 1 and 200),
  rev bigint not null,
  gone boolean not null,
  data jsonb not null check (jsonb_typeof(data) = 'object' and length(data::text) <= 400000),
  primary key (board, tbl, id)
);
create unique index board_rows_by_rev on public.board_rows (board, rev);

-- Pictures are kept in here and not in storage, so that they go together with their board.
create table public.board_files (
  board uuid not null references public.boards (id) on delete cascade,
  name text not null check (name ~ '^[A-Za-z0-9_-][A-Za-z0-9._-]{0,199}$'),
  data text not null check (length(data) <= 4200000),
  primary key (board, name)
);

alter table public.boards enable row level security;
alter table public.board_people enable row level security;
alter table public.board_rows enable row level security;
alter table public.board_files enable row level security;
revoke all on public.boards, public.board_people, public.board_rows, public.board_files from anon, authenticated;

create function public.board_has(p_board uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (select 1 from public.board_people where board = p_board and user_id = (select auth.uid()));
$$;

create function public.board_seen(p_board public.boards)
returns jsonb
language sql
stable
set search_path = ''
as $$
  select jsonb_build_object('id', p_board.id, 'doc', p_board.doc, 'code', p_board.code, 'name', p_board.name,
    'type', p_board.type, 'own', p_board.owner = (select auth.uid()));
$$;

-- Starts sharing a document, or finds the board it is already on.
create function public.board_start(p_doc text, p_name text, p_type text, p_me text)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  me uuid := auth.uid();
  hit public.boards;
  letters constant text := 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
  dice bytea;
  code text := '';
begin
  if me is null then raise exception 'Sign in first' using errcode = '42501'; end if;
  -- Nothing else clears them away, and everybody has the page on their own tablet anyway.
  delete from public.boards where used_at < now() - interval '30 days';

  select b.* into hit from public.boards b join public.board_people p on p.board = b.id
    where b.doc = p_doc and p.user_id = me limit 1;
  if hit.id is null then
    if (select count(*) from public.boards where owner = me) >= 10 then
      raise exception 'Too many boards' using errcode = '54000';
    end if;
    dice := decode(replace(gen_random_uuid()::text, '-', ''), 'hex');
    -- The middle of such an id is not left to chance, so its end is used.
    for i in 0..7 loop
      code := code || substr(letters, (get_byte(dice, case when i = 7 then 0 else 9 + i end) & 31) + 1, 1);
    end loop;
    insert into public.boards (owner, doc, code, name, type) values (me, p_doc, code, left(p_name, 200), p_type) returning * into hit;
    insert into public.board_people (board, user_id, name) values (hit.id, me, left(p_me, 60));
  end if;
  return public.board_seen(hit);
end;
$$;

-- Null when there is no board with that code.
create function public.board_join(p_code text, p_me text)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  me uuid := auth.uid();
  hit public.boards;
begin
  if me is null then raise exception 'Sign in first' using errcode = '42501'; end if;
  select * into hit from public.boards where code = upper(regexp_replace(p_code, '[^A-Za-z0-9]', '', 'g')) for update;
  if hit.id is null then return null; end if;
  if not public.board_has(hit.id) and (select count(*) from public.board_people where board = hit.id) >= 20 then
    raise exception 'The board is full' using errcode = '54000';
  end if;
  insert into public.board_people (board, user_id, name) values (hit.id, me, left(p_me, 60))
    on conflict (board, user_id) do update set name = excluded.name, seen_at = now();
  return public.board_seen(hit);
end;
$$;

-- Takes changed rows. The last one to send a row wins. Null when the board has ended or the
-- person left it, for this one and the ones below.
create function public.board_push(p_board uuid, p_rows jsonb)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  head bigint;
  before bigint;
  size bigint;
  was bigint;
  old public.board_rows;
  item jsonb;
  new_gone boolean;
  new_data jsonb;
begin
  if not public.board_has(p_board) then return null; end if;
  if jsonb_array_length(p_rows) > 1000 then raise exception 'Too many rows at once' using errcode = '22023'; end if;
  -- Holds everybody else until this is done, so revs appear in order.
  select rev, bytes into head, size from public.boards where id = p_board for update;
  if head is null then return null; end if;
  before := head;
  was := size;

  for item in select value from jsonb_array_elements(p_rows) loop
    select * into old from public.board_rows r where r.board = p_board and r.tbl = item ->> 'tbl' and r.id = item ->> 'id';
    new_gone := (item ->> 'gone')::boolean;
    -- Columns that an older version of the app does not know are kept.
    new_data := case when new_gone then '{}' else coalesce(old.data, '{}') || (item -> 'data') end;
    -- Two tablets of one person can both bring the same change.
    continue when old.id is not null and old.gone = new_gone and old.data = new_data;
    head := head + 1;
    size := size + length(new_data::text) - coalesce(length(old.data::text), 0);
    insert into public.board_rows as r (board, tbl, id, rev, gone, data)
      values (p_board, item ->> 'tbl', item ->> 'id', head, new_gone, new_data)
      on conflict (board, tbl, id) do update set rev = excluded.rev, gone = excluded.gone, data = excluded.data;
  end loop;

  if size > was and (size > 40000000 or (select count(*) from public.board_rows where board = p_board) > 30000) then
    raise exception 'The board is full' using errcode = '54000';
  end if;
  update public.boards set rev = head, bytes = size, used_at = now() where id = p_board;
  return jsonb_build_object('before', before, 'head', head);
end;
$$;

-- What changed since, and who else is looking at the board right now.
create function public.board_pull(p_board uuid, p_after bigint, p_limit integer default 300)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
begin
  if not public.board_has(p_board) then return null; end if;
  -- Asked for every second, but written down only now and then.
  update public.board_people set seen_at = now()
    where board = p_board and user_id = auth.uid() and seen_at < now() - interval '5 seconds';
  return jsonb_build_object(
    'rows', (select coalesce(jsonb_agg(jsonb_build_object(
        'tbl', r.tbl, 'id', r.id, 'rev', r.rev, 'gone', r.gone, 'data', r.data) order by r.rev), '[]')
      from (select * from public.board_rows where board = p_board and rev > p_after order by rev limit least(p_limit, 1000)) r),
    'people', (select coalesce(jsonb_agg(p.name order by p.name), '[]') from public.board_people p
      where p.board = p_board and p.user_id <> auth.uid() and p.seen_at > now() - interval '15 seconds'));
end;
$$;

create function public.board_put_file(p_board uuid, p_name text, p_data text)
returns boolean
language plpgsql
security definer
set search_path = ''
as $$
begin
  if not public.board_has(p_board) then return null; end if;
  -- The same name always means the same picture.
  insert into public.board_files (board, name, data) values (p_board, p_name, p_data) on conflict do nothing;
  if found then
    update public.boards set bytes = bytes + length(p_data) where id = p_board;
    if (select bytes from public.boards where id = p_board) > 40000000 then
      raise exception 'The board is full' using errcode = '54000';
    end if;
  end if;
  return true;
end;
$$;

create function public.board_get_file(p_board uuid, p_name text)
returns jsonb
language sql
stable
security definer
set search_path = ''
as $$
  select to_jsonb(data) from public.board_files where board = p_board and name = p_name and public.board_has(p_board);
$$;

-- Whoever started it ends it for everybody; anybody else only leaves. All keep their copy.
create function public.board_leave(p_board uuid)
returns boolean
language plpgsql
security definer
set search_path = ''
as $$
begin
  delete from public.boards where id = p_board and owner = auth.uid();
  delete from public.board_people where board = p_board and user_id = auth.uid();
  return true;
end;
$$;

revoke execute on function public.board_has(uuid), public.board_seen(public.boards), public.board_start(text, text, text, text),
  public.board_join(text, text), public.board_push(uuid, jsonb), public.board_pull(uuid, bigint, integer),
  public.board_put_file(uuid, text, text), public.board_get_file(uuid, text), public.board_leave(uuid)
  from public, anon, authenticated;
grant execute on function public.board_start(text, text, text, text), public.board_join(text, text), public.board_push(uuid, jsonb),
  public.board_pull(uuid, bigint, integer), public.board_put_file(uuid, text, text), public.board_get_file(uuid, text),
  public.board_leave(uuid) to authenticated;
