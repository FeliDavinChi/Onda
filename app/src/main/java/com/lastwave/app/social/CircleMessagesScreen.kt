package com.lastwave.app.social

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.lastwave.app.ui.shell.FloatingNavDefaults
import kotlinx.coroutines.delay
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

@Composable
internal fun CircleInbox(
    state: CircleMessagingState,
    accountId: String,
    onFindPeople: () -> Unit,
    onOpen: (SocialPerson) -> Unit,
    onRefresh: () -> Unit,
    onLoadOlder: () -> Unit,
) {
    RefreshCircleMessages(intervalMillis = 30_000) { onRefresh() }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 24.dp,
            end = 24.dp,
            top = 16.dp,
            bottom = FloatingNavDefaults.contentBottomPadding(),
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val error = state.inboxError
        when {
            error != null -> item { CircleLoadError(error, state.inboxLoading, onRefresh) }
            !state.inboxLoaded -> item { Text("Loading messages…") }
            state.inbox.isEmpty() -> item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("No conversations yet", style = MaterialTheme.typography.titleLarge)
                    Text("Open the profile of someone you follow who follows you back, then tap Message.")
                    TextButton(onClick = onFindPeople) { Text("Find people") }
                }
            }
        }
        items(state.inbox, key = { it.peer.id }) { thread ->
            val lastMessage = thread.lastMessage
            val preview = if (lastMessage.senderId == accountId) "You: ${lastMessage.body}" else lastMessage.body
            val time = circleMessageTime(lastMessage.createdAt)
            ListItem(
                headlineContent = { Text(thread.peer.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(preview, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (time != null) Text(time, style = MaterialTheme.typography.labelSmall)
                    }
                },
                modifier = Modifier.clickable(role = Role.Button) { onOpen(thread.peer) },
            )
        }
        if (state.inboxNextBefore != null) {
            item {
                TextButton(
                    onClick = onLoadOlder,
                    enabled = !state.inboxLoading,
                ) { Text("Load older conversations") }
            }
        }
    }
}

@Composable
internal fun CircleChatScreen(
    chat: CircleChatState,
    accountId: String,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onLoadOlder: () -> Unit,
    onSend: (String) -> Boolean,
    onRetrySend: () -> Unit,
) {
    RefreshCircleMessages(intervalMillis = 15_000) { onRefresh() }
    val listState = rememberLazyListState()
    val newest = chat.messages.firstOrNull()
    var previousNewestId by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(newest?.id) {
        val wasAtLatestMessage = listState.layoutInfo.visibleItemsInfo
            .firstOrNull { it.index == listState.firstVisibleItemIndex }?.key == previousNewestId &&
            listState.firstVisibleItemScrollOffset == 0
        if (newest != null && (previousNewestId == null || newest.senderId == accountId || wasAtLatestMessage)) {
            listState.scrollToItem(0)
        }
        previousNewestId = newest?.id
    }

    val clearance = FloatingNavDefaults.contentBottomPadding()
    Column(
        Modifier.fillMaxSize()
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .padding(bottom = clearance)
            .consumeWindowInsets(PaddingValues(bottom = clearance))
            .imePadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back from conversation") }
            Column(Modifier.weight(1f)) {
                Text(chat.peer.displayName, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    "@${chat.peer.username}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onRefresh, enabled = !chat.loading) { Icon(Icons.Default.Refresh, "Refresh conversation") }
        }
        HorizontalDivider()
        val loadError = chat.error.takeIf { chat.pending == null }
        if (loadError != null) {
            CircleLoadError(loadError, chat.loading, onRefresh, Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (chat.messages.isEmpty()) {
                val status = when {
                    loadError != null -> null
                    chat.loaded -> "No messages yet"
                    else -> "Loading messages…"
                }
                if (status != null) {
                    Text(status, Modifier.align(Alignment.Center).padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                reverseLayout = true,
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom),
            ) {
                items(chat.messages, key = { it.id }) { message ->
                    CircleMessageBubble(message, outgoing = message.senderId == accountId)
                }
                if (chat.nextBefore != null) {
                    item {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            TextButton(onClick = onLoadOlder, enabled = !chat.loading) { Text("Load older messages") }
                        }
                    }
                }
            }
        }
        CircleMessageComposer(chat, onSend, onRetrySend)
    }
}

@Composable
private fun CircleMessageBubble(message: CircleMessage, outgoing: Boolean) {
    val colors = MaterialTheme.colorScheme
    val time = circleMessageTime(message.createdAt)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier.align(if (outgoing) Alignment.CenterEnd else Alignment.CenterStart)
                .widthIn(max = minOf(maxWidth * 0.84f, 560.dp)),
            color = if (outgoing) colors.primaryContainer else colors.surfaceContainerHigh,
            contentColor = if (outgoing) colors.onPrimaryContainer else colors.onSurface,
            shape = RoundedCornerShape(20.dp),
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SelectionContainer { Text(message.body, style = MaterialTheme.typography.bodyLarge) }
                if (time != null) Text(time, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun CircleMessageComposer(chat: CircleChatState, onSend: (String) -> Boolean, onRetrySend: () -> Unit) {
    // Message text is kept in memory, outside saved instance state.
    var draft by remember { mutableStateOf("") }
    val pending = chat.pending
    if (!chat.loaded && pending == null) return
    val trimmedDraft = draft.trim()
    val tooLong = circleMessageLength(trimmedDraft) > CIRCLE_MESSAGE_MAX_LENGTH
    HorizontalDivider()
    Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (chat.loaded && !chat.canSend) {
            Text("You can send messages once you follow each other.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (pending != null && !chat.sending) {
            Text(chat.error ?: "Message could not send.", color = MaterialTheme.colorScheme.error)
        }
        if (chat.canSend || pending != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = pending?.body ?: draft,
                    onValueChange = { draft = it },
                    modifier = Modifier.weight(1f),
                    label = { Text("Message") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    readOnly = pending != null || !chat.canSend,
                    maxLines = 4,
                    isError = tooLong,
                    supportingText = if (tooLong) {
                        { Text("Use $CIRCLE_MESSAGE_MAX_LENGTH characters or fewer.") }
                    } else null,
                )
                Button(
                    onClick = {
                        if (pending != null) {
                            onRetrySend()
                        } else if (onSend(trimmedDraft)) {
                            draft = ""
                        }
                    },
                    enabled = chat.canSend && !chat.loading && !chat.sending &&
                        (pending != null || (trimmedDraft.isNotEmpty() && !tooLong)),
                ) {
                    Text(when {
                        chat.sending -> "Sending…"
                        pending != null -> "Retry"
                        else -> "Send"
                    })
                }
            }
        }
    }
}

@Composable
private fun CircleLoadError(message: String, loading: Boolean, onRefresh: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(message, color = MaterialTheme.colorScheme.error)
        TextButton(onClick = onRefresh, enabled = !loading) { Text("Try again") }
    }
}

@Composable
private fun RefreshCircleMessages(intervalMillis: Long, onRefresh: (resumed: Boolean) -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val refresh by rememberUpdatedState(onRefresh)
    LaunchedEffect(lifecycle, intervalMillis) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            refresh(true)
            while (true) {
                delay(intervalMillis)
                refresh(false)
            }
        }
    }
}

@Composable
private fun circleMessageTime(createdAt: String): String? {
    val context = LocalContext.current
    return remember(createdAt, context) {
        try {
            DateUtils.formatDateTime(
                context,
                OffsetDateTime.parse(createdAt).toInstant().toEpochMilli(),
                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_SHOW_TIME,
            )
        } catch (_: DateTimeParseException) {
            null
        }
    }
}
