package com.evgarct.form.data.hermes

import android.util.Base64
import com.evgarct.form.BuildConfig
import com.evgarct.form.data.models.HermesFact
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Streams conversations with the owner's Hermes gateway over its OpenAI-compatible SSE endpoint
 * (same contract used by Moniq Android and Anqui Android).
 */
class HermesClient(
    private val baseUrl: String = BuildConfig.HERMES_URL,
    private val apiKey: String = BuildConfig.HERMES_KEY
) {
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    /** Agent turns run MCP tools and vision; keep the stream socket open up to 15 minutes. */
    private val streamHttp = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.MINUTES)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val jobHttp = streamHttp.newBuilder().readTimeout(20, TimeUnit.SECONDS).build()

    val configured: Boolean
        get() = baseUrl.isNotBlank() && apiKey.isNotBlank()

    sealed interface AgentEvent {
        data class Session(val id: String) : AgentEvent
        data class Delta(val text: String) : AgentEvent
        data class Tool(val label: String, val running: Boolean) : AgentEvent
        data class Failed(val message: String, val unreachable: Boolean = false) : AgentEvent
        data object Done : AgentEvent
    }

    enum class JobRun { STARTED, REJECTED, UNREACHABLE }

    /**
     * Asks Hermes to run one of its scheduled jobs now (its scheduler picks it up within a minute).
     * A run requested while the job is already working is kept and starts afterwards.
     */
    suspend fun runJob(jobId: String): JobRun = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(baseUrl.trimEnd('/') + "/api/jobs/$jobId/run")
            .header("Authorization", "Bearer $apiKey")
            .post(ByteArray(0).toRequestBody())
            .build()
        try {
            jobHttp.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful -> JobRun.STARTED
                    response.code in 400..499 && response.code != 408 && response.code != 429 -> JobRun.REJECTED
                    else -> JobRun.UNREACHABLE
                }
            }
        } catch (_: IOException) {
            JobRun.UNREACHABLE
        }
    }

    /**
     * Runs one streaming turn against Hermes. Hermes preserves session history server-side under
     * [sessionId], so only the first turn sends [systemPrompt]. Supports optional [imageJpeg].
     */
    fun ask(
        sessionId: String,
        firstTurn: Boolean,
        systemPrompt: String,
        message: String,
        imageJpeg: ByteArray? = null
    ): Flow<AgentEvent> = callbackFlow {
        if (!configured) {
            trySend(AgentEvent.Failed("Hermes is not configured in this build.", unreachable = false))
            close()
            awaitClose {}
            return@callbackFlow
        }

        val messages = JSONArray()
        if (firstTurn) {
            messages.put(JSONObject().put("role", "system").put("content", systemPrompt))
        }
        val userContent: Any = if (imageJpeg == null) {
            message
        } else {
            val encoded = Base64.encodeToString(imageJpeg, Base64.NO_WRAP)
            JSONArray()
                .put(JSONObject().put("type", "text").put("text", message))
                .put(
                    JSONObject()
                        .put("type", "image_url")
                        .put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$encoded"))
                )
        }
        messages.put(JSONObject().put("role", "user").put("content", userContent))

        val body = JSONObject()
            .put("model", "hermes-agent")
            .put("stream", true)
            .put("messages", messages)

        val request = Request.Builder()
            .url(baseUrl.trimEnd('/') + "/v1/chat/completions")
            .header("Authorization", "Bearer $apiKey")
            .header("Accept", "text/event-stream")
            .header("X-Hermes-Session-Id", sessionId)
            .post(body.toString().toRequestBody(jsonType))
            .build()

        val call = streamHttp.newCall(request)
        coroutineContext[Job]?.invokeOnCompletion { call.cancel() }

        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    val text = response.body?.string().orEmpty()
                    val errMsg = runCatching {
                        JSONObject(text).optJSONObject("error")?.optString("message")
                    }.getOrNull()
                    trySend(
                        AgentEvent.Failed(
                            errMsg?.takeIf { it.isNotBlank() } ?: "Hermes answered ${response.code}",
                            unreachable = false
                        )
                    )
                    return@use
                }

                response.header("X-Hermes-Session-Id")
                    ?.takeIf { it.isNotBlank() }
                    ?.let { trySend(AgentEvent.Session(it)) }

                val source = response.body?.source() ?: return@use
                var event = ""
                while (!source.exhausted()) {
                    val line = source.readUtf8Line() ?: break
                    when {
                        line.isEmpty() -> event = ""
                        line.startsWith("event:") -> event = line.substring(6).trim()
                        line.startsWith("data:") -> {
                            val data = line.substring(5).trim()
                            if (data == "[DONE]") break
                            val json = runCatching { JSONObject(data) }.getOrNull() ?: continue
                            if (event == "hermes.tool.progress") {
                                val label = json.optString("label").ifBlank { json.optString("tool") }
                                trySend(AgentEvent.Tool(label, json.optString("status") == "running"))
                                continue
                            }
                            json.optJSONObject("error")?.let { error ->
                                trySend(
                                    AgentEvent.Failed(
                                        error.optString("message", "Hermes could not finish the answer"),
                                        unreachable = false
                                    )
                                )
                            }
                            val delta = json.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("delta")
                            if (delta != null && !delta.isNull("content")) {
                                val content = delta.optString("content")
                                if (content.isNotEmpty()) trySend(AgentEvent.Delta(content))
                            }
                        }
                    }
                }
            }
            trySend(AgentEvent.Done)
        } catch (_: IOException) {
            if (!call.isCanceled()) {
                trySend(
                    AgentEvent.Failed(
                        "Hermes is unreachable. It answers only inside your Tailscale network.",
                        unreachable = true
                    )
                )
            }
        }
        close()
        awaitClose { call.cancel() }
    }.flowOn(Dispatchers.IO)

    companion object {
        /**
         * Splits a Hermes reply into clean prose and its optional trailing `::facts` table
         * (`Label | Value`, up to 6 rows). While streaming, hides a half-typed `::facts` marker.
         */
        fun splitFacts(raw: String, done: Boolean): Pair<String, List<HermesFact>> {
            val marker = raw.indexOf("::facts")
            val cleaned = { text: String ->
                text.replace("**", "")
                    .replace(Regex("(?m)^#+\\s*"), "")
                    .trim()
            }
            if (marker < 0) {
                val tail = raw.lastIndexOf("::")
                val visible = if (!done && tail >= 0 && raw.length - tail <= 7 && "::facts".startsWith(raw.substring(tail))) {
                    raw.substring(0, tail)
                } else {
                    raw
                }
                return cleaned(visible) to emptyList()
            }
            val facts = raw.substring(marker + 7)
                .lines()
                .mapNotNull { line ->
                    val parts = line.split('|', limit = 2)
                    if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                        HermesFact(
                            label = parts[0].trim().trim('-', '*', ' '),
                            value = parts[1].trim()
                        )
                    } else {
                        null
                    }
                }
            return cleaned(raw.substring(0, marker)) to facts.take(6)
        }

        enum class ToolCategory {
            WRITING_FORM,
            READING_NUTRITION,
            READING_WORKOUT,
            READING_BODY,
            READING_FORM,
            PREPARING_TOOLS,
            SEARCHING,
            RECALLING,
            VISION,
            WORKING
        }

        fun classifyTool(label: String): ToolCategory {
            val name = label.substringAfterLast("__").lowercase()
            return when {
                "vision" in name -> ToolCategory.VISION
                "form" in name && listOf("record", "create", "update", "upsert", "delete", "merge", "repeat", "plan", "post_").any { it in name } ->
                    ToolCategory.WRITING_FORM
                "food" in name || "product" in name || "meal" in name || "nutrient" in name ->
                    ToolCategory.READING_NUTRITION
                "workout" in name || "exercise" in name || "template" in name || "muscle" in name ->
                    ToolCategory.READING_WORKOUT
                "body" in name || "inbody" in name || "activity" in name ->
                    ToolCategory.READING_BODY
                "form" in name -> ToolCategory.READING_FORM
                "tool_describe" in name || "reading tool" in name -> ToolCategory.PREPARING_TOOLS
                "web" in name || "search" in name -> ToolCategory.SEARCHING
                "memory" in name || "hindsight" in name || "recall" in name -> ToolCategory.RECALLING
                else -> ToolCategory.WORKING
            }
        }
    }
}
