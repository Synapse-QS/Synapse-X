-- get_chat_inbox_summaries returned enc_name/enc_avatar_url as jsonb objects while client
-- DTO declares String, breaking inbox decode at $[0].enc_name. Return text (drop+create,
-- original ACL). Applied 2026-12-23 and verified enc_name text.
drop function if exists public.get_chat_inbox_summaries(boolean);
create or replace function public.get_chat_inbox_summaries(p_archived_only boolean default false)
 returns table(chat_id text, participant_id text, participant_name text, participant_avatar text,
               participant_status text, participant_last_seen text, is_group boolean,
               is_pinned boolean, is_muted boolean, last_message jsonb, unread_count bigint,
               enc_name text, enc_avatar_url text, chat_created_at timestamp with time zone)
 language plpgsql security definer set search_path to 'public'
as $function$
DECLARE v_me text := public._synapse_require_uid('SYNAPSE_CHAT_UNAUTHENTICATED');
BEGIN
    RETURN QUERY
    SELECT cp.chat_id::text,
           CASE WHEN c.is_group THEN '' ELSE COALESCE(other.user_id, '') END,
           CASE WHEN c.is_group THEN c.name ELSE COALESCE(ou.display_name, ou.username, other.user_id) END,
           CASE WHEN c.is_group THEN c.avatar_url ELSE ou.avatar END,
           CASE WHEN c.is_group THEN NULL ELSE ou.status END,
           CASE WHEN c.is_group THEN NULL ELSE to_char(op.last_seen_at AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"') END,
           c.is_group, cp.is_pinned, cp.is_muted,
           CASE WHEN lm.id IS NULL THEN NULL ELSE to_jsonb(lm) END,
           (SELECT count(*) FROM public.messages m
             WHERE m.chat_id::text = cp.chat_id::text AND m.sender_id IS DISTINCT FROM v_me
               AND m.is_deleted = false AND NOT (COALESCE(m.read_by, '[]'::jsonb) ? v_me)
               AND NOT EXISTS (SELECT 1 FROM public.user_deleted_messages d
                                WHERE d.message_id::text = m.id::text AND d.user_id::text = v_me)),
           c.enc_name::text, c.enc_avatar_url::text, c.created_at
      FROM public.chat_participants cp
      JOIN public.chats c ON c.id::text = cp.chat_id::text
      LEFT JOIN LATERAL (SELECT p.user_id FROM public.chat_participants p
             WHERE p.chat_id::text = cp.chat_id::text AND p.user_id::text <> v_me LIMIT 1) other ON NOT c.is_group
      LEFT JOIN public.users ou ON ou.uid::text = other.user_id::text
      LEFT JOIN public.user_presence op ON op.user_id::text = other.user_id::text
      LEFT JOIN LATERAL (SELECT m.* FROM public.messages m
             WHERE m.chat_id::text = cp.chat_id::text AND m.is_deleted = false
               AND NOT EXISTS (SELECT 1 FROM public.user_deleted_messages d
                                WHERE d.message_id::text = m.id::text AND d.user_id::text = v_me)
             ORDER BY m.created_at DESC LIMIT 1) lm ON true
     WHERE cp.user_id::text = v_me AND cp.is_archived = COALESCE(p_archived_only, false)
     ORDER BY cp.is_pinned DESC, COALESCE(lm.created_at, c.created_at) DESC;
END;
$function$;
revoke all on function public.get_chat_inbox_summaries(boolean) from public;
grant execute on function public.get_chat_inbox_summaries(boolean) to authenticated;
notify pgrst, 'reload schema';
