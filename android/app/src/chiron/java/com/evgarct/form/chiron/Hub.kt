package com.evgarct.form.chiron

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import com.evgarct.form.FormApp
import com.evgarct.form.R
import com.evgarct.form.core.network.ApiException
import com.evgarct.form.data.models.*
import com.evgarct.form.data.repository.ActivityDataState
import com.evgarct.form.ui.hermes.*
import com.evgarct.form.ui.nutrition.NutritionViewModel
import com.evgarct.form.work.MealPhotoUploadWorker
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString

internal class Hub : ViewModel() {
    val app = FormApp.instance
    private val texts
        get() = app.localized()

    val settings = app.settings
    val prefs = app.appPreferences
    lateinit var food: NutritionViewModel
    lateinit var chat: HermesChatViewModel
    val snack = SnackbarHostState()
    var tab by mutableStateOf(Tab.Day)
    var profileReturnTab = Tab.Day
        private set

    fun openProfile() {
        if (tab != Tab.Profile) profileReturnTab = tab
        tab = Tab.Profile
    }

    var today by mutableStateOf(LocalDate.now())
    var minute by mutableIntStateOf(LocalTime.now().toSecondOfDay() / 60)
    var date by mutableStateOf(today)
    var targets by mutableStateOf(goals(prefs, settings))
    var dictation by mutableStateOf("")
    var chatOpen by mutableStateOf(false)
    /** Centre of the dock's Hermes orb in root coordinates: the chat grows out of it. */
    var chatOrigin by mutableStateOf(androidx.compose.ui.geometry.Offset.Unspecified)
    var goalsOpen by mutableStateOf(false)
    var reminders by mutableStateOf(false)
    var capture by mutableStateOf<Launch?>(null)
    var add by mutableStateOf<Slot?>(null)
    var edit by mutableStateOf<FoodEntry?>(null)
    var viewer by mutableStateOf<Slot?>(null)
    var selected by mutableStateOf<Slot?>(null)
    var offline by mutableStateOf(false)
    var stage by mutableIntStateOf(0)
    var failed by mutableStateOf(false)
    var closed by mutableStateOf(settings.getString("closed", null))
    var skipped by mutableStateOf(settings.getString("skip", null))
    var hidden by mutableStateOf(settings.getString("hidden", null))
    var asking by mutableStateOf(false)
    private val held = mutableSetOf<String>()
    var outbox by
        mutableStateOf(
            runCatching {
                    app.apiClient.json.decodeFromString<List<FoodEntry>>(
                        settings.getString("outbox", null) ?: "[]"
                    )
                }
                .getOrDefault(emptyList())
        )
    private val lock = Mutex()
    private var retry: Job? = null
    private var sync: Job? = null
    private val zone
        get() = TimeZone.getDefault()

    fun dayEntries(day: LocalDate) =
        app.nutritionCache.stateFor(day.at()).entries +
            outbox.filter {
                it.occurredAt.let { stamp ->
                    java.time.Instant.parse(stamp).atZone(zone.toZoneId()).toLocalDate() == day
                }
            }

    private val remoteSteps = mutableStateMapOf<LocalDate, Long>()

    fun steps(day: LocalDate) =
        (app.activityCache.stateFor(day, targets[5]).data as? ActivityDataState.Value)?.steps
            ?: prefs.getCachedSteps(day.toString())?.first
            ?: remoteSteps[day]

    fun send(text: String, jpeg: ByteArray? = null) {
        val sum = NutritionReportSummary.fromEntries(dayEntries(date))
        chat.send(
            text,
            HermesScreenContext(
                tab.name,
                texts.getString(tab.title),
                "locale=" +
                    Locale.getDefault().toLanguageTag() +
                    "; kcal, protein, fat, carbs, fiber=" +
                    sum.values() +
                    "; goals (+ steps, active kcal)=" +
                    targets,
                date.toString(),
            ),
            jpeg,
        )
    }

    fun openMeal(slot: Slot) {
        selected = slot
        tab = Tab.Food
    }

    val deleting = mutableStateListOf<String>()

    fun remove(e: FoodEntry, day: LocalDate) {
        if (e.id in deleting) return
        deleting.add(e.id)
        viewModelScope.launch {
            if (
                snack.showSnackbar(
                    texts.getString(R.string.ch_removed),
                    texts.getString(R.string.food_capture_undo),
                    duration = SnackbarDuration.Short,
                ) != SnackbarResult.ActionPerformed
            ) {
                app.nutritionRepository
                    .deleteEntry(e.id)
                    .onSuccess { app.nutritionCache.applyOptimisticRemove(day.at(), zone, e.id) }
                    .onFailure { warn() }
            }
            deleting.remove(e.id)
        }
    }

    fun repeat(slot: Slot) {
        if (slot.meal != MealType.SNACK)
            return food.repeatMealFromYesterday(slot.meal, date.at(slot.start))
        val target = date
        viewModelScope.launch {
            val yesterday =
                app.nutritionRepository.getEntries(target.minusDays(1).at(), zone).getOrElse {
                    warn()
                    return@launch
                }
            val rows = yesterday.filter { Slot.resolve(it.mealType, it.occurredAt) == slot }
            if (rows.isEmpty()) snack.showSnackbar(texts.getString(R.string.nutrition_repeat_empty))
            else rows.forEach { food.repeatEntry(it, target.at(slot.start + 5)) }
        }
    }

    fun camera(slot: Slot = Slot.now(minute)) {
        capture = Launch("camera", slot.meal, date = date)
    }

    fun closeDay() {
        closed = date.toString()
        settings.edit().putString("closed", closed).apply()
    }

    fun dismiss(id: String) {
        hidden = id
        settings.edit().putString("hidden", id).apply()
    }

    fun warn() {
        viewModelScope.launch { snack.showSnackbar(texts.getString(R.string.ch_save_error)) }
    }

    private fun store(rows: List<FoodEntry>) {
        outbox = rows
        settings.edit().putString("outbox", app.apiClient.json.encodeToString(rows)).apply()
    }

    fun record(
        product: NutritionProduct,
        quantity: FoodQuantity,
        slot: Slot,
        undo: Boolean = false,
    ) {
        val stamp =
            date.at(
                if (slot.meal == MealType.SNACK) slot.start + 5
                else if (date == today) minute else slot.start
            )
        val entry =
            FoodEntry(
                id = UUID.randomUUID().toString(),
                occurredAt = stamp.toInstant().toString(),
                timezone = zone.id,
                productId = product.id,
                mealType = slot.meal,
                quantity = quantity,
                productSnapshot =
                    FoodProductSnapshot(
                        product.name,
                        product.brand,
                        product.scaledNutrients(quantity),
                    ),
            )
        if (undo) held.add(entry.id)
        store(outbox + entry)
        openMeal(slot)
        viewModelScope.launch {
            if (
                undo &&
                    snack.showSnackbar(
                        texts.getString(R.string.ch_synced),
                        texts.getString(R.string.food_capture_undo),
                        duration = SnackbarDuration.Short,
                    ) == SnackbarResult.ActionPerformed
            ) {
                held.remove(entry.id)
                store(outbox - entry)
            } else {
                held.remove(entry.id)
                flush()
            }
        }
    }

    private suspend fun flush(): Boolean = lock.withLock {
        for (entry in outbox.toList()) {
            if (entry.id in held) continue
            val stamp = java.util.Date.from(java.time.Instant.parse(entry.occurredAt))
            val tz = TimeZone.getTimeZone(entry.timezone)
            val res =
                app.nutritionRepository.recordEntry(
                    entry.productId,
                    entry.mealType,
                    entry.quantity,
                    stamp,
                    tz,
                    idempotencyKey = entry.id,
                )
            val error = res.exceptionOrNull()
            if (error == null) {
                app.nutritionCache.applyOptimisticUpsert(stamp, tz, res.getOrThrow())
                store(outbox - entry)
            } else if (error is ApiException && error.code in listOf(400, 403, 404, 422)) {
                store(outbox - entry)
                warn()
            } else {
                failed = true
                if (retry?.isActive != true)
                    retry = viewModelScope.launch {
                        var backoff = 2000L
                        while (outbox.isNotEmpty()) {
                            delay(backoff)
                            flush()
                            backoff = (backoff * 2).coerceAtMost(60000)
                        }
                        failed = false
                    }
                break
            }
        }
        outbox.all { it.id in held }
    }

    fun refresh(force: Boolean = false) {
        if (stage != 0 && sync?.isActive == true) return
        sync?.cancel()
        val day = date
        sync = viewModelScope.launch {
            if (force) stage = 1
            failed = false
            val sent = flush()
            if (app.mealPhotoQueueStore.snapshot().isNotEmpty()) MealPhotoUploadWorker.enqueue(app)
            if (force) stage = 2
            app.nutritionCache.refresh(day.at(), force = force)
            ensureActive()
            if (force) stage = 3
            app.activityCache.refresh(day, targets[5], force)
            if (app.activityCache.stateFor(day, targets[5]).data !is ActivityDataState.Value) {
                app.activityRepository.getHistory(day, day).getOrNull()?.firstOrNull()?.let {
                    remoteSteps[day] = it.steps
                }
            }
            ensureActive()
            if (force) stage = 4
            val pictures = food.pollPendingPhotoBatches(day.at())
            ensureActive()
            if (force) stage = 5
            val messages = chat.syncFeed(chatOpen)
            ensureActive()
            failed =
                !sent ||
                    !pictures ||
                    !messages ||
                    app.nutritionCache.stateFor(day.at()).error != null
            if (force) {
                stage = if (failed) -1 else 6
                delay(600)
                stage = 0
            }
            if (day != date) refresh()
        }
    }

    fun tick() {
        closed = settings.getString("closed", null)
        skipped = settings.getString("skip", null)
        val now = LocalDateTime.now()
        minute = now.toLocalTime().toSecondOfDay() / 60
        if (today != now.toLocalDate()) {
            food.refresh(today.at(), force = true)
            if (date == today) date = now.toLocalDate()
            today = now.toLocalDate()
        }
    }
}

@Composable
internal fun Connect(h: Hub) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current
    LaunchedEffect(lifecycle, h.date) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            h.tick()
            h.refresh()
            var seconds = 0
            while (isActive) {
                delay(5000)
                seconds += 5
                h.tick()
                if (seconds % 300 == 0) h.refresh()
                else if (h.stage == 0) {
                    if (seconds % 25 == 0 && !h.chat.thinking) h.chat.refreshFeed(h.chatOpen)
                    if (
                        h.food.remotePhotoBatchesByDate[h.date.toString()].orEmpty().any {
                            it.isPending
                        }
                    )
                        h.food.pollPendingPhotoBatches(h.date.at())
                }
            }
        }
    }
    val manager = remember { context.getSystemService(ConnectivityManager::class.java) }
    val scope = rememberCoroutineScope()
    DisposableEffect(manager) {
        h.offline =
            manager
                .getNetworkCapabilities(manager.activeNetwork)
                ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) != true
        val callback =
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    scope.launch {
                        if (h.offline) {
                            h.offline = false
                            h.refresh(true)
                        }
                    }
                }

                override fun onLost(network: Network) {
                    scope.launch { h.offline = true }
                }
            }
        manager.registerDefaultNetworkCallback(callback)
        onDispose { manager.unregisterNetworkCallback(callback) }
    }
}
