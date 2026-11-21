package com.lastwave.app.social

data class CirclePendingMessage(val body: String, internal val clientId: String)

data class CircleChatState(
    val peer: SocialPerson,
    val messages: List<CircleMessage> = emptyList(),
    val nextBefore: Long? = null,
    val canSend: Boolean = false,
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val sending: Boolean = false,
    val error: String? = null,
    val pending: CirclePendingMessage? = null,
)

data class CircleMessagingState(
    val ownerId: String? = null,
    val inbox: List<CircleThread> = emptyList(),
    val inboxNextBefore: Long? = null,
    val inboxLoaded: Boolean = false,
    val inboxLoading: Boolean = false,
    val inboxError: String? = null,
    val chat: CircleChatState? = null,
)
