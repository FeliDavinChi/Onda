package com.lastwave.app.social

// An overlapping refresh can retain the already-loaded history. If new
// activity filled the entire page, replace the window so paging can fill the gap.
internal fun CircleChatState.withMessagePage(page: CircleMessagePage, older: Boolean): CircleChatState {
    val overlaps = page.messages.any { incoming -> messages.any { it.id == incoming.id } }
    val merge = older || overlaps
    val updated = if (merge) (page.messages + messages).distinctBy { it.id }.sortedByDescending { it.id }
        else page.messages
    return copy(
        messages = updated,
        nextBefore = if (!older && overlaps) nextBefore else page.nextBefore,
        canSend = page.canSend,
        loaded = true,
        error = null,
    )
}
