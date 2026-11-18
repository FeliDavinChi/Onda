create function private.circle_message_send(p_peer uuid, p_client_id uuid, p_body text) returns jsonb
language plpgsql volatile security definer set search_path = '' as $$
declare
 viewer uuid := auth.uid();
 message_body text := regexp_replace(p_body, '^[[:space:]]+|[[:space:]]+$', '', 'g');
 message private.circle_messages%rowtype;
begin
 if viewer is null then
  raise exception 'Sign in required' using errcode = '42501';
 end if;
 if p_peer is null or p_peer = viewer then
  raise exception 'This conversation is unavailable' using errcode = '42501';
 end if;
 if p_client_id is null then
  raise exception 'A client message ID is required' using errcode = '22023';
 end if;
 if message_body is null or char_length(message_body) not between 1 and 2000 then
  raise exception 'Messages must contain 1 to 2,000 characters' using errcode = '22023';
 end if;

 -- Match set_follow and set_block so the eligibility check and write serialize with revocation.
 perform pg_catalog.pg_advisory_xact_lock(1869505633, 1);
 if private.blocked(viewer, p_peer)
  or not private.follows_user(viewer, p_peer)
  or not private.follows_user(p_peer, viewer) then
  raise exception 'This conversation is unavailable' using errcode = '42501';
 end if;

 -- Check eligibility before reading a prior result so retry cannot reveal blocked history.
 select * into message from private.circle_messages where sender_id = viewer and client_id = p_client_id;
 if found then
  if message.recipient_id is distinct from p_peer or message.body is distinct from message_body then
   raise exception 'This client message ID has already been used' using errcode = '23505';
  end if;
 else
  insert into private.circle_messages(sender_id, recipient_id, client_id, body)
  values (viewer, p_peer, p_client_id, message_body)
  returning * into message;
 end if;

 return jsonb_build_object('id', message.id, 'sender_id', message.sender_id,
  'body', message.body, 'created_at', message.created_at);
end; $$;

create function public.circle_message_send(p_peer uuid, p_client_id uuid, p_body text) returns jsonb
language sql volatile security invoker set search_path = '' as $$
 select private.circle_message_send(p_peer, p_client_id, p_body);
$$;

revoke all on function private.circle_message_send(uuid, uuid, text), public.circle_message_send(uuid, uuid, text)
 from public, anon, service_role;
grant execute on function private.circle_message_send(uuid, uuid, text), public.circle_message_send(uuid, uuid, text)
 to authenticated;
