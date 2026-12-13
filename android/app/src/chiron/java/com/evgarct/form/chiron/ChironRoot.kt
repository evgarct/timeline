@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.evgarct.form.chiron

import androidx.activity.compose.BackHandler
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.evgarct.form.R
import com.evgarct.form.data.models.*
import com.evgarct.form.ui.hermes.HermesChatViewModel
import com.evgarct.form.ui.nutrition.*
import com.evgarct.form.ui.nutrition.capture.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun ChironRoot(
    h: Hub,
    account: String,
    request: Launch?,
    consumed: () -> Unit,
    signOut: () -> Unit,
) {
    h.food = viewModel<NutritionViewModel>()
    h.chat = viewModel<HermesChatViewModel>()
    Connect(h)
    val cache by h.food.cacheState.collectAsStateWithLifecycle()
    val activity by h.app.activityCache.state.collectAsStateWithLifecycle()
    val queue by h.food.localPendingPhotoBatches.collectAsStateWithLifecycle()
    val entries = remember(cache, h.date, h.outbox) { h.dayEntries(h.date) }
    val steps = remember(activity, h.date, h.targets) { derivedStateOf { h.steps(h.date) } }.value
    val batches = h.food.remotePhotoBatchesByDate[h.date.toString()].orEmpty()
    val meals =
        remember(entries, batches, queue, h.date) {
            meals(entries, batches, queue.filter { it.mealDate == h.date.toString() })
        }
    val current = h.date == h.today
    val missed = meals.lastOrNull {
        current &&
            it.empty &&
            it.slot.meal != MealType.SNACK &&
            h.minute in it.slot.end until it.slot.end + 90 &&
            h.skipped != "${h.date}-${it.slot}"
    }
    val state =
        when {
            !current || h.closed == h.date.toString() -> AuraState.CLOSED
            h.minute >= 1350 -> AuraState.EVENING
            missed != null -> AuraState.MISSED
            h.minute < 660 -> AuraState.MORNING
            else -> AuraState.LUNCH
        }
    LaunchedEffect(request) {
        if (request != null) {
            h.date = request.date ?: h.today
            h.chatOpen = false
            h.goalsOpen = false
            h.reminders = false
            when (request.destination) {
                "hermes" -> h.chatOpen = true
                "camera" -> h.capture = request
                "export" -> h.tab = Tab.Export
                else -> h.tab = Tab.Day
            }
            consumed()
        }
    }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        ProcessCameraProvider.getInstance(h.app)
        setupReminders(h.app)
    }
    val motion = LocalMotion.current
    val density = LocalDensity.current
    val saved = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var flying by remember { mutableStateOf<LocalPendingPhotoBatch?>(null) }
    val positions = remember { mutableStateMapOf<Slot, Offset>() }
    BackHandler(
        !h.chatOpen && h.capture == null && (h.tab != Tab.Day || h.goalsOpen || h.reminders)
    ) {
        when {
            h.goalsOpen -> h.goalsOpen = false
            h.reminders -> h.reminders = false
            h.tab == Tab.Profile -> h.tab = h.profileReturnTab
            else -> h.tab = Tab.Day
        }
    }
    Box(Modifier.fillMaxSize().background(base)) {
        CompositionLocalProvider(
            LocalAmbient provides (LocalAmbient.current && h.capture == null)
        ) {
            Aura(state, h.tab != Tab.Day || h.chatOpen)
            Box(
                Modifier.fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                AnimatedContent(
                    h.tab,
                    transitionSpec = {
                        val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                        val dx = with(density) { 24.dp.roundToPx() } * dir
                        if (!motion) fadeIn(tween(120)) togetherWith fadeOut(tween(120))
                        else
                            (fadeIn(tween(150)) +
                                slideInHorizontally(tween(240, easing = Ease)) { dx }) togetherWith
                                (fadeOut(tween(150)) + slideOutHorizontally(tween(180)) { -dx })
                    },
                    label = "tab",
                ) { tab ->
                    saved.SaveableStateProvider(tab.name) {
                        when (tab) {
                            Tab.Day ->
                                Refresh(h) {
                                    Day(h, state, meals, steps, missed, positions)
                                }
                            Tab.Food -> Refresh(h) { Diary(h, queue) }
                            Tab.Export -> Report(h, entries, steps, batches)
                            Tab.Profile -> Profile(h, account, signOut)
                        }
                    }
                }
                val chrome = !h.goalsOpen && !h.reminders && !h.chatOpen && h.capture == null
                ProfileCorner(h, account, chrome, Modifier.align(Alignment.TopEnd))
                if (chrome) Dock(h, Modifier.align(Alignment.BottomCenter))
            }
            if (h.goalsOpen && h.tab != Tab.Profile)
                Box(Modifier.fillMaxSize().systemBarsPadding().background(base)) { Goals(h) }
            ChatOverlay(h, state)
        }
        h.add?.let { AddSheet(h, it) }
        var nutrients by remember { mutableStateOf<List<NutrientValue>?>(null) }
        h.edit?.let { e ->
            FoodEntryEditorSheet(
                e,
                { h.edit = null },
                { h.edit = null },
                { h.edit = null },
                { nutrients = it },
            )
        }
        nutrients?.let { NutrientDetailsSheet(nutrients = it) { nutrients = null } }
        h.viewer?.let { slot ->
            MealPhotoViewerSheet(
                slot.meal,
                meals[slot.ordinal].batches,
                { b, p, v -> h.food.togglePhotoIncludeInPdf(b, p, v, h.date.at()) },
            ) {
                h.viewer = null
            }
        }
        h.capture?.let { launch ->
            val grow = remember { Animatable(if (motion && launch.photos.isEmpty()) 0f else 1f) }
            LaunchedEffect(Unit) { grow.animateTo(1f, tween(380, easing = Ease)) }
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    transformOrigin = TransformOrigin(.12f, .94f)
                    scaleX = .15f + .85f * grow.value
                    scaleY = .08f + .92f * grow.value
                    alpha = (grow.value * 3).coerceIn(0f, 1f)
                    shape = RoundedCornerShape((1 - grow.value) * 100.dp.toPx())
                    clip = true
                }
            ) {
                Camera(h, launch) { batch ->
                    h.capture = null
                    if (batch != null) {
                        val window = windows.indexOfFirst { it.meal == batch.parsedMealType }
                        if (window >= 0 && batch.mealDate == h.today.toString())
                            h.app
                                .getSystemService(android.app.NotificationManager::class.java)
                                .cancel(window)
                        checkPhotoSoon(h.app)
                        h.date = LocalDate.parse(batch.mealDate)
                        h.tab = Tab.Day
                        if (!h.chatOpen) flying = batch
                        h.asking = true
                    }
                }
            }
        }
        flying?.let { batch ->
            val fly = remember { Animatable(0f) }
            val slot =
                Slot.resolve(
                    batch.parsedMealType,
                    Instant.ofEpochMilli(batch.createdAtMillis).toString(),
                )
            LaunchedEffect(batch) {
                delay(48)
                fly.animateTo(1f, tween(400, easing = Ease))
                flying = null
            }
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val start =
                    with(density) {
                        Offset(maxWidth.toPx() / 2 - 28.dp.toPx(), maxHeight.toPx() - 120.dp.toPx())
                    }
                val end = positions[slot] ?: start
                AsyncImage(
                    batch.photos.firstOrNull()?.thumbPath,
                    null,
                    Modifier.size(56.dp)
                        .graphicsLayer {
                            translationX = start.x + (end.x - start.x) * fly.value
                            translationY = start.y + (end.y - start.y) * fly.value
                            scaleX = 2 - fly.value
                            scaleY = scaleX
                            alpha = 1 - fly.value * fly.value
                        }
                        .clip(Squircle),
                    contentScale = ContentScale.Crop,
                )
            }
        }
        if (h.asking && flying == null) ReminderPrompt(h)
        SnackbarHost(
            h.snack,
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 90.dp),
        )
    }
}

@Composable
internal fun Dock(h: Hub, modifier: Modifier) {
    val tabs = listOf(Tab.Day to R.drawable.ch_sun, Tab.Food to R.drawable.ch_tools_kitchen_2,
        Tab.Export to R.drawable.ch_share_2)
    Row(
        modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NavHint(str(R.string.ch_camera)) { CameraButton(48.dp) { h.camera() } }
        val track = RoundedCornerShape(24.dp)
        BoxWithConstraints(
            Modifier.weight(1f).height(60.dp).shadow(6.dp, track)
                .background(base.copy(alpha = .96f), track).border(1.dp, edge, track).padding(4.dp)
        ) {
            val width = maxWidth / tabs.size
            val showLabels = width >= 58.dp * LocalDensity.current.fontScale
            val index = tabs.indexOfFirst { it.first == h.tab }
            // One quiet state change: no ripple or press highlight before selection, and the
            // selected plate lands on the new tab in the same frame as the tint.
            if (index >= 0)
                Box(Modifier.offset { IntOffset((width * index).roundToPx(), 0) }.width(width)
                    .fillMaxHeight().background(ink.copy(alpha = .10f), RoundedCornerShape(20.dp)))
            Row(Modifier.fillMaxSize().selectableGroup()) {
                tabs.forEach { (tab, icon) ->
                    val title = str(tab.title)
                    val selected = tab == h.tab
                    val tint = if (selected) ink else muted
                    Box(Modifier.weight(1f)) {
                        NavHint(title) {
                            Column(
                                Modifier.fillMaxSize().clip(track)
                                    .selectable(
                                        selected,
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        role = Role.Tab,
                                    ) { h.tab = tab }
                                    .semantics { contentDescription = title },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Icon(painterResource(icon), null, Modifier.size(20.dp), tint = tint)
                                if (showLabels) Text(
                                    title, Modifier.clearAndSetSemantics {}, color = tint,
                                    fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
        NavHint(str(R.string.hermes_open_button)) {
            Orb(
                h.chat.unreadCount,
                Modifier.size(48.dp).onGloballyPositioned {
                    h.chatOrigin = it.boundsInRoot().center
                },
            ) { h.chatOpen = true }
        }
    }
}

@Composable
private fun NavHint(label: String, content: @Composable () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
        content = content,
    )
}

/** Shared height of every tab header row; the shell's profile avatar is centred on it. */
internal val HeaderHeight = 58.dp

/** Keeps a header row's trailing space free for the shell's profile avatar. */
@Composable
internal fun ProfileSlot() = Spacer(Modifier.size(48.dp))

/**
 * The avatar lives in the shell, outside the sliding tab content, so it stays put while Day,
 * Nutrition and Export switch underneath it. Tab headers reserve its space with [ProfileSlot].
 */
@Composable
internal fun ProfileCorner(h: Hub, account: String, visible: Boolean, modifier: Modifier) {
    AnimatedVisibility(
        visible && h.tab != Tab.Profile,
        modifier.padding(end = 22.dp).height(HeaderHeight),
        enter = fadeIn(tween(120)),
        exit = fadeOut(tween(90)),
    ) {
        Box(Modifier.fillMaxHeight(), contentAlignment = Alignment.Center) {
            ProfileButton(h, account)
        }
    }
}

@Composable
internal fun ProfileButton(h: Hub, account: String) {
    val label = str(R.string.ch_profile)
    NavHint(label) {
        IconButton(onClick = { h.openProfile() }, modifier = Modifier.size(48.dp)
            .semantics { contentDescription = label }) {
            Avatar(account, 36.dp, Modifier.clearAndSetSemantics {})
        }
    }
}

@Composable
internal fun CameraButton(size: Dp, click: () -> Unit) {
    Box(
        Modifier.size(size).tap(str(R.string.ch_camera), click = click).background(ink, Squircle),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.ch_camera), null, Modifier.size(24.dp), tint = base)
    }
}

@Composable
internal fun Avatar(name: String, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size).background(Color(0xFFA3B49D), Squircle),
        contentAlignment = Alignment.Center,
    ) {
        Text(name.take(1).uppercase(), fontFamily = serif, fontSize = (size.value * .46f).sp, color = Ink)
    }
}

@Composable
private fun Refresh(h: Hub, content: @Composable () -> Unit) {
    val state = rememberPullToRefreshState()
    val haptic = LocalHapticFeedback.current
    val armed by remember { derivedStateOf { state.distanceFraction >= 1 } }
    LaunchedEffect(armed, h.stage) {
        if (h.stage == 6) haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        else if (h.stage < 0) haptic.performHapticFeedback(HapticFeedbackType.Reject)
        else if (armed && h.stage == 0)
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    val steps =
        listOf(
            R.string.ch_queue,
            R.string.ch_refresh,
            R.string.ch_steps,
            R.string.ch_pics,
            R.string.hermes_title,
        )
    PullToRefreshBox(
        h.stage > 0,
        { h.refresh(true) },
        Modifier.fillMaxSize(),
        state = state,
        indicator = {},
    ) {
        Column(Modifier.fillMaxSize()) {
            if (state.distanceFraction > 0 || h.stage > 0) {
                Row(
                    Modifier.fillMaxWidth()
                        .height((state.distanceFraction.coerceIn(0f, 1.3f) * 80).dp),
                    Arrangement.Center,
                    Alignment.CenterVertically,
                ) {
                    val f = state.distanceFraction.coerceIn(0f, 1f)
                    if (h.stage == 6) Icon(Icons.Rounded.Check, null)
                    else
                        Icon(
                            painterResource(R.drawable.ic_stat_chiron),
                            null,
                            Modifier.rotate(135 - 180 * f),
                            if (armed) trace else muted,
                        )
                    Text(
                        when (h.stage) {
                            in 1..5 -> str(steps[h.stage - 1]) + " · " + h.stage + "/5"
                            6 -> str(R.string.ch_refreshed)
                            else -> str(if (armed) R.string.ch_release else R.string.ch_pull)
                        },
                        Modifier.padding(start = 8.dp),
                        fontSize = 13.sp,
                    )
                }
            }
            content()
        }
    }
}

@Composable
internal fun SyncPill(h: Hub) {
    val s = h.app.nutritionCache.stateFor(h.date.at())
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(s.isLoading, h.date) {
        slow = false
        if (s.isLoading) {
            delay(1500)
            slow = true
        }
    }
    val pending = h.outbox.size + h.app.mealPhotoQueueStore.snapshot().size
    val last = s.lastFetchedAt
    val text =
        when {
            h.offline -> str(R.string.ch_offline, pending)
            h.failed || s.error != null ->
                str(R.string.ch_fail) + " · " + str(R.string.food_capture_retry)
            slow && last != null && System.currentTimeMillis() - last > 900000 ->
                str(
                    R.string.ch_old,
                    Instant.ofEpochMilli(last)
                        .atZone(ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofPattern("HH:mm")),
                )
            slow -> str(R.string.ch_sync)
            else -> null
        }
    AnimatedVisibility(text != null && h.stage == 0) {
        Text(
            text.orEmpty(),
            Modifier.padding(top = 10.dp)
                .background(glass, CircleShape)
                .tap { h.refresh(true) }
                .padding(12.dp, 7.dp),
            fontSize = 13.sp,
        )
    }
}
