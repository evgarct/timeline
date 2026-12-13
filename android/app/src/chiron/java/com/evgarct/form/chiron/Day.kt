package com.evgarct.form.chiron

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import coil.compose.AsyncImage
import com.evgarct.form.FormApp
import com.evgarct.form.R
import com.evgarct.form.data.models.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun Day(
    h: Hub,
    state: AuraState,
    meals: List<Meal>,
    steps: Long?,
    missed: Meal?,
    positions: MutableMap<Slot, Offset>,
    account: String,
) {
    val context = LocalContext.current
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val entries = meals.flatMap { it.entries }
    val totals = NutritionReportSummary.fromEntries(entries).values()
    val asking =
        meals
            .flatMap { it.batches }
            .firstOrNull {
                it.status == "needs_clarification" &&
                    it.clarificationAnswer == null &&
                    it.id != h.hidden
            }
    val message =
        h.chat.messages
            .lastOrNull {
                !it.mine &&
                    it.blocks.isNotEmpty() &&
                    (it.relatedDate == null || it.relatedDate == h.date.toString())
            }
            ?.takeIf {
                it.id != h.hidden &&
                    h.date == h.today &&
                    freshAdvice(it.createdAt, it.ttl, Instant.now(), ZoneId.systemDefault())
            }
    val recent = h.chat.messages.lastOrNull { !it.mine && it.createdAt.isNotBlank() }
    val time = runCatching {
        Instant.parse(recent?.createdAt)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("HH:mm"))
    }.getOrNull()
    val processing = meals.firstOrNull { it.processing }
    val gallery =
        rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) {
            uris ->
            if (uris.isNotEmpty()) h.capture = Launch("camera", missed?.slot?.meal, uris, h.date)
        }
    val advice =
        when {
            asking != null -> asking.id
            processing != null -> "processing"
            message != null -> message.id
            else -> state.name
        }
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 22.dp)) {
        val available = maxHeight
        Column(
            Modifier.fillMaxSize()
                .verticalScroll(rememberScrollState())
                .heightIn(min = available)
                .padding(bottom = 92.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().height(58.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    h.date
                        .format(DateTimeFormatter.ofPattern("EEE, d MMM", locale))
                        .replaceFirstChar { it.titlecase() },
                    Modifier.tap(str(R.string.ch_date)) { chooseDay(h, context) },
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.width(10.dp))
                if (time != null && h.date == h.today)
                    AnimatedContent(
                        time,
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                        label = "advice time",
                    ) {
                        Caption(str(R.string.hermes_title) + " · " + it)
                    }
                Spacer(Modifier.weight(1f))
                ProfileButton(h, account)
            }
            SyncPill(h)
            Spacer(Modifier.height(18.dp))
            AnimatedContent(
                advice,
                transitionSpec = {
                    (slideInVertically(tween(350, easing = Ease)) { it / 6 } +
                        fadeIn(tween(280))) togetherWith
                        fadeOut(tween(120)) using
                        SizeTransform(clip = false) { _, _ -> spring(.8f, 300f) }
                },
                label = "advice",
            ) { key ->
                Column(Modifier.fillMaxWidth().enter(50, 600)) {
                    when {
                        key == asking?.id -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                asking.photos.firstOrNull()?.let { photo ->
                                    Photo(photo.thumbnailUrl, Modifier.size(64.dp))
                                    Spacer(Modifier.width(14.dp))
                                }
                                Hero(
                                    asking.clarificationQuestion
                                        ?: str(R.string.hermes_clarify_title),
                                    "",
                                    28,
                                )
                            }
                            Answers(
                                asking.clarificationOptions.ifEmpty {
                                    listOf(str(R.string.hermes_clarify_write))
                                }
                            ) { i ->
                                if (asking.clarificationOptions.isEmpty()) h.chatOpen = true
                                else {
                                    h.dismiss(asking.id)
                                    h.food.answerPhotoClarification(
                                        asking.id,
                                        asking.clarificationOptions[i],
                                        h.date.at(),
                                    )
                                }
                            }
                        }
                        key == "processing" -> {
                            Hero(str(R.string.ch_processing), "")
                            Note(str(R.string.ch_wait))
                        }
                        key == message?.id -> Advice(h, message)
                        key == AuraState.EVENING.name -> {
                            Hero(str(R.string.ch_close), "")
                            val dinner = meals.last()
                            if (dinner.empty)
                                Note(
                                    str(R.string.nutrition_meal_dinner) +
                                        " · " +
                                        str(R.string.nutrition_meal_empty)
                                )
                            Answers(
                                listOf(
                                    str(R.string.ch_add) +
                                        " · " +
                                        str(R.string.nutrition_meal_dinner),
                                    str(R.string.ch_done),
                                )
                            ) {
                                if (it == 0) h.add = Slot.Dinner else h.closeDay()
                            }
                        }
                        key == AuraState.MISSED.name && missed != null -> {
                            Hero(str(missed.slot.label), "· " + str(R.string.ch_missing), 28)
                            Note(str(R.string.ch_until, clock(missed.slot.end)))
                            Answers(
                                listOf(
                                    str(R.string.ch_describe),
                                    str(R.string.ch_gallery),
                                    str(R.string.ch_skip),
                                )
                            ) {
                                when (it) {
                                    0 -> h.chatOpen = true
                                    1 ->
                                        gallery.launch(
                                            PickVisualMediaRequest(
                                                ActivityResultContracts.PickVisualMedia.ImageOnly
                                            )
                                        )
                                    else -> {
                                        h.skipped = "${h.date}-${missed.slot}"
                                        h.settings.edit().putString("skip", h.skipped).apply()
                                    }
                                }
                            }
                        }
                        key == AuraState.MORNING.name && entries.isEmpty() -> {
                            Hero(str(R.string.ch_morning), "11.")
                            Note(str(R.string.ch_first))
                        }
                        key == AuraState.CLOSED.name -> Hero(str(R.string.ch_closed), "")
                        else -> {
                            val protein = focus(totals[1], h.targets[1], h.minute) == Focus.MORE
                            val fiber = focus(totals[4], h.targets[4], h.minute) == Focus.MORE
                            if (protein || fiber)
                                Hero(
                                    str(R.string.ch_more),
                                    str(
                                        if (protein && fiber) R.string.ch_both
                                        else if (protein) R.string.ch_protein_focus
                                        else R.string.ch_fiber_focus
                                    ) + ".",
                                )
                            else Hero(str(R.string.ch_even), "")
                            if (totals[2] >= h.targets[2] * .9) Note(str(R.string.ch_fat_ok))
                        }
                    }
                }
            }
            val types = message?.blocks?.map { it["type"].toString().trim('"') }.orEmpty()
            if (!types.contains("table") && !types.contains("progress")) {
                Spacer(Modifier.height(21.dp))
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                    for (i in 1..4) Macro(
                        i,
                        totals[i],
                        h.targets[i],
                        if (state == AuraState.CLOSED) 1440 else h.minute,
                        Modifier.weight(1f).enter(140 + 40 * i, 400).tap { h.tab = Tab.Food },
                    )
                }
            }
            if (types.isEmpty() || types.contains("checklist")) {
                Spacer(Modifier.height(26.dp))
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    meals.forEach { m ->
                        val slot = m.slot
                        val now =
                            slot == Slot.now(h.minute) &&
                                state != AuraState.CLOSED &&
                                h.minute < slot.end
                        MealDot(
                            m,
                            now,
                            state != AuraState.CLOSED && h.minute < slot.start,
                            Modifier.weight(1f),
                            m.entries.any { row -> h.outbox.any { it.id == row.id } },
                            { positions[slot] = it },
                        ) {
                            if (m.batches.any { it.photos.isNotEmpty() } && !m.processing)
                                h.viewer = slot
                            else if (m.empty) h.camera(slot) else h.openMeal(slot)
                        }
                    }
                }
            }
            Box(Modifier.weight(1f).heightIn(min = 28.dp))
            Row(Modifier.fillMaxWidth().padding(top = 20.dp), Arrangement.spacedBy(23.dp)) {
                Footer(
                    5,
                    steps?.toInt(),
                    h.targets[5],
                    Modifier.weight(1f).tap { h.openProfile() },
                )
                Footer(
                    0,
                    totals[0].roundToInt(),
                    h.targets[0],
                    Modifier.weight(1f).tap { h.tab = Tab.Food },
                )
            }
        }
    }
}

@Composable
internal fun Hero(lead: String, accent: String, size: Int = 34) {
    val text = buildAnnotatedString {
        append(lead)
        if (accent.isNotBlank())
            withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(" " + accent) }
    }
    val words = remember(text) { Regex("\\S+").findAll(text.text).map { it.range }.toList() }
    val progress = remember(text) { Animatable(0f) }
    val color = ink
    LaunchedEffect(text) {
        progress.animateTo(1f, tween(120 + 30 * words.size.coerceAtMost(12), easing = LinearEasing))
    }
    val styled = buildAnnotatedString {
        append(text)
        words.forEachIndexed { i, range ->
            addStyle(
                SpanStyle(
                    color =
                        color.copy(
                            alpha =
                                (progress.value * (1 + words.size.coerceAtMost(12) * .25f) -
                                        i.coerceAtMost(12) * .25f)
                                    .coerceIn(0f, 1f)
                        )
                ),
                range.first,
                range.last + 1,
            )
        }
    }
    Text(
        styled,
        fontFamily =
            if (androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language == "ru")
                serif
            else display,
        fontSize = size.sp,
        lineHeight = (size + 2).sp,
        letterSpacing = (-.042f * size).sp,
    )
}

@Composable
internal fun Note(text: String) {
    Text(text, Modifier.padding(top = 10.dp).enter(70), color = muted, fontSize = 15.sp)
}

@Composable
internal fun Answers(options: List<String>, answer: (Int) -> Unit) {
    var chosen by remember(options) { mutableIntStateOf(-1) }
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(chosen) {
        if (chosen >= 0) {
            delay(150)
            answer(chosen)
            chosen = -1
        }
    }
    Column(Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (options.size == 3)
            GlassButton(options[0], Modifier.fillMaxWidth().enter(), true, chosen < 0) {
                chosen = 0
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            for (i in (if (options.size == 3) 1 else 0) until options.size) GlassButton(
                options[i],
                Modifier.weight(1f).enter(i * 60),
                i == 0 || chosen == i,
                chosen < 0,
            ) {
                chosen = i
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            }
        }
    }
}

@Composable
internal fun MetricIcon(i: Int, modifier: Modifier = Modifier, color: Color = muted) {
    Icon(painterResource(symbols[i]), str(labels[i]), modifier.size(16.dp), tint = color)
}

@Composable
private fun Macro(i: Int, value: Double, goal: Int, minute: Int, modifier: Modifier) {
    val focus = focus(value, goal, minute)
    val more = focus == Focus.MORE
    val fill by
        animateColorAsState(if (more) strong else Color.Transparent, tween(400), label = "focus")
    val color by
        animateColorAsState(
            when (focus) {
                Focus.MORE -> ink
                Focus.OK -> muted.copy(.55f)
                Focus.ENOUGH -> if (night) Color(0xFFE3B25F) else Color(0xFFB07C22)
            },
            tween(400),
            label = "bar",
        )
    val shape = RoundedCornerShape(19.dp)
    Column(
        modifier
            .then(
                if (more)
                    Modifier.shadow(
                        9.dp,
                        shape,
                        ambientColor = Ink.copy(.25f),
                        spotColor = Ink.copy(.15f),
                    )
                else Modifier
            )
            .background(fill, shape)
            .heightIn(min = 80.dp)
            .padding(horizontal = 9.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            MetricIcon(i, color = if (more) ink else muted)
            if (more) {
                val hop = phase(2400)
                Icon(
                    Icons.Rounded.ArrowUpward,
                    null,
                    Modifier.size(13.dp).graphicsLayer {
                        translationY =
                            -3.dp.toPx() *
                                kotlin.math
                                    .sin(Math.PI * hop.value.coerceAtMost(.28f) / .28)
                                    .toFloat()
                    },
                )
            } else if (focus == Focus.ENOUGH)
                Icon(Icons.Rounded.Remove, null, Modifier.size(13.dp), color)
        }
        Row(verticalAlignment = Alignment.Bottom) {
            val valueAnim by animateIntAsState(value.roundToInt(), tween(600), label = "macro")
            NumberText(
                valueAnim.toString(),
                if (valueAnim > 99) 20 else 23,
                if (focus == Focus.ENOUGH) muted else ink,
            )
            Text(
                "/" + goal,
                Modifier.padding(bottom = 2.dp),
                fontFamily = mono,
                color = muted,
                fontSize = 9.sp,
                lineHeight = 12.sp,
                maxLines = 1,
            )
        }
        Track((value / goal).toFloat(), color, 300)
    }
}

@Composable
internal fun Track(fraction: Float, tint: Color, delay: Int = 0, reverse: Boolean = false) {
    val amount = remember { Animatable(0f) }
    LaunchedEffect(fraction) { amount.animateTo(fraction.coerceIn(0f, 1f), tween(900, delay)) }
    Box(
        Modifier.fillMaxWidth().height(3.dp).background(ink.copy(.08f), Squircle),
        contentAlignment = if (reverse) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(
            Modifier.fillMaxHeight()
                .fillMaxWidth(amount.value)
                .background(tint, RoundedCornerShape(6.dp))
        )
    }
}

@Composable
private fun Footer(i: Int, value: Int?, goal: Int, modifier: Modifier) {
    val animated by animateIntAsState(value ?: 0, tween(600), label = "footer")
    Column(modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MetricIcon(i)
            NumberText(if (value == null) "—" else num(animated), 22)
            Text("/ " + num(goal), fontFamily = mono, fontSize = 11.sp, color = muted, maxLines = 1)
        }
        Spacer(Modifier.height(6.dp))
        Track((value ?: 0).toFloat() / goal, if (i == 5) ink else trace, 250, i == 0)
    }
}

@Composable
internal fun Photo(path: String?, modifier: Modifier) {
    val api = FormApp.instance.apiClient
    val model =
        when {
            path == null -> null
            path.startsWith("/api/") -> api.baseUrl + path
            path.startsWith("/") -> java.io.File(path)
            else -> path
        }
    AsyncImage(
        model,
        null,
        LocalPhotos.current,
        modifier.clip(Squircle),
        contentScale = ContentScale.Crop,
    )
}

@Composable
private fun MealDot(
    meal: Meal,
    current: Boolean,
    future: Boolean,
    modifier: Modifier,
    queued: Boolean,
    position: (Offset) -> Unit,
    click: () -> Unit,
) {
    val pulse = if (current) phase(2800, true) else null
    val progress = if (meal.processing) phase(1400) else null
    val photos = meal.photos
    val tint = ink
    val haptic = LocalHapticFeedback.current
    val pop = remember { Animatable(1f) }
    var pending by remember { mutableStateOf(meal.processing) }
    LaunchedEffect(meal.processing) {
        if (pending && !meal.processing && photos.isNotEmpty()) {
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            pop.snapTo(1.08f)
            pop.animateTo(1f, spring(.68f, 380f))
        }
        pending = meal.processing
    }
    val title = str(meal.slot.label)
    Column(
        modifier.enter(meal.slot.ordinal * 40 + 300, pop = true).tap(title, click = click),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(56.dp)
                .onGloballyPositioned { position(it.positionInRoot()) }
                .graphicsLayer {
                    scaleX = pop.value + (pulse?.value ?: 0f) * .04f
                    scaleY = scaleX
                }
                .background(if (future) ink.copy(.07f) else glass, Squircle),
            contentAlignment = Alignment.Center,
        ) {
            if (photos.isNotEmpty()) {
                if (photos.size > 1) Photo(photos.last(), Modifier.fillMaxSize().rotate(-9f))
                val blur by
                    animateDpAsState(
                        if (meal.processing) 2.dp else 0.dp,
                        tween(260),
                        label = "processing",
                    )
                Photo(photos.first(), Modifier.fillMaxSize().blur(blur))
                if (photos.size > 1)
                    Text(
                        photos.size.toString(),
                        Modifier.align(Alignment.BottomEnd)
                            .offset(3.dp, 3.dp)
                            .background(ink, Squircle)
                            .border(1.dp, base, Squircle)
                            .padding(6.dp, 2.dp),
                        color = base,
                        fontFamily = mono,
                        fontSize = 10.sp,
                    )
            } else if (!meal.empty) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp))
            else if (!future || meal.slot.meal == MealType.SNACK)
                Icon(
                    Icons.Rounded.Add,
                    null,
                    Modifier.size(22.dp),
                    if (current) tint else muted.copy(.6f),
                )
            if (progress != null || current && meal.empty) {
                Canvas(Modifier.fillMaxSize()) {
                    val path = squirclePath(size.width, size.height)
                    val length = PathMeasure().apply { setPath(path, true) }.length
                    val dash =
                        if (progress == null) floatArrayOf(4.dp.toPx(), 4.dp.toPx())
                        else floatArrayOf(length * .27f, length * .73f)
                    drawPath(
                        path,
                        tint,
                        style =
                            Stroke(
                                1.6.dp.toPx(),
                                pathEffect =
                                    PathEffect.dashPathEffect(
                                        dash,
                                        -(progress?.value ?: 0f) * length,
                                    ),
                            ),
                    )
                }
            }
            if (meal.pending.isNotEmpty() || queued)
                Box(Modifier.align(Alignment.TopEnd).size(8.dp).background(tint, Squircle))
        }
        Caption(title, Modifier.padding(top = 8.dp), 9, if (current) ink else muted)
    }
}
