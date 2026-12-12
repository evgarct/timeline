package com.evgarct.form.data.models

import kotlinx.serialization.Serializable

@Serializable
data class HermesFact(
    val label: String,
    val value: String
)

@Serializable
data class HermesServerMessage(
    val blocks: List<kotlinx.serialization.json.JsonObject> = emptyList(),
    val ttl: Long? = null,
    val id: String,
    val role: String,
    val source: String = "chat",
    val title: String? = null,
    val body: String,
    val facts: List<HermesFact> = emptyList(),
    val relatedBatchId: String? = null,
    val relatedDate: String? = null,
    val readAt: String? = null,
    val createdAt: String = ""
)

@Serializable
data class HermesMessagesListResponse(
    val messages: List<HermesServerMessage> = emptyList(),
    val unreadCount: Int = 0
)

@Serializable
data class CreateHermesMessageRequest(
    val role: String,
    val source: String = "chat",
    val title: String? = null,
    val body: String,
    val facts: List<HermesFact> = emptyList(),
    val relatedDate: String? = null,
    val markRead: Boolean = true
)

@Serializable
data class HermesMessageSingleResponse(
    val message: HermesServerMessage
)

@Serializable
data class MarkHermesMessagesReadRequest(
    val action: String = "mark_read"
)

@Serializable
data class MarkHermesMessagesReadResponse(
    val markedCount: Int = 0
)
