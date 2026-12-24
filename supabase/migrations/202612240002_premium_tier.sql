alter table public.synapse_plus_subscriptions add column if not exists tier text not null default 'premium' check (tier in ('basic','premium','premium_plus'));
alter table public.synapse_plus_subscriptions replica identity full;
do $$ begin alter publication supabase_realtime add table public.synapse_plus_subscriptions; exception when duplicate_object then null; end $$;
