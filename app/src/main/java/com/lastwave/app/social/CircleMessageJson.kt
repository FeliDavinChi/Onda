package com.lastwave.app.social

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

internal fun decodeCircleInbox(json: String): CircleInboxPage {
    val result = Json.parseToJsonElement(json).jsonObject
    return CircleInboxPage(
        threads = result.getValue("threads").jsonArray.map { entry ->
            val thread = entry.jsonObject
            val peer = thread.getValue("peer").jsonObject
            CircleThread(
                SocialPerson(peer.string("id"), peer.string("username"), peer.string("display_name")),
                thread.getValue("last_message").jsonObject.message(),
            )
        },
        nextBefore = result.cursor(),
    )
}

internal fun decodeCircleThread(json: String): CircleMessagePage {
    val result = Json.parseToJsonElement(json).jsonObject
    return CircleMessagePage(
        messages = result.getValue("messages").jsonArray.map { it.jsonObject.message() },
        nextBefore = result.cursor(),
        canSend = result.getValue("can_send").jsonPrimitive.content.toBooleanStrict(),
    )
}

internal fun decodeCircleMessage(json: String): CircleMessage = Json.parseToJsonElement(json).jsonObject.message()

private fun JsonObject.message() = CircleMessage(
    id = getValue("id").jsonPrimitive.long,
    senderId = string("sender_id"),
    body = string("body"),
    createdAt = string("created_at"),
)

private fun JsonObject.string(key: String): String = requireNotNull(getValue(key).jsonPrimitive.contentOrNull)

private fun JsonObject.cursor(): Long? = getValue("next_before").takeUnless { it == JsonNull }?.jsonPrimitive?.long
