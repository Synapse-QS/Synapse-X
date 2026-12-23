-- Comments-off toggle auditability: stamp updated_at when the author flips
-- commenting, so the change is visible in realtime payloads and diagnosable
-- after the fact (previously updated_at never moved, hiding whether a
-- toggle ever reached the server). Enforcement trigger/RPC logic unchanged.
create or replace function public.set_post_comments_disabled(p_post_id text, p_disabled boolean)
returns boolean
language plpgsql
security definer
set search_path to ''
as $function$
declare v_author text;
begin
  select author_uid into v_author from public.posts where id = p_post_id for update;
  if v_author is null then raise exception 'post_not_found' using errcode='P0002'; end if;
  if v_author <> (auth.uid())::text then raise exception 'not_post_owner' using errcode='42501'; end if;
  update public.posts
     set post_disable_comments = case when p_disabled then 'true' else 'false' end,
         updated_at = now()
   where id = p_post_id;
  return p_disabled;
end $function$;

revoke all on function public.set_post_comments_disabled(text, boolean) from public, anon;
grant execute on function public.set_post_comments_disabled(text, boolean) to authenticated;
