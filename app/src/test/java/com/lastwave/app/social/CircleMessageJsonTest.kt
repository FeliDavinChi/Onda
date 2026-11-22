package com.lastwave.app.social

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class CircleMessageJsonTest {
    private val message = """{"id":9007199254740993,"sender_id":"peer","body":"Hi!","created_at":"2026-11-29T00:00:00Z"}"""

    @Test fun decodesThreadWithoutRoundingBigintMessageIds() {
        val page = decodeCircleThread("""{"messages":[$message],"next_before":"9007199254740993","can_send":false}""")
        assertEquals(9007199254740993L, page.messages.single().id)
        assertEquals(9007199254740993L, page.nextBefore)
        assertFalse(page.canSend)
    }

    @Test fun decodesInboxPeerAndLatestMessage() {
        val page = decodeCircleInbox(
            """{"threads":[{"peer":{"id":"peer","username":"listener","display_name":"Listener"},"last_message":$message}],"next_before":null}""",
        )
        assertEquals("Listener", page.threads.single().peer.displayName)
        assertEquals(decodeCircleMessage(message), page.threads.single().lastMessage)
        assertNull(page.nextBefore)
    }

    @Test fun messageLengthCountsSupplementaryUnicodeCharactersOnce() {
        assertEquals(3, circleMessageLength("a🎵b"))
    }
}
