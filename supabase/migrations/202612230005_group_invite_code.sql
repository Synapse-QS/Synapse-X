-- chats.invite_code was never populated (no client field, default, or trigger), so every
-- group showed "invite link could not be loaded". Generate on insert + backfill existing.
create or replace function public.generate_group_invite_code()
returns text language sql volatile set search_path to 'public', 'pg_temp' as $$
  select substr(replace(gen_random_uuid()::text,'-','') || replace(gen_random_uuid()::text,'-',''), 1, 22)
$$;

create or replace function public.set_group_invite_code()
returns trigger language plpgsql set search_path to 'public', 'pg_temp' as $$
begin
  if coalesce(new.is_group,false) and nullif(btrim(new.invite_code),'') is null then
    new.invite_code := public.generate_group_invite_code();
  end if;
  return new;
end $$;

drop trigger if exists trg_chats_set_group_invite_code on public.chats;
create trigger trg_chats_set_group_invite_code
  before insert on public.chats
  for each row execute function public.set_group_invite_code();

update public.chats set invite_code = public.generate_group_invite_code()
where is_group and nullif(btrim(invite_code),'') is null;
