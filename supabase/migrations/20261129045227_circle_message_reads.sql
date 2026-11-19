create function private.circle_message_inbox(p_before bigint) returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare
 viewer uuid := auth.uid();
 page_size constant integer := 40;
 result jsonb;
begin
 if viewer is null then
  raise exception 'Sign in required' using errcode = '42501';
 end if;

 with latest_by_peer as (
  select participant.peer_id, max(participant.id) as id
  from (
   select recipient_id as peer_id, id from private.circle_messages where sender_id = viewer
   union all
   select sender_id as peer_id, id from private.circle_messages where recipient_id = viewer
  ) participant
  group by participant.peer_id
 ), page as (
  -- Apply the cursor after finding each peer's latest message so older previews cannot repeat.
  select peer_id, id, row_number() over (order by id desc) as position
  from latest_by_peer
  where (p_before is null or id < p_before) and not private.blocked(viewer, peer_id)
  order by id desc
  limit page_size + 1
 )
 select jsonb_build_object(
  'threads', coalesce(jsonb_agg(jsonb_build_object(
   'peer', jsonb_build_object('id', peer.id, 'username', peer.username, 'display_name', peer.display_name),
   'last_message', jsonb_build_object('id', message.id, 'sender_id', message.sender_id,
    'body', message.body, 'created_at', message.created_at)
  ) order by page.id desc) filter (where page.position <= page_size), '[]'::jsonb),
  'next_before', case when count(*) > page_size then min(page.id) filter (where page.position <= page_size) end
 ) into result
 from page
 join public.profiles peer on peer.id = page.peer_id
 join private.circle_messages message on message.id = page.id;

 return result;
end; $$;

create function private.circle_message_thread(p_peer uuid, p_before bigint) returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare
 viewer uuid := auth.uid();
 page_size constant integer := 40;
 result jsonb;
begin
 if viewer is null then
  raise exception 'Sign in required' using errcode = '42501';
 end if;
 if p_peer is null or p_peer = viewer or private.blocked(viewer, p_peer)
  or not exists (select 1 from public.profiles where id = p_peer) then
  raise exception 'This conversation is unavailable' using errcode = '42501';
 end if;

 with message_ids as (
  (select id from private.circle_messages
   where sender_id = viewer and recipient_id = p_peer and (p_before is null or id < p_before)
   order by id desc limit page_size + 1)
  union all
  (select id from private.circle_messages
   where recipient_id = viewer and sender_id = p_peer and (p_before is null or id < p_before)
   order by id desc limit page_size + 1)
  order by id desc limit page_size + 1
 ), page as (
  select id, row_number() over (order by id desc) as position from message_ids
 )
 select jsonb_build_object(
  'messages', coalesce(jsonb_agg(jsonb_build_object('id', message.id, 'sender_id', message.sender_id,
   'body', message.body, 'created_at', message.created_at) order by message.id desc)
   filter (where page.position <= page_size), '[]'::jsonb),
  'next_before', case when count(*) > page_size then min(page.id) filter (where page.position <= page_size) end,
  'can_send', private.follows_user(viewer, p_peer) and private.follows_user(p_peer, viewer)
 ) into result
 from page join private.circle_messages message on message.id = page.id;

 return result;
end; $$;

create function public.circle_message_inbox(p_before bigint default null) returns jsonb
language sql stable security invoker set search_path = '' as $$
 select private.circle_message_inbox(p_before);
$$;

create function public.circle_message_thread(p_peer uuid, p_before bigint default null) returns jsonb
language sql stable security invoker set search_path = '' as $$
 select private.circle_message_thread(p_peer, p_before);
$$;

revoke all on function private.circle_message_inbox(bigint), private.circle_message_thread(uuid, bigint),
 public.circle_message_inbox(bigint), public.circle_message_thread(uuid, bigint) from public, anon, service_role;
grant execute on function private.circle_message_inbox(bigint), private.circle_message_thread(uuid, bigint),
 public.circle_message_inbox(bigint), public.circle_message_thread(uuid, bigint) to authenticated;
