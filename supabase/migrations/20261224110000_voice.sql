-- Turning recordings into text. Only the server function touches these.
create table public.voice_usage (
  user_id uuid not null references auth.users (id) on delete cascade,
  month date not null,
  seconds integer not null default 0 check (seconds >= 0),
  primary key (user_id, month)
);

-- Who started what, so that nobody can fetch another person's text.
create table public.voice_jobs (
  id text primary key,
  user_id uuid not null references auth.users (id) on delete cascade,
  seconds integer not null,
  file text not null,
  created_at timestamptz not null default now()
);

create index voice_jobs_by_user on public.voice_jobs (user_id);

alter table public.voice_usage enable row level security;
alter table public.voice_jobs enable row level security;
revoke all on public.voice_usage, public.voice_jobs from anon, authenticated;
grant all on public.voice_usage, public.voice_jobs to service_role;

-- Counts and checks in one statement, so that two recordings sent together cannot both take
-- the last minutes. Also clears jobs nobody came back for: Google forgets those after a day.
create function public.take_voice_seconds(p_user uuid, p_seconds integer, p_limit integer)
returns boolean
language sql
set search_path = ''
as $$
  delete from public.voice_jobs where user_id = p_user and created_at < now() - interval '2 days';
  with taken as (
    insert into public.voice_usage as u (user_id, month, seconds)
    select p_user, date_trunc('month', now())::date, p_seconds where p_seconds between 1 and p_limit
    on conflict (user_id, month) do update set seconds = u.seconds + p_seconds
      where u.seconds + p_seconds <= p_limit
    returning 1
  )
  select exists (select 1 from taken);
$$;

create function public.give_back_voice_seconds(p_user uuid, p_seconds integer)
returns void
language sql
set search_path = ''
as $$
  update public.voice_usage set seconds = greatest(0, seconds - p_seconds)
  where user_id = p_user and month = date_trunc('month', now())::date;
$$;

revoke execute on function public.take_voice_seconds(uuid, integer, integer), public.give_back_voice_seconds(uuid, integer) from public, anon, authenticated;
grant execute on function public.take_voice_seconds(uuid, integer, integer), public.give_back_voice_seconds(uuid, integer) to service_role;
