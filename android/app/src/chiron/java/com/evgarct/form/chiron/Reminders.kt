package com.evgarct.form.chiron

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.TimePickerDialog
import android.content.*
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.*
import com.evgarct.form.FormApp
import com.evgarct.form.R
import com.evgarct.form.data.models.*
import com.evgarct.form.ui.nutrition.capture.captureMealLabelRes
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.launch

internal enum class Channel(val key: String, val title: Int, val priority: Int) {
    Meal("meal_windows", R.string.ch_reminders, 3),
    Hermes("hermes", R.string.hermes_title, 4),
    Photo("photo_processing", R.string.ch_processing, 2),
    Evening("evening_check", R.string.ch_evening, 3),
    Summary("day_summary", R.string.ch_summary, 1),
}

internal val windows = listOf(Slot.Breakfast, Slot.Lunch, Slot.Dinner)

private fun Context.window(i: Int) =
    settings.getInt("window$i", windows.getOrNull(i)?.start ?: 1350)

internal fun quiet(minute: Int, from: Int, to: Int) =
    if (from > to) minute >= from || minute < to else minute in from until to

private fun Context.enabled(channel: Channel) = settings.getBoolean(channel.key, true)

private fun Context.allowed(channel: Channel): Boolean {
    if (
        !settings.contains("profile") ||
            !enabled(channel) ||
            !NotificationManagerCompat.from(this).areNotificationsEnabled()
    )
        return false
    val current = LocalTime.now().toSecondOfDay() / 60
    if (
        quiet(current, settings.getInt("night", 1380), settings.getInt("wake", 450)) &&
            channel != Channel.Photo
    )
        return false
    return !ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
}

internal fun setupReminders(ctx: Context) {
    val manager = ctx.getSystemService(NotificationManager::class.java)
    Channel.entries.forEach {
        manager.createNotificationChannel(
            NotificationChannel(it.key, ctx.getString(it.title), it.priority)
        )
    }
    val work = WorkManager.getInstance(ctx)
    work.enqueueUniquePeriodicWork(
        "chiron-inbox",
        ExistingPeriodicWorkPolicy.KEEP,
        PeriodicWorkRequestBuilder<ReminderWorker>(15, TimeUnit.MINUTES).addTag("chiron").build(),
    )
    repeat(4) { schedule(ctx, it) }
}

private fun schedule(ctx: Context, i: Int) {
    val now = ZonedDateTime.now()
    val minute = ctx.window(i)
    val today = now.toLocalDate().atTime(minute / 60, minute % 60).atZone(now.zone)
    val next = if (today > now) today else today.plusDays(1)
    val request =
        OneTimeWorkRequestBuilder<ReminderWorker>()
            .addTag("chiron")
            .setInputData(workDataOf("index" to i, "date" to next.toLocalDate().toString()))
            .setInitialDelay(Duration.between(now, next).toMillis(), TimeUnit.MILLISECONDS)
            .build()
    WorkManager.getInstance(ctx)
        .enqueueUniqueWork(
            "chiron-window-$i-${next.toLocalDate()}",
            ExistingWorkPolicy.REPLACE,
            request,
        )
}

internal fun Context.openIntent(route: String, id: Int): PendingIntent =
    PendingIntent.getActivity(
        this,
        id,
        Intent(this, ChironActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .setData(Uri.parse("chiron://" + route)),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

private fun Context.respond(
    id: Int,
    action: String,
    batch: String? = null,
    answer: String? = null,
    inline: Boolean = false,
): PendingIntent {
    val intent =
        Intent(this, ReminderAction::class.java)
            .setAction(action)
            .putExtra("id", id)
            .putExtra("batch", batch)
            .putExtra("answer", answer)
            .putExtra("day", LocalDate.now().toString())
    val flags =
        if (inline && Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE
        else if (inline) 0 else PendingIntent.FLAG_IMMUTABLE
    return PendingIntent.getBroadcast(
        this,
        31 * id + (answer?.hashCode() ?: 0),
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or flags,
    )
}

private fun Context.notification(
    channel: Channel,
    route: String,
    id: Int,
): NotificationCompat.Builder {
    val symbol =
        if (channel == Channel.Hermes || channel == Channel.Photo) R.drawable.ic_stat_hermes
        else R.drawable.ic_stat_chiron
    val public =
        NotificationCompat.Builder(this, channel.key)
            .setSmallIcon(symbol)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.ch_public))
            .build()
    return NotificationCompat.Builder(this, channel.key)
        .setSmallIcon(symbol)
        .setColor(0xFFB5603C.toInt())
        .setGroup("chiron")
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setPublicVersion(public)
        .setAutoCancel(true)
        .setContentIntent(openIntent(route, id))
}

class ReminderAction : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra("id", -1)
        val day = intent.getStringExtra("day") ?: return
        if (day != LocalDate.now().toString() || !context.settings.contains("profile")) return
        val nm = context.getSystemService(NotificationManager::class.java)
        when (intent.action) {
            "close" -> {
                context.settings.edit().putString("closed", day).apply()
                nm.cancelAll()
                if (context.allowed(Channel.Summary)) {
                    val summary =
                        NutritionReportSummary.fromEntries(
                            FormApp.instance.appPreferences.getCachedEntries(day).orEmpty()
                        )
                    val b =
                        context
                            .notification(Channel.Summary, "export?date=$day", 50)
                            .setContentTitle(context.getString(R.string.ch_closed))
                    if (summary.calories > 0)
                        b.setContentText(
                            num(summary.calories) +
                                " " +
                                context.getString(R.string.ch_kcal) +
                                " · " +
                                num(summary.protein) +
                                " " +
                                context.getString(R.string.ch_g)
                        )
                    nm.notify(50, b.build())
                }
            }
            "skip" ->
                windows.getOrNull(id)?.let {
                    context.settings.edit().putString("skip", "$day-$it").apply()
                }
            "answer" -> {
                val batch = intent.getStringExtra("batch") ?: return
                val answer =
                    intent.getStringExtra("answer")
                        ?: RemoteInput.getResultsFromIntent(intent)
                            ?.getCharSequence("reply")
                            ?.toString()
                            ?.trim()
                        ?: return
                if (answer.isBlank()) return
                WorkManager.getInstance(context)
                    .enqueue(
                        OneTimeWorkRequestBuilder<ReminderWorker>()
                            .addTag("chiron")
                            .setInputData(
                                workDataOf(
                                    "batch" to batch,
                                    "answer" to answer.take(500),
                                    "date" to day,
                                )
                            )
                            .build()
                    )
            }
        }
        nm.cancel(id)
    }
}

class ZoneChange : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_TIMEZONE_CHANGED && context.settings.contains("profile"))
            setupReminders(context)
    }
}

class ReminderWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {
    private val ctx = context.localized()

    override suspend fun doWork(): Result {
        if (!ctx.settings.contains("profile")) return Result.success()
        val app = FormApp.instance
        val day = LocalDate.now()
        val manager = ctx.getSystemService(NotificationManager::class.java)
        val batch = inputData.getString("batch")
        if (batch != null) {
            val reply = inputData.getString("answer") ?: return Result.failure()
            if (app.mealPhotoRepository.answerClarification(batch, reply).isFailure)
                return if (runAttemptCount < 3) Result.retry() else Result.failure()
            app.hermesMessageRepository.saveChatMessage(
                "user",
                reply,
                relatedDate = inputData.getString("date"),
            )
            return Result.success()
        }
        val i = inputData.getInt("index", -1)
        if (i >= 0) {
            schedule(ctx, i)
            val channel = if (i == 3) Channel.Evening else Channel.Meal
            val key = "sent$i"
            if (
                inputData.getString("date") != day.toString() ||
                    !ctx.allowed(channel) ||
                    ctx.settings.getString(key, null) == day.toString() ||
                    ctx.settings.getString("closed", null) == day.toString() ||
                    LocalTime.now().toSecondOfDay() / 60 - ctx.window(i) !in 0..15
            )
                return Result.success()
            val meal = windows.getOrNull(i) ?: Slot.Dinner
            if (i < 3) {
                val batches =
                    app.mealPhotoRepository.listBatchesForDate(day.toString()).getOrNull()
                        ?: return Result.success()
                if (
                    batches.any { it.parsedMealType == meal.meal } ||
                        app.mealPhotoQueueStore.snapshot().any {
                            it.mealDate == day.toString() && it.parsedMealType == meal.meal
                        }
                )
                    return Result.success()
            }
            val route = "camera?meal=" + meal.meal.name.lowercase()
            val b =
                ctx.notification(channel, route, i)
                    .setContentTitle(
                        if (i == 3) ctx.getString(R.string.ch_close)
                        else ctx.getString(meal.label) + " · " + clock(meal.end)
                    )
                    .addAction(0, ctx.getString(R.string.ch_camera), ctx.openIntent(route, i))
                    .setTimeoutAfter(5400000)
            if (i == 3) b.addAction(0, ctx.getString(R.string.ch_done), ctx.respond(i, "close"))
            else
                b.setContentText(ctx.getString(R.string.ch_remind))
                    .addAction(0, ctx.getString(R.string.ch_ate), ctx.respond(i, "ate"))
                    .addAction(0, ctx.getString(R.string.ch_skip), ctx.respond(i, "skip"))
            if (ctx.allowed(channel)) {
                manager.notify(i, b.build())
                ctx.settings.edit().putString(key, day.toString()).apply()
            }
            return Result.success()
        }
        val attempt = inputData.getInt("photoAttempt", -1)
        if (attempt < 0) app.activityCache.refresh(day, app.appPreferences.stepGoal, force = true)
        if (!NotificationManagerCompat.from(ctx).areNotificationsEnabled()) return Result.success()
        val batches =
            app.mealPhotoRepository.listBatchesForDate(day.toString()).getOrNull()
                ?: return Result.success()
        if (
            attempt in 0..15 &&
                (app.mealPhotoQueueStore.snapshot().isNotEmpty() || batches.any { it.isProcessing })
        )
            checkPhotoSoon(ctx, attempt + 1)
        for (b in batches) {
            val slot = windows.indexOfFirst { it.meal == b.parsedMealType }
            if (slot >= 0) manager.cancel(slot)
            photoStatus(ctx, b)
        }
        val window = day.toString() + Slot.now(LocalTime.now().toSecondOfDay() / 60)
        if (ctx.allowed(Channel.Hermes) && ctx.settings.getString("lastWindow", null) != window) {
            val question = batches.firstOrNull {
                it.status == "needs_clarification" && it.clarificationAnswer == null
            }
            val msg =
                app.hermesMessageRepository.listMessages().getOrNull()?.messages?.lastOrNull {
                    it.role == "assistant" && it.readAt == null
                }
            val body = question?.clarificationQuestion ?: msg?.body ?: return Result.success()
            val source = question?.id ?: msg?.id ?: return Result.success()
            if (ctx.settings.getString("notified", null) == source) return Result.success()
            val person =
                androidx.core.app.Person.Builder()
                    .setName(ctx.getString(R.string.hermes_title))
                    .build()
            val style =
                NotificationCompat.MessagingStyle(
                        androidx.core.app.Person.Builder()
                            .setName(ctx.getString(R.string.app_name))
                            .build()
                    )
                    .addMessage(body, System.currentTimeMillis(), person)
            val b =
                ctx.notification(Channel.Hermes, "hermes", 20)
                    .setStyle(style)
                    .setShortcutId("hermes")
            if (question != null) {
                question.clarificationOptions.take(2).forEach {
                    b.addAction(0, it, ctx.respond(20, "answer", question.id, it))
                }
                val label = ctx.getString(R.string.ch_reply)
                b.addAction(
                    NotificationCompat.Action.Builder(
                            0,
                            label,
                            ctx.respond(20, "answer", question.id, inline = true),
                        )
                        .addRemoteInput(RemoteInput.Builder("reply").setLabel(label).build())
                        .build()
                )
            }
            if (ctx.allowed(Channel.Hermes)) {
                manager.notify(20, b.build())
                ctx.settings
                    .edit()
                    .putString("notified", source)
                    .putString("lastWindow", window)
                    .apply()
            }
        }
        return Result.success()
    }
}

internal fun checkPhotoSoon(ctx: Context, attempt: Int = 0) {
    val work =
        OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInputData(workDataOf("photoAttempt" to attempt))
            .addTag("chiron")
            .setInitialDelay(if (attempt == 0) 3L else 15L, TimeUnit.SECONDS)
            .build()
    WorkManager.getInstance(ctx)
        .enqueueUniqueWork("chiron-photos", ExistingWorkPolicy.APPEND_OR_REPLACE, work)
}

private fun photoStatus(ctx: Context, b: MealPhotoBatch) {
    val key = "processing-" + b.id
    val id = b.id.hashCode()
    val manager = ctx.getSystemService(NotificationManager::class.java)
    if (b.isProcessing && ctx.allowed(Channel.Photo)) {
        val start = runCatching { Instant.parse(b.createdAt) }.getOrNull() ?: return
        if (Duration.between(start, Instant.now()).seconds < 3) return
        manager.notify(
            id,
            ctx.notification(Channel.Photo, "day", id)
                .setContentTitle(ctx.getString(R.string.ch_processing))
                .setProgress(100, 0, true)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setTimeoutAfter(1800000)
                .build(),
        )
        ctx.settings.edit().putBoolean(key, true).apply()
    } else if (!b.isProcessing && ctx.settings.contains(key)) {
        manager.cancel(id)
        if (b.status == "done" && ctx.allowed(Channel.Photo))
            manager.notify(
                id,
                ctx.notification(Channel.Photo, "day", id)
                    .setContentTitle(ctx.getString(R.string.ch_synced))
                    .setContentText(ctx.getString(captureMealLabelRes(b.parsedMealType)))
                    .build(),
            )
        ctx.settings.edit().remove(key).apply()
    }
}

@Composable
internal fun ReminderPrompt(h: Hub) {
    val request =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            h.asking = false
        }
    fun close() {
        h.settings.edit().putBoolean("asked", true).apply()
        h.asking = false
    }
    if (
        Build.VERSION.SDK_INT < 33 ||
            h.settings.getBoolean("asked", false) ||
            NotificationManagerCompat.from(h.app).areNotificationsEnabled()
    ) {
        LaunchedEffect(Unit) { close() }
        return
    }
    AlertDialog(
        onDismissRequest = { close() },
        title = { Text(str(R.string.ch_remind_ask)) },
        confirmButton = {
            TextButton({
                h.settings.edit().putBoolean("asked", true).apply()
                request.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }) {
                Text(str(R.string.common_ok))
            }
        },
        dismissButton = { TextButton({ close() }) { Text(str(R.string.common_cancel)) } },
    )
}

@Composable
internal fun Reminders(h: Hub) {
    val ctx = LocalContext.current
    fun system(channel: Channel?) {
        val intent =
            Intent(
                if (channel == null) android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS
                else android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS
            )
        intent.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName)
        if (channel != null)
            intent.putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, channel.key)
        ctx.startActivity(intent)
    }
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp)
            .padding(bottom = 64.dp)
    ) {
        Subhead(str(R.string.ch_notifications)) { h.reminders = false }
        Channel.entries.forEach { c ->
            var enabled by remember { mutableStateOf(ctx.enabled(c)) }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(str(c.title), Modifier.weight(1f).tap { system(c) }.padding(vertical = 14.dp))
                Switch(
                    enabled,
                    {
                        enabled = it
                        ctx.settings.edit().putBoolean(c.key, it).apply()
                    },
                )
            }
        }
        repeat(6) { i ->
            if (i == 4) Caption(str(R.string.ch_quiet))
            val key =
                when (i) {
                    4 -> "night"
                    5 -> "wake"
                    else -> "window$i"
                }
            var time by remember {
                mutableIntStateOf(
                    ctx.settings.getInt(
                        key,
                        when (i) {
                            4 -> 1380
                            5 -> 450
                            else -> ctx.window(i)
                        },
                    )
                )
            }
            Row(
                Modifier.fillMaxWidth()
                    .tap {
                        TimePickerDialog(
                                ctx,
                                { _, hour, min ->
                                    time = hour * 60 + min
                                    ctx.settings.edit().putInt(key, time).apply()
                                    setupReminders(ctx)
                                },
                                time / 60,
                                time % 60,
                                true,
                            )
                            .show()
                    }
                    .padding(vertical = 12.dp),
                Arrangement.SpaceBetween,
            ) {
                Text(
                    str(
                        windows.getOrNull(i)?.label
                            ?: when (i) {
                                3 -> R.string.ch_evening
                                4 -> R.string.ch_quiet
                                else -> R.string.ch_day
                            }
                    )
                )
                NumberText(clock(time), 20)
            }
        }
        GlassButton(str(R.string.ch_settings), Modifier.fillMaxWidth()) { system(null) }
    }
}
