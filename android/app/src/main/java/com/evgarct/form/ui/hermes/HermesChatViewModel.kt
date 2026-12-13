package com.evgarct.form.ui.hermes

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.evgarct.form.FormApp
import com.evgarct.form.data.hermes.HermesClient
import com.evgarct.form.data.models.HermesFact
import com.evgarct.form.data.models.HermesServerMessage
import com.evgarct.form.data.models.MealPhotoBatch
import com.evgarct.form.ui.nutrition.capture.formatMealDateIso
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Date
import java.util.TimeZone
import java.util.UUID

data class HermesUiMessage(
    val blocks: List<kotlinx.serialization.json.JsonObject> = emptyList(),
    val ttl: Long? = null,
    val id: String,
    val mine: Boolean,
    val source: String,
    val title: String? = null,
    val text: String,
    val facts: List<HermesFact> = emptyList(),
    val relatedDate: String? = null,
    val relatedBatchId: String? = null,
    val createdAt: String = "",
    val hasAttachment: Boolean = false,
    val done: Boolean = true,
    val failed: Boolean = false
)

data class HermesScreenContext(
    val tabKey: String,
    val eyebrow: String,
    val summary: String,
    val dateIso: String
)

class HermesChatViewModel : ViewModel() {

    private val hermesClient = FormApp.instance.hermesClient
    private val messageRepo = FormApp.instance.hermesMessageRepository
    private val photoRepo = FormApp.instance.mealPhotoRepository
    private val nutritionCache = FormApp.instance.nutritionCache
    private val activityCache = FormApp.instance.activityCache

    val messages = mutableStateListOf<HermesUiMessage>()
    var unreadCount by mutableStateOf(0)
        private set
    var latestUnreadPreview by mutableStateOf<String?>(null)
        private set
    var clarificationBatches by mutableStateOf<List<MealPhotoBatch>>(emptyList())
        private set

    var thinking by mutableStateOf(false)
        private set
    var activeTool by mutableStateOf<HermesClient.Companion.ToolCategory?>(null)
        private set
    var unreachable by mutableStateOf(false)
        private set
    var loadingHistory by mutableStateOf(false)
        private set

    val hermesConfigured: Boolean
        get() = hermesClient.configured

    private var hermesSession: String? = null
    private var activeTurn: Job? = null
    private var contextInjectedForSession: String? = null

    fun refreshFeed(markRead: Boolean = false) = viewModelScope.launch { syncFeed(markRead) }

    suspend fun syncFeed(markRead: Boolean = false): Boolean {
        if (messages.isEmpty()) loadingHistory = true
        val result = messageRepo.listMessages(limit = 60).onSuccess { res ->
            mergeServerMessages(res.messages)
            unreadCount = if (markRead) 0 else res.unreadCount
            latestUnreadPreview = if (markRead || res.unreadCount == 0) {
                null
            } else {
                res.messages.lastOrNull { it.role == "assistant" && it.readAt == null }?.body
            }
            if (markRead && res.unreadCount > 0) {
                messageRepo.markAllRead()
            }
        }
        photoRepo.listBatches(status = "needs_clarification", limit = 5).onSuccess { batches ->
            clarificationBatches = batches
        }
        loadingHistory = false
        return result.isSuccess
    }

    private fun mergeServerMessages(serverList: List<HermesServerMessage>) {
        // Local turns keep their ids once the server echoes them back, and stay until it does, so
        // list keys are stable: a sync never removes and re-inserts a bubble on screen.
        // The newest server copy with the same role and text is the echo of a local turn.
        val merged = serverList.map { s ->
            HermesUiMessage(
                id = s.id,
                blocks = s.blocks,
                ttl = s.ttl,
                mine = s.role == "user",
                source = s.source,
                title = s.title,
                text = s.body,
                facts = s.facts,
                relatedDate = s.relatedDate,
                relatedBatchId = s.relatedBatchId,
                createdAt = s.createdAt,
                done = true,
                failed = false
            )
        }.toMutableList()
        val pending = mutableListOf<HermesUiMessage>()
        messages.filter { it.id.startsWith("local-") }.forEach { local ->
            val i = if (!local.done) -1 else merged.indexOfLast {
                !it.id.startsWith("local-") && it.mine == local.mine &&
                    it.text.trim() == local.text.trim()
            }
            if (i < 0) pending += local
            else merged[i] = merged[i].copy(id = local.id, hasAttachment = local.hasAttachment)
        }
        val next = merged + pending
        if (next == messages.toList()) return
        messages.clear()
        messages.addAll(next)
    }

    fun send(
        question: String,
        screenContext: HermesScreenContext?,
        attachedImageJpeg: ByteArray? = null
    ) {
        val text = question.trim()
        if ((text.isEmpty() && attachedImageJpeg == null) || thinking) return
        val displayQuestion = text.ifEmpty { "Разбери это фото" }

        val localUserId = "local-u-${UUID.randomUUID()}"
        val answerId = "local-a-${UUID.randomUUID()}"

        messages += HermesUiMessage(
            id = localUserId,
            mine = true,
            source = "chat",
            text = displayQuestion,
            hasAttachment = attachedImageJpeg != null,
            done = true
        )

        thinking = true
        activeTool = null
        unreachable = false

        // Persist user turn in Form's server history (best effort)
        viewModelScope.launch {
            messageRepo.saveChatMessage(
                role = "user",
                body = displayQuestion,
                relatedDate = screenContext?.dateIso
            )
        }

        activeTurn = viewModelScope.launch {
            val raw = StringBuilder()
            var failure: String? = null
            var hitUnreachable = false

            fun publish(done: Boolean) {
                val (body, facts) = HermesClient.splitFacts(raw.toString(), done)
                val uiMsg = HermesUiMessage(
                    id = answerId,
                    mine = false,
                    source = "chat",
                    text = body,
                    facts = if (done) facts else emptyList(),
                    relatedDate = screenContext?.dateIso,
                    done = done,
                    failed = failure != null && done
                )
                val idx = messages.indexOfFirst { it.id == answerId }
                if (idx >= 0) messages[idx] = uiMsg else messages += uiMsg
            }

            val firstTurn = hermesSession == null
            val sid = hermesSession
                ?: "api-form-${UUID.randomUUID().toString().replace("-", "").take(16)}"
                    .also { hermesSession = it }

            val outgoing = buildOutgoingPrompt(displayQuestion, screenContext, sid)

            hermesClient.ask(
                sessionId = sid,
                firstTurn = firstTurn,
                systemPrompt = HERMES_BRIEF,
                message = outgoing,
                imageJpeg = attachedImageJpeg
            ).collect { ev ->
                when (ev) {
                    is HermesClient.AgentEvent.Session -> hermesSession = ev.id
                    is HermesClient.AgentEvent.Tool -> {
                        activeTool = if (ev.running) HermesClient.classifyTool(ev.label) else activeTool
                    }
                    is HermesClient.AgentEvent.Delta -> {
                        raw.append(ev.text)
                        if (raw.isNotBlank()) {
                            thinking = false
                            publish(done = false)
                        }
                    }
                    is HermesClient.AgentEvent.Failed -> {
                        failure = ev.message
                        hitUnreachable = ev.unreachable
                    }
                    HermesClient.AgentEvent.Done -> Unit
                }
            }

            thinking = false
            activeTool = null
            unreachable = hitUnreachable

            if (raw.isBlank()) {
                failure = failure ?: "Hermes sent an empty answer. Try again."
                raw.append(failure)
            }
            publish(done = true)

            if (failure == null) {
                val (body, facts) = HermesClient.splitFacts(raw.toString(), done = true)
                if (body.isNotBlank()) {
                    messageRepo.saveChatMessage(
                        role = "assistant",
                        body = body,
                        facts = facts,
                        relatedDate = screenContext?.dateIso
                    )
                }
                // Refresh Form caches immediately so any edits Hermes performed appear behind the chat.
                val today = Date()
                val tz = TimeZone.getDefault()
                nutritionCache.refresh(today, tz, force = true)
                activityCache.refresh(LocalDate.now(), FormApp.instance.appPreferences.stepGoal, force = true)
            }
        }
    }

    private fun buildOutgoingPrompt(
        userText: String,
        screenContext: HermesScreenContext?,
        sessionId: String
    ): String {
        val sb = StringBuilder()
        if (contextInjectedForSession != sessionId) {
            contextInjectedForSession = sessionId
            val tz = TimeZone.getDefault().id
            val todayIso = formatMealDateIso(Date(), TimeZone.getDefault())
            sb.append("[Form Android · today ").append(todayIso).append(" · tz ").append(tz)
            if (screenContext != null) {
                sb.append(" · open screen: ").append(screenContext.eyebrow)
                if (screenContext.summary.isNotBlank()) {
                    sb.append(" (").append(screenContext.summary).append(")")
                }
            }
            sb.append("]\n")

            // Give Hermes awareness of recent background Form reports so the user can say "поправь сыр на 50 г".
            val recentReports = messages
                .filter { !it.mine && it.source != "chat" }
                .takeLast(3)
            if (recentReports.isNotEmpty()) {
                sb.append("[Recent Form background reports already shown above in this chat:\n")
                recentReports.forEach { r ->
                    sb.append("- ").append(r.title ?: r.source)
                    if (!r.relatedDate.isNullOrBlank()) sb.append(" (").append(r.relatedDate).append(")")
                    sb.append(": ").append(r.text.take(260)).append("\n")
                }
                sb.append("]\n")
            }
            sb.append("\n")
        }
        sb.append(userText)
        return sb.toString()
    }

    fun answerClarification(batchId: String, answer: String) {
        viewModelScope.launch {
            photoRepo.answerClarification(batchId, answer).onSuccess {
                clarificationBatches = clarificationBatches.filterNot { it.id == batchId }
                messages += HermesUiMessage(
                    id = "clarify-${UUID.randomUUID()}",
                    mine = true,
                    source = "chat",
                    text = answer,
                    done = true
                )
            }
        }
    }

    fun newChat() {
        activeTurn?.cancel()
        thinking = false
        activeTool = null
        unreachable = false
        hermesSession = null
        contextInjectedForSession = null
        // Clear interactive chat turns while keeping background Form reports intact.
        messages.removeAll { it.source == "chat" }
        viewModelScope.launch {
            messageRepo.clearChatHistory()
        }
    }

    companion object {
        const val HERMES_BRIEF =
            "You are Hermes answering inside the Form Android fitness & nutrition app chat, not Telegram. " +
                "Reply in the language of the user's message. Use clean plain text: no markdown bold/headings, no raw tables, no internal UUIDs. " +
                "Keep answers concise and actionable (1 to 5 short sentences). " +
                "You have full access to Form MCP tools (form_*) for nutrition, products, workouts, exercises, activity, body composition (InBody), and timeline events. " +
                "Follow the nutrition-journal skill rules whenever logging or editing food (separate items, DB-first, canonical keys, fiber). " +
                "When concrete numbers help (calories, macros, weights, workout stats, InBody deltas), end the reply with a block starting with a line containing only ::facts followed by at most 6 lines in the format Label | Value."
    }
}
