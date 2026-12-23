-- Synapse-X: comment pin/hide support.
-- Comments are rows in public.posts (in_reply_to_post_id set), so pin/hide
-- state lives on posts. Idempotent: safe to run more than once.
-- Apply with the Supabase SQL editor / CLI once admin access is connected.
-- No destructive changes.

alter table public.posts
    add column if not exists is_pinned boolean not null default false,
    add column if not exists is_hidden boolean not null default false;

create index if not exists posts_pinned_replies_idx
    on public.posts (in_reply_to_post_id)
    where is_pinned = true;

-- RLS stays as already configured on public.posts; pin/hide are ordinary
-- updates by the post/comment author, covered by the existing update policy.
