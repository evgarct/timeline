package com.evgarct.form.data.repository

import com.evgarct.form.core.network.ApiClient
import com.evgarct.form.data.models.CreateHermesMessageRequest
import com.evgarct.form.data.models.HermesFact
import com.evgarct.form.data.models.HermesMessageSingleResponse
import com.evgarct.form.data.models.HermesMessagesListResponse
import com.evgarct.form.data.models.HermesServerMessage
import com.evgarct.form.data.models.MarkHermesMessagesReadRequest
import com.evgarct.form.data.models.MarkHermesMessagesReadResponse
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class HermesMessageRepository(
    private val apiClient: ApiClient
) {
    @OptIn(ExperimentalSerializationApi::class)
    private val requestJson = Json(apiClient.json) {
        explicitNulls = false
    }

    suspend fun listMessages(limit: Int = 60): Result<HermesMessagesListResponse> = runCatching {
        val raw = apiClient.get("/api/hermes/messages", mapOf("limit" to limit.toString()))
        apiClient.json.decodeFromString<HermesMessagesListResponse>(raw)
    }

    suspend fun saveChatMessage(
        role: String,
        body: String,
        facts: List<HermesFact> = emptyList(),
        relatedDate: String? = null
    ): Result<HermesServerMessage> = runCatching {
        val payload = requestJson.encodeToString(
            CreateHermesMessageRequest(
                role = role,
                source = "chat",
                body = body,
                facts = facts,
                relatedDate = relatedDate,
                markRead = true
            )
        )
        val raw = apiClient.postJson("/api/hermes/messages", payload)
        apiClient.json.decodeFromString<HermesMessageSingleResponse>(raw).message
    }

    suspend fun markAllRead(): Result<Int> = runCatching {
        val payload = requestJson.encodeToString(MarkHermesMessagesReadRequest())
        val raw = apiClient.patchJson("/api/hermes/messages", payload)
        apiClient.json.decodeFromString<MarkHermesMessagesReadResponse>(raw).markedCount
    }

    suspend fun clearChatHistory(): Result<Unit> = runCatching {
        apiClient.delete("/api/hermes/messages?scope=chat")
        Unit
    }
}
