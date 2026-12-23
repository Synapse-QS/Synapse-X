-- Synapse-X on Naruto's server (vjohcdcoeuxjderhjarz):
-- 1) get_profile_badge_types RPC the app calls (was missing on this server).
-- 2) Realtime publication for every user-visible surface table.
-- Non-destructive and idempotent where Postgres allows.

create or replace function public.get_profile_badge_types(p_uids text[])
returns table (uid text, badge_type text)
language sql
stable
security definer
set search_path = public
as $$
    select u.uid,
           case
               when coalesce(u.is_admin, false) then 'admin'
               when coalesce(u.verify, false) then 'verified'
               when coalesce(u.account_premium, false) then 'premium'
               else null
           end as badge_type
    from public.users u
    where u.uid = any (p_uids)
      and coalesce(u.banned, false) = false;
$$;

revoke all on function public.get_profile_badge_types(text[]) from public;
grant execute on function public.get_profile_badge_types(text[]) to anon, authenticated;

do $$
declare
    t text;
    tables text[] := array[
        'posts','reactions','post_likes','reshares','favorites','bookmarks',
        'poll_votes','comments','comment_likes','stories','story_views',
        'story_reactions','story_replies','reels','reel_comments',
        'reel_interactions','follows','follow_requests','users',
        'user_preferences','user_presence','business_accounts','blocks',
        'muted_users','notifications','chats','chat_participants','messages',
        'message_reactions','chat_participant_settings','user_deleted_messages',
        'typing_status','call_sessions','call_signaling','echo_rooms',
        'echo_room_participants','group_join_requests','hashtags',
        'synapse_plus_subscriptions','reports','post_reports','user_reports'
    ];
begin
    foreach t in array tables loop
        if exists (select 1 from pg_tables where schemaname = 'public' and tablename = t) then
            execute format('alter table public.%I replica identity full', t);
            if not exists (
                select 1 from pg_publication_tables
                where pubname = 'supabase_realtime' and schemaname = 'public' and tablename = t
            ) then
                execute format('alter publication supabase_realtime add table public.%I', t);
            end if;
        end if;
    end loop;
end $$;
