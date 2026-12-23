-- One row per person per month. Only the server function touches it.
create table public.ai_usage (
  user_id uuid not null references auth.users (id) on delete cascade,
  month date not null,
  questions integer not null default 0,
  primary key (user_id, month)
);

alter table public.ai_usage enable row level security;
revoke all on public.ai_usage from anon, authenticated;
grant select on public.ai_usage to authenticated;
grant all on public.ai_usage to service_role;

create policy "People can see their own use" on public.ai_usage
  for select to authenticated using ((select auth.uid()) = user_id);

-- Counts a question and says whether it was allowed, in one statement so that two
-- questions sent together cannot both take the last one.
create function public.take_ai_question(p_user uuid, p_limit integer)
returns boolean
language sql
set search_path = ''
as $$
  with taken as (
    insert into public.ai_usage as u (user_id, month, questions)
    select p_user, date_trunc('month', now())::date, 1 where p_limit > 0
    on conflict (user_id, month) do update set questions = u.questions + 1
      where u.questions < p_limit
    returning 1
  )
  select exists (select 1 from taken);
$$;

revoke execute on function public.take_ai_question(uuid, integer) from public, anon, authenticated;
grant execute on function public.take_ai_question(uuid, integer) to service_role;

-- For a question that got no answer.
create function public.give_back_ai_question(p_user uuid)
returns void
language sql
set search_path = ''
as $$
  update public.ai_usage set questions = questions - 1
  where user_id = p_user and month = date_trunc('month', now())::date and questions > 0;
$$;

revoke execute on function public.give_back_ai_question(uuid) from public, anon, authenticated;
grant execute on function public.give_back_ai_question(uuid) to service_role;
