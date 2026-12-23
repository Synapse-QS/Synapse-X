-- Syra E2EE: the AI account is a real Signal protocol participant.
-- Her public pre-key bundle lives in public.user_public_keys (inserted
-- separately, generated once); her private keys live only in the
-- SYRA_SIGNAL_KEYS Edge Function secret. This table holds her per-peer
-- Double Ratchet session state and must never be readable by clients:
-- it contains chain keys that can decrypt messages addressed to Syra.
create table if not exists public.syra_signal_sessions (
  user_id text primary key,
  state jsonb not null,
  version bigint not null default 0,
  updated_at timestamptz not null default now()
);

alter table public.syra_signal_sessions enable row level security;

revoke all on public.syra_signal_sessions from anon, authenticated;
grant select, insert, update, delete on public.syra_signal_sessions to service_role;

drop policy if exists syra_signal_sessions_service_all on public.syra_signal_sessions;
create policy syra_signal_sessions_service_all
  on public.syra_signal_sessions
  for all to service_role
  using (true) with check (true);
