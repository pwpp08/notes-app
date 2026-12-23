-- Keeps every tablet's rows without knowing the app's tables, so a new kind of note needs
-- no change here. The tablets do the merging; the server only makes sure that nobody
-- overwrites a version they have not seen.

create table public.sync_heads (
  user_id uuid primary key references auth.users (id) on delete cascade,
  rev bigint not null default 0
);

create table public.sync_rows (
  user_id uuid not null references auth.users (id) on delete cascade,
  tbl text not null check (length(tbl) between 1 and 100),
  id text not null check (length(id) between 1 and 200),
  -- Goes up by one with every change by this person.
  rev bigint not null,
  -- When the row was last added and deleted. It exists while born is the later.
  born bigint not null,
  dead bigint not null,
  data jsonb not null check (jsonb_typeof(data) = 'object'),
  -- When single columns last changed, where that is after born.
  at jsonb not null check (jsonb_typeof(at) = 'object'),
  primary key (user_id, tbl, id)
);

create unique index sync_rows_by_rev on public.sync_rows (user_id, rev);

alter table public.sync_heads enable row level security;
alter table public.sync_rows enable row level security;

create policy "Own head" on public.sync_heads for all to authenticated
  using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);
create policy "Own rows" on public.sync_rows for all to authenticated
  using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);

revoke all on public.sync_heads, public.sync_rows from anon, authenticated;
grant select, insert, update on public.sync_heads, public.sync_rows to authenticated;

-- Takes a list of rows. Each says which rev it was merged with; one that is out of date is
-- left alone, and the tablet has to fetch and merge it first.
create function public.sync_push(p_rows jsonb)
returns jsonb
language plpgsql
security invoker
set search_path = ''
as $$
declare
  me uuid := auth.uid();
  head bigint;
  before bigint;
  item jsonb;
  done boolean;
  taken jsonb := '[]';
begin
  if me is null then raise exception 'Sign in first' using errcode = '42501'; end if;
  if jsonb_array_length(p_rows) > 1000 then raise exception 'Too many rows at once' using errcode = '22023'; end if;

  -- Holds this person's other tablets until this one is done, so revs appear in order.
  insert into public.sync_heads as h (user_id) values (me)
    on conflict (user_id) do update set rev = h.rev returning rev into head;
  before := head;

  for item in select value from jsonb_array_elements(p_rows) loop
    insert into public.sync_rows as r (user_id, tbl, id, rev, born, dead, data, at)
    select me, item ->> 'tbl', item ->> 'id', head + 1,
      (item ->> 'born')::bigint, (item ->> 'dead')::bigint, item -> 'data', item -> 'at'
    on conflict (user_id, tbl, id) do update set
      rev = excluded.rev, born = excluded.born, dead = excluded.dead,
      -- Columns that an older version of the app does not know are kept.
      data = case when excluded.born > excluded.dead then r.data || excluded.data else '{}' end,
      at = case when excluded.born > excluded.dead then r.at || excluded.at else '{}' end
    where r.rev = (item ->> 'rev')::bigint
    returning true into done;
    if done then
      head := head + 1;
      taken := taken || jsonb_build_array(head);
    else
      taken := taken || 'null'::jsonb;
    end if;
    done := null;
  end loop;

  update public.sync_heads set rev = head where user_id = me;
  return jsonb_build_object('before', before, 'head', head, 'taken', taken);
end;
$$;

create function public.sync_pull(p_after bigint, p_limit integer default 500)
returns jsonb
language sql
stable
security invoker
set search_path = ''
as $$
  select coalesce(jsonb_agg(jsonb_build_object(
    'tbl', r.tbl, 'id', r.id, 'rev', r.rev, 'born', r.born, 'dead', r.dead, 'data', r.data, 'at', r.at
  ) order by r.rev), '[]')
  from (
    select * from public.sync_rows
    where user_id = (select auth.uid()) and rev > p_after
    order by rev limit least(p_limit, 1000)
  ) r;
$$;

revoke execute on function public.sync_push(jsonb), public.sync_pull(bigint, integer) from public, anon;
grant execute on function public.sync_push(jsonb), public.sync_pull(bigint, integer) to authenticated;

-- Pictures and PDFs, as <person>/<folder>/<name>.
insert into storage.buckets (id, name, public, file_size_limit) values ('files', 'files', false, 52428800);

create policy "Own files" on storage.objects for all to authenticated
  using (bucket_id = 'files' and (storage.foldername(name))[1] = (select auth.uid())::text)
  with check (bucket_id = 'files' and (storage.foldername(name))[1] = (select auth.uid())::text);
