package com.lastwave.app.social

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CircleMessagePagesTest {
    private val peer = SocialPerson("peer", "listener", "Listener")
    private fun message(id: Long) = CircleMessage(id, peer.id, "Message $id", "2026-11-29T00:00:00Z")

    @Test fun refreshMergesOverlapWithoutLosingAnOlderPage() {
        val state = CircleChatState(peer, listOf(message(10), message(9)), nextBefore = 9)
        val result = state.withMessagePage(CircleMessagePage(listOf(message(11), message(10)), 10, true), older = false)
        assertEquals(listOf(11L, 10L, 9L), result.messages.map { it.id })
        assertEquals(9L, result.nextBefore)
        assertTrue(result.canSend)
    }

    @Test fun nonOverlappingRefreshRestartsCursorInsteadOfSkippingMessages() {
        val state = CircleChatState(peer, listOf(message(10), message(9)))
        val result = state.withMessagePage(CircleMessagePage(listOf(message(20), message(19)), 19, true), older = false)
        assertEquals(listOf(20L, 19L), result.messages.map { it.id })
        assertEquals(19L, result.nextBefore)
    }

    @Test fun olderPageIsDeduplicatedAndCanExhaustHistory() {
        val state = CircleChatState(peer, listOf(message(10), message(9)), nextBefore = 9)
        val result = state.withMessagePage(CircleMessagePage(listOf(message(9), message(8)), null, true), older = true)
        assertEquals(listOf(10L, 9L, 8L), result.messages.map { it.id })
        assertNull(result.nextBefore)
    }
}
