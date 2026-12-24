create table if not exists public.premium_payment_requests (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null default auth.uid(),
  tier text not null check (tier in ('basic','premium','premium_plus')),
  period text not null check (period in ('monthly','yearly')),
  amount_egp int not null check (amount_egp > 0),
  method text not null default 'vodafone_cash',
  sender_number text not null,
  transaction_reference text,
  status text not null default 'pending' check (status in ('pending','approved','rejected')),
  reviewed_by uuid,
  reviewed_at timestamptz,
  created_at timestamptz not null default now()
);
alter table public.premium_payment_requests enable row level security;
drop policy if exists ppr_select on public.premium_payment_requests;
create policy ppr_select on public.premium_payment_requests for select to authenticated
  using (user_id = auth.uid() or exists (select 1 from public.users u where u.uid = auth.uid()::text and u.is_admin));
drop policy if exists ppr_insert on public.premium_payment_requests;
create policy ppr_insert on public.premium_payment_requests for insert to authenticated
  with check (user_id = auth.uid() and status = 'pending');
drop policy if exists ppr_update on public.premium_payment_requests;
create policy ppr_update on public.premium_payment_requests for update to authenticated
  using (exists (select 1 from public.users u where u.uid = auth.uid()::text and u.is_admin));
alter table public.premium_payment_requests replica identity full;
do $$ begin alter publication supabase_realtime add table public.premium_payment_requests; exception when duplicate_object then null; end $$;

create or replace function public.review_premium_payment(p_request_id uuid, p_approve boolean)
returns text language plpgsql security definer set search_path = public as $$
declare r public.premium_payment_requests%rowtype;
begin
  if not exists (select 1 from public.users u where u.uid = auth.uid()::text and u.is_admin) then
    raise exception 'not_admin';
  end if;
  select * into r from public.premium_payment_requests where id = p_request_id for update;
  if not found then raise exception 'not_found'; end if;
  if r.status <> 'pending' then return r.status; end if;
  update public.premium_payment_requests
    set status = case when p_approve then 'approved' else 'rejected' end,
        reviewed_by = auth.uid(), reviewed_at = now()
    where id = p_request_id;
  if p_approve then
    insert into public.synapse_plus_subscriptions (user_id, is_active, tier, starts_at, expires_at, activated_by, updated_at, notes)
    values (r.user_id, true, r.tier, now(),
      now() + case when r.period = 'yearly' then interval '1 year' else interval '1 month' end,
      auth.uid(), now(), 'vodafone_cash manual approval')
    on conflict (user_id) do update set is_active = true, tier = excluded.tier,
      starts_at = excluded.starts_at, expires_at = excluded.expires_at,
      activated_by = excluded.activated_by, updated_at = now(), notes = excluded.notes;
    update public.users set account_premium = true, verify = true where uid = r.user_id::text;
  end if;
  return case when p_approve then 'approved' else 'rejected' end;
end $$;
revoke all on function public.review_premium_payment(uuid, boolean) from public;
grant execute on function public.review_premium_payment(uuid, boolean) to authenticated;
