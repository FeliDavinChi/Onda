# Circle messages

Open **Circle → Messages** to see recent conversations, or choose **Message** on a friend’s profile to start one. Both accounts need a Circle profile and must follow each other before either can send. A message may contain up to 2,000 characters.

Unfollowing stops new messages and leaves past messages visible. Blocking hides the conversation from both people and stops new messages. History becomes visible again once neither account has the other blocked. Sending resumes when they follow each other again. Private listening sessions affect listening activity only.

The Android app checks for updates while a conversation is visible and refreshes the inbox when it opens. **Load earlier messages** requests the next page from the server. If sending fails while the conversation is open, **Retry** reuses the original send identifier so a lost response does not create a duplicate.

## Verify with two accounts

1. Sign in with two confirmed test accounts on separate devices and create both Circle profiles. Follow from A to B and open B’s conversation. The composer becomes available after B follows A and the conversation refreshes.
2. Send one message from each side. Check that both devices show the same order. Close and reopen the conversation from **Messages**.
3. Interrupt the network while sending. Reconnect and retry. Check the recipient sees at most one copy.
4. Unfollow on one device. Check both accounts can read the conversation and cannot send. Follow again, then block from one device. Refresh the conversation and inbox on both devices and check that the conversation is hidden.
5. Sign out with a conversation open. Verify no message or draft from the old account is shown after signing in with a different account.

For database authorization and pagination checks, use the [Circle SQL test](../supabase/tests/circle_messages.sql). Run hosted tests with a test project and two test accounts. [Backend setup](../supabase/README.md)
