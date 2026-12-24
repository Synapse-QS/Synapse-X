create or replace function public.admin_list_payment_requests()
returns setof public.premium_payment_requests language plpgsql security definer set search_path=public as $$
begin perform public._synapse_require_admin();
  return query select * from public.premium_payment_requests order by created_at desc limit 100; end $$;
create or replace function public.admin_set_premium_tier(p_user_id uuid, p_tier text, p_active boolean)
returns void language plpgsql security definer set search_path=public as $$
begin perform public._synapse_require_admin();
  insert into public.synapse_plus_subscriptions(user_id,is_active,tier,starts_at,expires_at,activated_by,updated_at,notes)
  values(p_user_id,p_active,p_tier,now(),now()+interval '1 month',auth.uid(),now(),'admin grant')
  on conflict(user_id) do update set is_active=excluded.is_active,tier=excluded.tier,expires_at=excluded.expires_at,activated_by=auth.uid(),updated_at=now();
  update public.users set account_premium=p_active where uid=p_user_id::text;
end $$;
create or replace function public.admin_stats()
returns json language plpgsql security definer set search_path=public as $$
declare result json;
begin perform public._synapse_require_admin();
  select json_build_object(
    'users',(select count(*) from public.users),
    'posts',(select count(*) from public.posts where coalesce(is_deleted,false)=false),
    'live_spaces',(select count(*) from public.echo_rooms),
    'calls',(select count(*) from public.call_sessions),
    'pending_payments',(select count(*) from public.premium_payment_requests where status='pending'),
    'reports',(select count(*) from public.reports)
  ) into result; return result; end $$;
create or replace function public.admin_end_space(p_room_id uuid)
returns void language plpgsql security definer set search_path=public as $$
begin perform public._synapse_require_admin();
  delete from public.echo_rooms where id=p_room_id; end $$;
revoke all on function public.admin_list_payment_requests() from public;
revoke all on function public.admin_set_premium_tier(uuid,text,boolean) from public;
revoke all on function public.admin_stats() from public;
revoke all on function public.admin_end_space(uuid) from public;
grant execute on function public.admin_list_payment_requests() to authenticated;
grant execute on function public.admin_set_premium_tier(uuid,text,boolean) to authenticated;
grant execute on function public.admin_stats() to authenticated;
grant execute on function public.admin_end_space(uuid) to authenticated;
