package com.lastwave.app.social

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

internal class CircleMessagingController(
    private val repository: SocialRepository,
    private val scope: CoroutineScope,
) {
    private val mutableState = MutableStateFlow(CircleMessagingState())
    val state = mutableState.asStateFlow()
    private var inboxJob: Job? = null
    private var threadJob: Job? = null
    private var sendJob: Job? = null
    private var inboxGeneration = 0L
    private var chatGeneration = 0L

    fun reset(ownerId: String? = null) {
        invalidateInbox()
        closeChat()
        mutableState.value = CircleMessagingState(ownerId = ownerId)
    }

    fun invalidateInbox() {
        inboxGeneration++
        inboxJob?.cancel()
        mutableState.update { CircleMessagingState(ownerId = it.ownerId, chat = it.chat) }
    }

    fun openChat(peer: SocialPerson) {
        if (!hasOwner()) return
        closeChat()
        mutableState.update { it.copy(chat = CircleChatState(peer)) }
        refreshChat()
    }

    fun closeChat() {
        chatGeneration++
        threadJob?.cancel()
        sendJob?.cancel()
        mutableState.update { it.copy(chat = null) }
    }

    fun relationChanged(peer: SocialPerson, blocked: Boolean) {
        invalidateInbox()
        if (state.value.chat?.peer?.id != peer.id) return
        if (blocked) closeChat() else refreshChat()
    }

    fun refreshInbox() = loadInbox(older = false)

    fun loadOlderInbox() = loadInbox(older = true)

    private fun loadInbox(older: Boolean) {
        if (!hasOwner() || inboxJob?.isActive == true) return
        val current = state.value
        val cursor = if (older) current.inboxNextBefore ?: return else null
        val generation = ++inboxGeneration
        mutableState.update { it.copy(inboxLoading = true, inboxError = null) }
        inboxJob = scope.launch {
            try {
                var page = repository.circleInbox(cursor)
                val threads = page.threads.toMutableList()
                // Revalidate already-visible previews on refresh, including
                // older pages that may contain someone who just blocked us.
                while (!older && threads.size < current.inbox.size) {
                    val next = page.nextBefore ?: break
                    page = repository.circleInbox(next)
                    threads.addAll(page.threads)
                }
                if (generation != inboxGeneration) return@launch
                mutableState.update {
                    val visible = if (older) it.inbox + threads else threads
                    it.copy(inbox = visible.distinctBy { thread -> thread.peer.id },
                        inboxNextBefore = page.nextBefore, inboxLoaded = true)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (generation == inboxGeneration) {
                    mutableState.update {
                        it.copy(inbox = emptyList(), inboxNextBefore = null, inboxLoaded = false, inboxError = error.message)
                    }
                }
            } finally {
                if (generation == inboxGeneration) mutableState.update { it.copy(inboxLoading = false) }
            }
        }
    }

    fun refreshChat() = loadChat(older = false)

    fun loadOlderMessages() = loadChat(older = true)

    private fun loadChat(older: Boolean) {
        if (!hasOwner()) return
        val chat = state.value.chat ?: return
        if (chat.loading || chat.sending) return
        val cursor = if (older) chat.nextBefore ?: return else null
        val generation = chatGeneration
        updateChat(generation) { it.copy(loading = true, error = if (it.pending != null) it.error else null) }
        threadJob = scope.launch {
            try {
                val page = repository.circleThread(chat.peer.id, cursor)
                updateChat(generation) { current ->
                    current.withMessagePage(page, older).copy(error = current.error.takeIf { current.pending != null })
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (generation == chatGeneration && error is CircleMessageAccessException) invalidateInbox()
                updateChat(generation) {
                    it.copy(
                        messages = emptyList(), nextBefore = null, canSend = false, loaded = false,
                        error = error.message ?: "Messages could not load. Try again.",
                        pending = it.pending.takeUnless { error is CircleMessageAccessException },
                    )
                }
            } finally {
                updateChat(generation) { it.copy(loading = false) }
            }
        }
    }

    fun sendMessage(body: String): Boolean {
        val chat = state.value.chat ?: return false
        val text = body.trim()
        if (chat.pending != null || circleMessageLength(text) !in 1..CIRCLE_MESSAGE_MAX_LENGTH) return false
        return send(chat, CirclePendingMessage(text, UUID.randomUUID().toString()))
    }

    fun retryMessage() {
        val chat = state.value.chat ?: return
        val pending = chat.pending ?: return
        send(chat, pending)
    }

    private fun send(chat: CircleChatState, pending: CirclePendingMessage): Boolean {
        if (!hasOwner() || !chat.canSend || chat.sending || chat.loading) return false
        val generation = chatGeneration
        updateChat(generation) { it.copy(sending = true, error = null, pending = pending) }
        sendJob = scope.launch {
            try {
                repository.circleSend(chat.peer.id, pending.clientId, pending.body)
                updateChat(generation) { it.copy(pending = null) }
                if (generation == chatGeneration) invalidateInbox()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: CircleMessageAccessException) {
                updateChat(generation) { it.copy(canSend = false, pending = null, error = error.message) }
            } catch (error: Exception) {
                updateChat(generation) { it.copy(error = error.message ?: "Message could not send. Try again.") }
            } finally {
                updateChat(generation) { it.copy(sending = false) }
            }
            // A denied send can mean either a block or an unfollow. The read
            // endpoint applies the correct visibility rule for each case.
            if (generation == chatGeneration) refreshChat()
        }
        return true
    }

    private fun updateChat(generation: Long, transform: (CircleChatState) -> CircleChatState) {
        if (chatGeneration == generation) mutableState.update {
            it.copy(chat = it.chat?.let(transform))
        }
    }

    private fun hasOwner(): Boolean = repository.account.value?.id?.let { it == state.value.ownerId } == true
}
