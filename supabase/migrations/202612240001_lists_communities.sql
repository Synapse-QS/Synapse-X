create table if not exists public.user_lists (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid not null default auth.uid(),
  name text not null,
  description text,
  is_private boolean not null default false,
  created_at timestamptz not null default now()
);
create table if not exists public.user_list_members (
  list_id uuid not null references public.user_lists(id) on delete cascade,
  member_id uuid not null,
  added_at timestamptz not null default now(),
  primary key (list_id, member_id)
);
create table if not exists public.communities (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid not null default auth.uid(),
  name text not null,
  description text,
  created_at timestamptz not null default now()
);
create table if not exists public.community_members (
  community_id uuid not null references public.communities(id) on delete cascade,
  member_id uuid not null default auth.uid(),
  role text not null default 'member',
  joined_at timestamptz not null default now(),
  primary key (community_id, member_id)
);
alter table public.user_lists enable row level security;
alter table public.user_list_members enable row level security;
alter table public.communities enable row level security;
alter table public.community_members enable row level security;
drop policy if exists user_lists_select on public.user_lists;
create policy user_lists_select on public.user_lists for select to authenticated using (not is_private or owner_id = auth.uid());
drop policy if exists user_lists_write on public.user_lists;
create policy user_lists_write on public.user_lists for all to authenticated using (owner_id = auth.uid()) with check (owner_id = auth.uid());
drop policy if exists user_list_members_select on public.user_list_members;
create policy user_list_members_select on public.user_list_members for select to authenticated using (exists (select 1 from public.user_lists l where l.id = list_id and (not l.is_private or l.owner_id = auth.uid())));
drop policy if exists user_list_members_write on public.user_list_members;
create policy user_list_members_write on public.user_list_members for all to authenticated using (exists (select 1 from public.user_lists l where l.id = list_id and l.owner_id = auth.uid())) with check (exists (select 1 from public.user_lists l where l.id = list_id and l.owner_id = auth.uid()));
drop policy if exists communities_select on public.communities;
create policy communities_select on public.communities for select to authenticated using (true);
drop policy if exists communities_write on public.communities;
create policy communities_write on public.communities for all to authenticated using (owner_id = auth.uid()) with check (owner_id = auth.uid());
drop policy if exists community_members_select on public.community_members;
create policy community_members_select on public.community_members for select to authenticated using (true);
drop policy if exists community_members_write on public.community_members;
create policy community_members_write on public.community_members for all to authenticated using (member_id = auth.uid()) with check (member_id = auth.uid());
alter table public.user_lists replica identity full;
alter table public.communities replica identity full;
alter table public.community_members replica identity full;
do $$ begin
  alter publication supabase_realtime add table public.user_lists;
exception when duplicate_object then null; end $$;
do $$ begin
  alter publication supabase_realtime add table public.communities;
exception when duplicate_object then null; end $$;
do $$ begin
  alter publication supabase_realtime add table public.community_members;
exception when duplicate_object then null; end $$;
