-- Run as the database owner after the social and Circle messaging migrations.
begin;

insert into auth.users(id) values
 ('00000000-0000-0000-0000-000000000101'),
 ('00000000-0000-0000-0000-000000000102'),
 ('00000000-0000-0000-0000-000000000103');

set local role authenticated;
select set_config('request.jwt.claim.sub', '00000000-0000-0000-0000-000000000101', true);
select public.setup_profile('circle_test_alice', 'Alice');
select set_config('request.jwt.claim.sub', '00000000-0000-0000-0000-000000000102', true);
select public.setup_profile('circle_test_bob', 'Bob');
select public.set_follow('00000000-0000-0000-0000-000000000101', true);
select set_config('request.jwt.claim.sub', '00000000-0000-0000-0000-000000000103', true);
select public.setup_profile('circle_test_carol', 'Carol');

select set_config('request.jwt.claim.sub', '00000000-0000-0000-0000-000000000101', true);
do $$
declare bob constant uuid := '00000000-0000-0000-0000-000000000102';
begin
 if public.circle_message_thread(bob) is distinct from
   '{"messages":[],"next_before":null,"can_send":false}'::jsonb then
  raise exception 'One-way follow did not return an empty read-only thread';
 end if;
 begin
  perform public.circle_message_send(bob, gen_random_uuid(), 'One-way follow');
  raise exception 'One-way follow permitted send';
 exception when insufficient_privilege then null;
 end;
 begin
  perform id from private.circle_messages;
  raise exception 'Authenticated role can read the message table directly';
 exception when insufficient_privilege then null;
 end;
 begin
  insert into private.circle_messages(sender_id, recipient_id, client_id, body)
  values (auth.uid(), bob, gen_random_uuid(), 'Direct insert');
  raise exception 'Authenticated role can write the message table directly';
 exception when insufficient_privilege then null;
 end;
end $$;

select public.set_follow('00000000-0000-0000-0000-000000000102', true);
do $$
declare
 bob constant uuid := '00000000-0000-0000-0000-000000000102';
 client_id constant uuid := '10000000-0000-0000-0000-000000000101';
 message jsonb;
begin
 message := public.circle_message_send(bob, client_id, E' \tHello, Bob!\r\n ');
 if message->>'sender_id' is distinct from auth.uid()::text
  or message->>'body' is distinct from 'Hello, Bob!'
  or jsonb_typeof(message->'id') is distinct from 'number'
  or (message->>'created_at')::timestamptz is null then
  raise exception 'Send did not return the saved id, sender, normalized body and timestamp';
 end if;
 if public.circle_message_send(bob, client_id, 'Hello, Bob!') is distinct from message
  or public.circle_message_thread(bob)->'messages' is distinct from jsonb_build_array(message) then
  raise exception 'Retry did not reuse the original message';
 end if;
 begin
  perform public.circle_message_send(bob, client_id, 'Changed body');
  raise exception 'Reusing a client ID with a different body succeeded';
 exception when unique_violation then null;
 end;
 begin
  perform public.circle_message_send(bob, gen_random_uuid(), E'\t\n ');
  raise exception 'Whitespace-only text was accepted';
 exception when invalid_parameter_value then null;
 end;
 begin
  perform public.circle_message_send(bob, gen_random_uuid(), repeat('x', 2001));
  raise exception 'Text over 2,000 characters was accepted';
 exception when invalid_parameter_value then null;
 end;
end $$;

select set_config('request.jwt.claim.sub', '00000000-0000-0000-0000-000000000103', true);
do $$
declare
 alice constant uuid := '00000000-0000-0000-0000-000000000101';
 bob constant uuid := '00000000-0000-0000-0000-000000000102';
begin
 if public.circle_message_inbox() is distinct from '{"threads":[],"next_before":null}'::jsonb
  or public.circle_message_thread(alice) is distinct from
   '{"messages":[],"next_before":null,"can_send":false}'::jsonb
  or public.circle_message_thread(bob) is distinct from
   '{"messages":[],"next_before":null,"can_send":false}'::jsonb then
  raise exception 'An outsider can see messages from a thread they did not participate in';
 end if;
 begin
  perform public.circle_message_thread(auth.uid());
  raise exception 'A user could open a thread with themself';
 exception when insufficient_privilege then null;
 end;
 begin
  perform public.circle_message_thread('00000000-0000-0000-0000-000000000199');
  raise exception 'A user could open a thread with a missing peer';
 exception when insufficient_privilege then null;
 end;
end $$;

select public.set_follow('00000000-0000-0000-0000-000000000101', true);
select set_config('request.jwt.claim.sub', '00000000-0000-0000-0000-000000000101', true);
select public.set_follow('00000000-0000-0000-0000-000000000103', true);
do $$ begin
 begin
  perform public.circle_message_send('00000000-0000-0000-0000-000000000103',
   '10000000-0000-0000-0000-000000000101', 'Hello, Bob!');
  raise exception 'Reusing a client ID with an eligible different peer succeeded';
 exception when unique_violation then null;
 end;
end $$;

select set_config('request.jwt.claim.sub', '00000000-0000-0000-0000-000000000102', true);
do $$
declare
 alice constant uuid := '00000000-0000-0000-0000-000000000101';
 reply jsonb;
 thread jsonb;
 inbox jsonb;
begin
 reply := public.circle_message_send(alice, '10000000-0000-0000-0000-000000000101', repeat('x', 2000));
 thread := public.circle_message_thread(alice);
 inbox := public.circle_message_inbox();
 if char_length(reply->>'body') is distinct from 2000
  or thread->'can_send' is distinct from 'true'::jsonb
  or jsonb_array_length(thread->'messages') is distinct from 2
  or thread #> '{messages,0}' is distinct from reply
  or thread #>> '{messages,1,body}' is distinct from 'Hello, Bob!'
  or jsonb_array_length(inbox->'threads') is distinct from 1
  or inbox #> '{threads,0,peer}' is distinct from
   jsonb_build_object('id', alice, 'username', 'circle_test_alice', 'display_name', 'Alice')
  or inbox #> '{threads,0,last_message}' is distinct from reply then
  raise exception 'Recipient could not read or reply to a two-way thread and see the latest inbox preview';
 end if;
end $$;

select public.set_follow('00000000-0000-0000-0000-000000000101', false);
do $$
declare
 alice constant uuid := '00000000-0000-0000-0000-000000000101';
 thread jsonb := public.circle_message_thread(alice);
begin
 if thread->'can_send' is distinct from 'false'::jsonb
  or jsonb_array_length(thread->'messages') is distinct from 2
  or jsonb_array_length(public.circle_message_inbox()->'threads') is distinct from 1 then
  raise exception 'Unfollowing did not preserve history with sending disabled';
 end if;
 begin
  perform public.circle_message_send(alice, gen_random_uuid(), 'After unfollow');
  raise exception 'Unfollowing did not stop sending';
 exception when insufficient_privilege then null;
 end;
end $$;

select public.set_block('00000000-0000-0000-0000-000000000101', true);
do $$
declare alice constant uuid := '00000000-0000-0000-0000-000000000101';
begin
 if public.circle_message_inbox() is distinct from '{"threads":[],"next_before":null}'::jsonb then
  raise exception 'Blocker can see a blocked conversation in the inbox';
 end if;
 begin
  perform public.circle_message_thread(alice);
  raise exception 'Blocker can read a blocked conversation';
 exception when insufficient_privilege then null;
 end;
 begin
  perform public.circle_message_send(alice, gen_random_uuid(), 'After blocking');
  raise exception 'Blocker can send a message to a blocked peer';
 exception when insufficient_privilege then null;
 end;
end $$;

select set_config('request.jwt.claim.sub', '00000000-0000-0000-0000-000000000101', true);
do $$
declare bob constant uuid := '00000000-0000-0000-0000-000000000102';
begin
 if public.circle_message_inbox() is distinct from '{"threads":[],"next_before":null}'::jsonb then
  raise exception 'Blocked recipient can see a blocked conversation in the inbox';
 end if;
 begin
  perform public.circle_message_thread(bob);
  raise exception 'Blocked recipient can read a blocked conversation';
 exception when insufficient_privilege then null;
 end;
 begin
  perform public.circle_message_send(bob, '10000000-0000-0000-0000-000000000101', 'Hello, Bob!');
  raise exception 'Blocked recipient can retrieve a previous message through an idempotent retry';
 exception when insufficient_privilege then null;
 end;
end $$;

select set_config('request.jwt.claim.sub', '00000000-0000-0000-0000-000000000102', true);
select public.set_block('00000000-0000-0000-0000-000000000101', false);
do $$
declare thread jsonb := public.circle_message_thread('00000000-0000-0000-0000-000000000101');
begin
 if jsonb_array_length(thread->'messages') is distinct from 2
  or thread->'can_send' is distinct from 'false'::jsonb then
  raise exception 'Unblocking did not restore history or unexpectedly restored mutual follows';
 end if;
end $$;

reset role;
set local role anon;
-- Keep the prior subject to ensure the role grant itself denies execution.
do $$ begin
 begin
  perform public.circle_message_inbox();
  raise exception 'Anonymous role could execute the inbox RPC';
 exception when insufficient_privilege then null;
 end;
 begin
  perform public.circle_message_thread('00000000-0000-0000-0000-000000000101');
  raise exception 'Anonymous role could execute the thread RPC';
 exception when insufficient_privilege then null;
 end;
 begin
  perform public.circle_message_send('00000000-0000-0000-0000-000000000101', gen_random_uuid(), 'Anonymous');
  raise exception 'Anonymous role could execute the send RPC';
 exception when insufficient_privilege then null;
 end;
end $$;

reset role;
set local role authenticated;
select set_config('request.jwt.claim.sub', '', true);
do $$ begin
 begin
  perform public.circle_message_inbox();
  raise exception 'Authenticated role without a subject could read the inbox';
 exception when insufficient_privilege then null;
 end;
end $$;

reset role;
-- Seed many eligible peers without changing the default SQL API contract.
insert into auth.users(id)
select ('00000000-0000-0000-0000-' || lpad(n::text, 12, '0'))::uuid
from generate_series(201, 243) n;

insert into public.profiles(id, username, display_name)
select id, 'circle_test_' || right(id::text, 3), 'Paging fixture'
from auth.users
where id between '00000000-0000-0000-0000-000000000201' and '00000000-0000-0000-0000-000000000243';

insert into public.follows(follower_id, following_id)
select '00000000-0000-0000-0000-000000000101', id
from public.profiles where username ~ '^circle_test_2[0-9][0-9]$'
union all
select id, '00000000-0000-0000-0000-000000000101'
from public.profiles where username ~ '^circle_test_2[0-9][0-9]$';

set local role authenticated;
select set_config('request.jwt.claim.sub', '00000000-0000-0000-0000-000000000101', true);
do $$
declare
 carol constant uuid := '00000000-0000-0000-0000-000000000103';
 older_page jsonb;
 first_page jsonb;
 cursor_id bigint;
 n integer;
 ids bigint[];
begin
 -- A thread with an old and a new message must appear only at its latest message ID.
 perform public.circle_message_send(carol, gen_random_uuid(), 'Carol initial message');
 for n in 201..243 loop
  perform public.circle_message_send(('00000000-0000-0000-0000-' || lpad(n::text, 12, '0'))::uuid,
   gen_random_uuid(), 'Inbox paging message');
 end loop;
 for n in 1..43 loop
  perform public.circle_message_send(carol, gen_random_uuid(), 'Carol message ' || n);
 end loop;

 first_page := public.circle_message_thread(carol);
 cursor_id := (first_page->>'next_before')::bigint;
 older_page := public.circle_message_thread(carol, cursor_id);
 if jsonb_array_length(first_page->'messages') is distinct from 40
  or cursor_id is distinct from (first_page #>> '{messages,39,id}')::bigint
  or jsonb_array_length(older_page->'messages') is distinct from 4
  or older_page->'next_before' is distinct from 'null'::jsonb
  or first_page #>> '{messages,0,body}' is distinct from 'Carol message 43'
  or older_page #>> '{messages,3,body}' is distinct from 'Carol initial message' then
  raise exception 'Thread paging skipped or repeated messages, or returned an invalid cursor';
 end if;
 select array_agg((message->>'id')::bigint order by position)
 into ids
 from jsonb_array_elements((first_page->'messages') || (older_page->'messages')) with ordinality item(message, position);
 if exists (select 1 from generate_subscripts(ids, 1) i where ids[i] <= ids[i + 1]) then
  raise exception 'Thread pages did not produce strictly descending IDs';
 end if;

 first_page := public.circle_message_inbox();
 cursor_id := (first_page->>'next_before')::bigint;
 older_page := public.circle_message_inbox(cursor_id);
 if jsonb_array_length(first_page->'threads') is distinct from 40
  or cursor_id is distinct from (first_page #>> '{threads,39,last_message,id}')::bigint
  or jsonb_array_length(older_page->'threads') is distinct from 5
  or older_page->'next_before' is distinct from 'null'::jsonb
  or first_page #>> '{threads,0,peer,id}' is distinct from carol::text
  or first_page #>> '{threads,0,last_message,body}' is distinct from 'Carol message 43' then
  raise exception 'Inbox paging skipped or repeated threads, or selected an outdated preview';
 end if;
 select array_agg((thread #>> '{last_message,id}')::bigint order by position)
 into ids
 from jsonb_array_elements((first_page->'threads') || (older_page->'threads')) with ordinality item(thread, position);
 if exists (select 1 from generate_subscripts(ids, 1) i where ids[i] <= ids[i + 1]) then
  raise exception 'Inbox pages did not produce strictly descending preview IDs';
 end if;
end $$;

select 'Circle messaging checks passed' as result;
rollback;
