-- Syra: AI account profile + webhooks on posts/comments (messages webhook
-- already exists as syra_reply_webhook). Headers (incl. webhook secret) are
-- copied from the existing messages webhook so no secret lives in this file.
update public.users
set display_name = 'Syra',
    bio = 'أنا Syra، حساب الذكاء الاصطناعي على Synapse 🤖 منشنّي بـ @syra أو كلّمني في الخاص وهرد عليك.',
    avatar = coalesce(avatar,
      'https://github.com/Synapse-QS/Synapse-X/raw/muse/synapse-x-access-check/assets/syra_cookie_9_sided_avatar.png'),
    verify = true,
    status = 'online'
where username = 'syra';

do $$
declare
  hdrs text;
begin
  select encode(tgargs, 'escape') into hdrs from pg_trigger where tgname = 'syra_reply_webhook';
  -- tgargs is a bytea of NUL-separated args: url, method, headers, params, timeout.
  -- In escape encoding NUL appears as the literal \000. Extract the headers
  -- JSON (3rd arg) without ever writing the secret in this file.
  hdrs := split_part(hdrs, '\000', 3);
  if hdrs is null or hdrs = '' then
    hdrs := '{"Content-Type":"application/json"}';
  end if;

  if not exists (select 1 from pg_trigger where tgname = 'syra_reply_posts_webhook') then
    execute format(
      'create trigger syra_reply_posts_webhook after insert on public.posts '
      'for each row execute function supabase_functions.http_request(%L, %L, %L, %L, %L)',
      'https://vjohcdcoeuxjderhjarz.supabase.co/functions/v1/syra-reply',
      'POST', hdrs, '{}', '10000');
  end if;

  if not exists (select 1 from pg_trigger where tgname = 'syra_reply_comments_webhook') then
    execute format(
      'create trigger syra_reply_comments_webhook after insert on public.comments '
      'for each row execute function supabase_functions.http_request(%L, %L, %L, %L, %L)',
      'https://vjohcdcoeuxjderhjarz.supabase.co/functions/v1/syra-reply',
      'POST', hdrs, '{}', '10000');
  end if;
end $$;

-- Edge Function (service_role) must write/read the trigger log via PostgREST.
grant select, insert, update, delete on public.syra_trigger_log to service_role;
grant select, insert on public.syra_trigger_log to authenticated;
drop policy if exists syra_log_service_all on public.syra_trigger_log;
create policy syra_log_service_all on public.syra_trigger_log
  for all to service_role using (true) with check (true);
