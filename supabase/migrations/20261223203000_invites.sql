-- Friends join with an invite code, because the built-in mail service only reaches the project's
-- own team, so an address cannot be confirmed by mail. Only the join function touches this table.
create table public.invites (
  code text primary key check (length(code) >= 8),
  uses_left integer not null check (uses_left >= 0),
  created_at timestamptz not null default now()
);

alter table public.invites enable row level security;
revoke all on public.invites from anon, authenticated;
grant all on public.invites to service_role;

-- Checks and uses a code in one statement, so its last use cannot be taken twice.
create function public.use_invite(p_code text)
returns boolean
language sql
set search_path = ''
as $$
  with used as (
    update public.invites set uses_left = uses_left - 1
    where code = p_code and uses_left > 0
    returning 1
  )
  select exists (select 1 from used);
$$;

create function public.give_back_invite(p_code text)
returns void
language sql
set search_path = ''
as $$
  update public.invites set uses_left = uses_left + 1 where code = p_code;
$$;

revoke execute on function public.use_invite(text), public.give_back_invite(text) from public, anon, authenticated;
grant execute on function public.use_invite(text), public.give_back_invite(text) to service_role;
