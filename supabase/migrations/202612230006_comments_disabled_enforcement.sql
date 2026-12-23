-- Turn off commenting, X-style, server-enforced: when post_disable_comments='true' only
-- that post's author may reply anywhere under it (any ancestor rule). Covers posts replies
-- and legacy comments table. Toggle via owner-only atomic RPC.
update public.posts set post_disable_comments='false'
 where post_disable_comments is null or post_disable_comments not in ('true','false');
alter table public.posts alter column post_disable_comments set default 'false';
do $$ begin
  alter table public.posts add constraint posts_post_disable_comments_check
    check (post_disable_comments in ('true','false'));
exception when duplicate_object then null; end $$;

create or replace function public.enforce_comments_disabled() returns trigger
language plpgsql security definer set search_path='' as $$
declare v_root text; v_blocked boolean;
begin
  if new.in_reply_to_post_id is null then
    new.root_post_id := null; return new;
  end if;
  with recursive ancestors as (
    select id, author_uid, post_disable_comments, in_reply_to_post_id, 1 as depth
      from public.posts where id = new.in_reply_to_post_id
    union all
    select p.id, p.author_uid, p.post_disable_comments, p.in_reply_to_post_id, a.depth+1
      from public.posts p join ancestors a on p.id = a.in_reply_to_post_id
     where a.depth < 100
  )
  select (select id from ancestors order by depth desc limit 1),
         exists(select 1 from ancestors
                 where post_disable_comments='true' and author_uid <> new.author_uid)
    into v_root, v_blocked;
  if v_root is null then raise exception 'parent_post_not_found' using errcode='23503'; end if;
  if v_blocked then raise exception 'comments_disabled' using errcode='42501'; end if;
  new.root_post_id := v_root;
  return new;
end $$;
revoke execute on function public.enforce_comments_disabled() from public, anon, authenticated;
drop trigger if exists trg_enforce_comments_disabled on public.posts;
create trigger trg_enforce_comments_disabled
  before insert or update of in_reply_to_post_id, root_post_id, author_uid on public.posts
  for each row execute function public.enforce_comments_disabled();

create or replace function public.enforce_comments_disabled_legacy() returns trigger
language plpgsql security definer set search_path='' as $$
declare v_author text; v_disabled text;
begin
  select author_uid, post_disable_comments into v_author, v_disabled
    from public.posts where id = new.post_id;
  if v_disabled='true'
     and coalesce(new.author_uid, new.user_id, new.author_id) is distinct from v_author then
    raise exception 'comments_disabled' using errcode='42501';
  end if;
  return new;
end $$;
revoke execute on function public.enforce_comments_disabled_legacy() from public, anon, authenticated;
drop trigger if exists trg_enforce_comments_disabled_legacy on public.comments;
create trigger trg_enforce_comments_disabled_legacy
  before insert on public.comments
  for each row execute function public.enforce_comments_disabled_legacy();

create or replace function public.set_post_comments_disabled(p_post_id text, p_disabled boolean)
returns boolean language plpgsql security definer set search_path='' as $$
declare v_author text;
begin
  select author_uid into v_author from public.posts where id = p_post_id for update;
  if v_author is null then raise exception 'post_not_found' using errcode='P0002'; end if;
  if v_author <> (auth.uid())::text then raise exception 'not_post_owner' using errcode='42501'; end if;
  update public.posts
     set post_disable_comments = case when p_disabled then 'true' else 'false' end
   where id = p_post_id;
  return p_disabled;
end $$;
revoke execute on function public.set_post_comments_disabled(text,boolean) from public, anon;
grant execute on function public.set_post_comments_disabled(text,boolean) to authenticated;
notify pgrst, 'reload schema';
