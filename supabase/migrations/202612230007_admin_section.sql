-- In-app admin section (admin branch): server-enforced RPCs, only users.is_admin callers.
create or replace function public._synapse_require_admin() returns text
language plpgsql security definer set search_path='' as $$
declare v_uid text := (auth.uid())::text; v_admin boolean;
begin
  if v_uid is null then raise exception 'unauthenticated' using errcode='42501'; end if;
  select is_admin into v_admin from public.users where uid = v_uid;
  if coalesce(v_admin,false) is not true then raise exception 'not_admin' using errcode='42501'; end if;
  return v_uid;
end $$;
revoke execute on function public._synapse_require_admin() from public, anon, authenticated;

create or replace function public.admin_me() returns boolean
language sql security definer set search_path='' as $$
  select coalesce((select is_admin from public.users where uid=(auth.uid())::text), false)
$$;
revoke execute on function public.admin_me() from public, anon;
grant execute on function public.admin_me() to authenticated;

create or replace function public.admin_list_users(p_search text default '')
returns table(uid text, username text, display_name text, avatar text,
              verify boolean, account_premium boolean, is_admin boolean, banned boolean)
language plpgsql security definer set search_path='' as $$
begin
  perform public._synapse_require_admin();
  return query select u.uid, u.username, u.display_name, u.avatar,
    coalesce(u.verify,false), coalesce(u.account_premium,false),
    coalesce(u.is_admin,false), coalesce(u.banned,false)
  from public.users u
  where coalesce(p_search,'')='' or u.username ilike '%'||p_search||'%'
     or u.display_name ilike '%'||p_search||'%'
  order by u.created_at desc nulls last limit 100;
end $$;
revoke execute on function public.admin_list_users(text) from public, anon;
grant execute on function public.admin_list_users(text) to authenticated;

create or replace function public.admin_set_user_flag(p_uid text, p_flag text, p_value boolean)
returns boolean language plpgsql security definer set search_path='' as $$
begin
  perform public._synapse_require_admin();
  if p_flag not in ('verify','account_premium','is_admin','banned') then
    raise exception 'bad_flag' using errcode='22023'; end if;
  execute format('update public.users set %I=$1 where uid=$2', p_flag) using p_value, p_uid;
  if not found then raise exception 'user_not_found' using errcode='P0002'; end if;
  return p_value;
end $$;
revoke execute on function public.admin_set_user_flag(text,text,boolean) from public, anon;
grant execute on function public.admin_set_user_flag(text,text,boolean) to authenticated;

create or replace function public.admin_list_reports()
returns table(id text, kind text, reporter_id text, target_id text, reason text, created_at timestamptz)
language plpgsql security definer set search_path='' as $$
begin
  perform public._synapse_require_admin();
  return query
    select r.id::text,'post',r.reporter_id::text,r.post_id::text,r.reason,r.created_at from public.post_reports r
    union all
    select r.id::text,'user',r.reporter_id::text,r.reported_id::text,r.reason,r.created_at from public.user_reports r
    union all
    select r.id::text,coalesce(r.target_type,'report'),r.reporter_id::text,r.target_id::text,r.reason,r.created_at from public.reports r
    order by created_at desc nulls last limit 100;
end $$;
revoke execute on function public.admin_list_reports() from public, anon;
grant execute on function public.admin_list_reports() to authenticated;

create or replace function public.admin_delete_post(p_post_id text)
returns boolean language plpgsql security definer set search_path='' as $$
begin
  perform public._synapse_require_admin();
  update public.posts set is_deleted=true, deleted_at=now() where id=p_post_id;
  return found;
end $$;
revoke execute on function public.admin_delete_post(text) from public, anon;
grant execute on function public.admin_delete_post(text) to authenticated;

create or replace function public.admin_dismiss_report(p_kind text, p_id text)
returns boolean language plpgsql security definer set search_path='' as $$
begin
  perform public._synapse_require_admin();
  if p_kind='post' then delete from public.post_reports where id::text=p_id;
  elsif p_kind='user' then delete from public.user_reports where id::text=p_id;
  else delete from public.reports where id::text=p_id; end if;
  return found;
end $$;
revoke execute on function public.admin_dismiss_report(text,text) from public, anon;
grant execute on function public.admin_dismiss_report(text,text) to authenticated;

create or replace function public.admin_syra_stats()
returns table(total bigint, replied bigint, failed bigint)
language plpgsql security definer set search_path='' as $$
begin
  perform public._synapse_require_admin();
  return query select count(*),
    count(*) filter (where event ilike '%repl%' or event ilike '%success%' or event ilike '%done%'),
    count(*) filter (where event ilike '%fail%' or event ilike '%error%' or data::text ilike '%error%')
  from public.syra_trigger_log;
end $$;
revoke execute on function public.admin_syra_stats() from public, anon;
grant execute on function public.admin_syra_stats() to authenticated;
notify pgrst, 'reload schema';
