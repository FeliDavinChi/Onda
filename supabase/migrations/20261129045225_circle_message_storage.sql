-- Each message belongs to exactly two profiles. The message ID also orders both read APIs.
create table private.circle_messages (
 id bigint generated always as identity primary key,
 sender_id uuid not null references public.profiles(id) on delete cascade,
 recipient_id uuid not null references public.profiles(id) on delete cascade,
 client_id uuid not null,
 body text not null check (char_length(body) between 1 and 2000),
 created_at timestamptz not null default clock_timestamp(),
 unique (sender_id, client_id),
 check (sender_id <> recipient_id)
);

create index circle_messages_sender_recipient_idx on private.circle_messages (sender_id, recipient_id, id desc);
create index circle_messages_recipient_sender_idx on private.circle_messages (recipient_id, sender_id, id desc);

-- The auth-scoped RPCs own access. RLS also denies access to roles granted the table by mistake.
alter table private.circle_messages enable row level security;
revoke all on table private.circle_messages from public, anon, authenticated, service_role;
revoke all on sequence private.circle_messages_id_seq from public, anon, authenticated, service_role;
