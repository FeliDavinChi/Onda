package com.lastwave.app.social

internal const val CIRCLE_MESSAGE_MAX_LENGTH = 2_000

internal fun circleMessageLength(body: String): Int = body.codePointCount(0, body.length)

internal class CircleMessageAccessException : IllegalStateException("This conversation is unavailable.")

data class CircleMessage(val id: Long, val senderId: String, val body: String, val createdAt: String)
data class CircleThread(val peer: SocialPerson, val lastMessage: CircleMessage)

internal data class CircleInboxPage(val threads: List<CircleThread>, val nextBefore: Long?)
internal data class CircleMessagePage(
    val messages: List<CircleMessage>,
    val nextBefore: Long?,
    val canSend: Boolean,
)
