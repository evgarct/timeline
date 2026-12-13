package com.evgarct.form.chiron

import androidx.activity.compose.*
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import com.evgarct.form.R
import com.evgarct.form.ui.hermes.*
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.hypot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** Same curve as Moniq's chat circle: a quick start that settles softly at full size. */
private val Reveal = CubicBezierEasing(.3f, .8f, .2f, 1f)

/**
 * Hermes chat. It opens as a circle growing out of the dock's Hermes orb and closes back into it;
 * the predictive back gesture shrinks the circle toward the orb as the finger moves.
 */
@Composable
internal fun ChatOverlay(h: Hub, state: AuraState) {
    val motion = LocalMotion.current
    val reveal by
        animateFloatAsState(
            if (h.chatOpen) 1f else 0f,
            when {
                !motion -> snap()
                h.chatOpen -> tween(640, easing = Reveal)
                else -> tween(420, easing = FastOutSlowInEasing)
            },
            label = "chatReveal",
        )
    var back by remember { mutableFloatStateOf(0f) }
    PredictiveBackHandler(h.chatOpen && h.capture == null) { events ->
        try {
            events.collect { back = it.progress }
            h.chatOpen = false
        } catch (_: CancellationException) {} finally {
            back = 0f
        }
    }
    LaunchedEffect(h.chatOpen) {
        if (h.chatOpen && !h.chat.thinking) h.chat.refreshFeed(true)
    }
    // The draft outlives the overlay so closing the chat never loses a half-written message.
    var draft by rememberSaveable { mutableStateOf("") }
    if (!h.chatOpen && reveal == 0f) return
    var corner by remember { mutableStateOf(Offset.Zero) }
    Box(
        Modifier.fillMaxSize()
            .onGloballyPositioned { corner = it.positionInRoot() }
            .drawWithContent {
                val origin =
                    if (h.chatOrigin.isSpecified) h.chatOrigin - corner
                    else Offset(size.width - 46.dp.toPx(), size.height - 60.dp.toPx())
                val reach =
                    hypot(
                        maxOf(origin.x, size.width - origin.x),
                        maxOf(origin.y, size.height - origin.y),
                    )
                val radius = reach * reveal * (1 - back * .22f)
                clipPath(Path().apply { addOval(Rect(origin, radius)) }) {
                    this@drawWithContent.drawContent()
                }
            }
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
    ) {
        Backdrop(state)
        Conversation(h, draft, { draft = it }, Modifier.graphicsLayer {
            // Content settles in as the circle passes over it rather than sliding with it.
            alpha = ((reveal - .25f) / .75f).coerceIn(0f, 1f)
            translationY = (1 - reveal) * 28.dp.toPx()
        })
    }
}

/** A clearly coloured backdrop: the orb's own hues as drifting glows over a soft wash. */
@Composable
private fun Backdrop(state: AuraState) {
    val hues =
        if (night)
            listOf(Color(0xFF7A4530), Color(0xFF63522A), Color(0xFF3A5234), Color(0xFF453A6E))
        else listOf(Peach, Butter, Sage, Dusk)
    val mood =
        when (state) {
            AuraState.MORNING -> listOf(1, 0, 2)
            AuraState.EVENING -> listOf(3, 0, 2)
            else -> listOf(0, 3, 2)
        }
    val colors = mood.map { animateColorAsState(hues[it], tween(1200), label = "chatMood") }
    val drift = phase(18000, true)
    val sway = phase(23000, true)
    val paper = base
    val dark = night
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val hh = size.height
        drawRect(paper)
        drawRect(
            Brush.linearGradient(
                0f to hues[3].copy(alpha = if (dark) .9f else .75f),
                .5f to paper,
                1f to hues[2].copy(alpha = if (dark) .8f else .7f),
                start = Offset(0f, 0f),
                end = Offset(w * .6f, hh),
            )
        )
        fun glow(color: Color, center: Offset, radius: Float, strength: Float) =
            drawCircle(
                Brush.radialGradient(
                    0f to color.copy(alpha = strength),
                    .45f to color.copy(alpha = strength * .6f),
                    1f to color.copy(alpha = 0f),
                    center = center,
                    radius = radius,
                ),
                radius,
                center,
            )
        val d = (drift.value * 2 - 1) * 48.dp.toPx()
        val s = (sway.value * 2 - 1) * 36.dp.toPx()
        glow(colors[0].value, Offset(w * .86f + d, hh * .1f), w * .9f, .95f)
        glow(colors[1].value, Offset(w * .08f - s, hh * .42f + d), w * .65f, .55f)
        glow(colors[2].value, Offset(w * .7f + s, hh * .96f), w * .85f, .85f)
    }
}

@Composable
private fun Conversation(
    h: Hub,
    draft: String,
    onDraft: (String) -> Unit,
    modifier: Modifier,
) {
    val vm = h.chat
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val dictate = voice { onDraft((draft + " " + it).trim()) }
    LaunchedEffect(h.dictation) {
        if (h.dictation.isNotBlank()) {
            onDraft((draft + " " + h.dictation).trim())
            h.dictation = ""
        }
    }
    val messages = vm.messages.toList()
    val newest = messages.lastOrNull()
    // Follow new content only while the reader is at the bottom; scrolling up pauses it.
    var follow by remember { mutableStateOf(true) }
    LaunchedEffect(list) {
        snapshotFlow {
                list.isScrollInProgress to
                    (list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset < 24)
            }
            .collectLatest { (moving, bottom) -> if (moving || bottom) follow = bottom }
    }
    val head =
        listOf(vm.thinking, newest?.id, vm.clarificationBatches.size, vm.unreachable).toString()
    LaunchedEffect(head) {
        if (follow || newest?.mine == true) {
            follow = true
            list.requestScrollToItem(0)
        }
    }
    val chats = messages.any { it.source == "chat" }
    Column(modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        Header(h, chats)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                Modifier.fillMaxSize(),
                state = list,
                reverseLayout = true,
                contentPadding = PaddingValues(22.dp, 16.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp, Alignment.Bottom),
            ) {
                if (vm.thinking)
                    item(key = "typing", contentType = "typing") {
                        Typing(vm, Modifier.animateItem(tween(220), null, tween(120)))
                    }
                items(vm.clarificationBatches, key = { "clarify-" + it.id }) { b ->
                    Column(Modifier.animateItem(tween(220), null, tween(160))) {
                        Hero(b.clarificationQuestion ?: str(R.string.hermes_clarify_title), "", 21)
                        Answers(b.clarificationOptions) {
                            vm.answerClarification(b.id, b.clarificationOptions[it])
                        }
                    }
                }
                if (!vm.hermesConfigured || vm.unreachable)
                    item(key = "offline") {
                        Note(
                            str(
                                if (vm.unreachable) R.string.hermes_offline_body
                                else R.string.hermes_status_not_configured
                            )
                        )
                    }
                if (messages.isEmpty() && !vm.loadingHistory)
                    item(key = "welcome") { Welcome { h.send(it) } }
                items(messages.asReversed(), key = { it.id }, contentType = { it.mine }) { m ->
                    Box(Modifier.animateItem(tween(240), null, tween(160))) {
                        if (m.mine) Mine(m) else Reply(h, m)
                    }
                }
            }
            val away = !follow && messages.isNotEmpty()
            androidx.compose.animation.AnimatedVisibility(
                away,
                Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
                enter = fadeIn(tween(160)) + scaleIn(tween(200, easing = Ease), .8f),
                exit = fadeOut(tween(120)) + scaleOut(tween(140), .8f),
            ) {
                Box(
                    Modifier.size(42.dp)
                        .shadow(8.dp, CircleShape)
                        .background(strong, CircleShape)
                        .tap(str(R.string.hermes_jump_latest)) {
                            follow = true
                            scope.launch { list.animateScrollToItem(0) }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(22.dp))
                }
            }
        }
        Composer(
            h,
            draft,
            onDraft,
            dictate,
            send = {
                follow = true
                h.send(draft)
                onDraft("")
            },
        )
    }
}

@Composable
private fun Header(h: Hub, chats: Boolean) {
    val vm = h.chat
    val status =
        when {
            vm.thinking ->
                str(vm.activeTool?.let(::toolLabelRes) ?: R.string.hermes_status_thinking)
            vm.unreachable -> str(R.string.hermes_status_unreachable)
            !vm.hermesConfigured -> str(R.string.hermes_status_not_configured)
            else -> str(R.string.hermes_status_online)
        }
    Row(
        Modifier.fillMaxWidth().height(64.dp).padding(start = 18.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Badge(Modifier.size(38.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(str(R.string.hermes_title), fontFamily = serif, fontSize = 21.sp, lineHeight = 24.sp)
            AnimatedContent(
                status,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                label = "status",
            ) {
                Caption(it, color = if (vm.thinking) ink else muted)
            }
        }
        AnimatedVisibility(chats && !vm.thinking, enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier.height(42.dp).clip(RoundedCornerShape(14.dp))
                    .tap { vm.newChat() }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(str(R.string.hermes_new_chat), fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
        Box(
            Modifier.size(44.dp).tap(str(R.string.hermes_close)) { h.chatOpen = false }
                .background(glass, CircleShape)
                .border(1.dp, edge, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Close, null, Modifier.size(20.dp))
        }
    }
}

/** The orb in miniature, at rest: identifies who is talking without competing with the text. */
@Composable
private fun Badge(modifier: Modifier) {
    val colors =
        if (night)
            listOf(Color(0xFF6E3F2A), Color(0xFF5E4E22), Color(0xFF34492F), Color(0xFF3C3360))
        else listOf(Peach, Butter, Sage, Dusk)
    Box(modifier.clip(Squircle), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(Brush.sweepGradient(colors + colors.first()), radius = size.width)
        }
        Icon(painterResource(R.drawable.ic_stat_hermes), null, Modifier.size(18.dp))
    }
}

@Composable
private fun Welcome(ask: (String) -> Unit) {
    val starters =
        listOf(
            R.string.hermes_starter_1,
            R.string.hermes_starter_2,
            R.string.hermes_starter_3,
            R.string.hermes_starter_4,
        )
    Column {
        Hero(str(R.string.hermes_hero_title), str(R.string.hermes_hero_accent), 30)
        Text(
            str(R.string.hermes_hero_subtitle),
            Modifier.padding(top = 10.dp).enter(90),
            color = muted,
            fontSize = 15.sp,
            lineHeight = 21.sp,
        )
        Column(Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            starters.forEachIndexed { i, id ->
                val question = str(id)
                GlassButton(question, Modifier.fillMaxWidth().enter(140 + i * 50)) { ask(question) }
            }
        }
    }
}

@Composable
private fun Mine(m: HermesUiMessage) {
    val pop = remember { Animatable(if (m.id.startsWith("local-u")) .9f else 1f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(.7f, 520f)) }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Text(
            m.text,
            Modifier.padding(start = 48.dp)
                .graphicsLayer {
                    scaleX = pop.value
                    scaleY = pop.value
                    transformOrigin = TransformOrigin(1f, 1f)
                }
                .background(ink, RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp))
                .padding(16.dp, 11.dp),
            color = base,
            fontSize = 15.sp,
            lineHeight = 21.sp,
        )
    }
}

@Composable
private fun Reply(h: Hub, m: HermesUiMessage) {
    Column(Modifier.fillMaxWidth().padding(end = 12.dp)) {
        val time = remember(m.createdAt) {
            runCatching {
                    java.time.Instant.parse(m.createdAt)
                        .atZone(ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofPattern("HH:mm"))
                }
                .getOrNull()
        }
        val meta = listOfNotNull(m.title, time).joinToString(" · ")
        if (meta.isNotEmpty()) Caption(meta, Modifier.padding(bottom = 6.dp))
        Stream(m.text, m.done)
        if (m.facts.isNotEmpty())
            Column(
                Modifier.padding(top = 12.dp)
                    .fillMaxWidth()
                    .enter()
                    .background(glass, RoundedCornerShape(18.dp))
                    .border(1.dp, edge, RoundedCornerShape(18.dp))
                    .padding(16.dp, 6.dp)
            ) {
                m.facts.forEachIndexed { i, f ->
                    if (i > 0) HorizontalDivider(color = edge)
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 9.dp),
                        Arrangement.SpaceBetween,
                        Alignment.CenterVertically,
                    ) {
                        Text(f.label, Modifier.weight(1f), color = muted, fontSize = 14.sp)
                        Text(f.value, fontFamily = mono, fontSize = 14.sp)
                    }
                }
            }
        if (m.failed) Note(str(R.string.hermes_offline_title))
        val date = remember(m.relatedDate) { runCatching { LocalDate.parse(m.relatedDate) }.getOrNull() }
        if (date != null && date <= h.today && m.source != "chat")
            GlassButton(
                str(R.string.hermes_open_day, date.format(DateTimeFormatter.ofPattern("d MMM"))),
                Modifier.padding(top = 10.dp),
            ) {
                h.date = date
                h.tab = Tab.Food
                h.chatOpen = false
            }
    }
}

/** Hermes is working: three breathing dots and, when known, what it is doing right now. */
@Composable
private fun Typing(vm: HermesChatViewModel, modifier: Modifier) {
    val beat = phase(1100)
    Row(modifier.semantics(true) {}, verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.background(glass, RoundedCornerShape(18.dp))
                .border(1.dp, edge, RoundedCornerShape(18.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            val dot = ink
            repeat(3) { i ->
                Canvas(Modifier.size(7.dp)) {
                    val t = ((beat.value - i * .18f + 1f) % 1f)
                    val lift = if (t < .5f) kotlin.math.sin(t * 2 * Math.PI).toFloat() else 0f
                    drawCircle(
                        dot.copy(alpha = .3f + .6f * lift),
                        size.width / 2 * (.8f + .2f * lift),
                    )
                }
            }
        }
        AnimatedContent(
            vm.activeTool,
            Modifier.padding(start = 12.dp),
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
            label = "tool",
        ) { tool ->
            if (tool != null) Caption(str(toolLabelRes(tool)))
        }
    }
}

@Composable
private fun Composer(
    h: Hub,
    draft: String,
    onDraft: (String) -> Unit,
    dictate: () -> Unit,
    send: () -> Unit,
) {
    val vm = h.chat
    val canSend = draft.isNotBlank() && !vm.thinking
    Row(
        Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        CameraButton(50.dp) { h.camera() }
        Row(
            Modifier.weight(1f)
                .heightIn(min = 50.dp)
                .shadow(6.dp, RoundedCornerShape(25.dp), ambientColor = Ink.copy(.25f))
                .background(strong, RoundedCornerShape(25.dp))
                .border(1.dp, edge, RoundedCornerShape(25.dp))
                .padding(start = 18.dp, end = 5.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            BasicTextField(
                draft,
                onDraft,
                Modifier.weight(1f).padding(vertical = 10.dp),
                maxLines = 6,
                textStyle = TextStyle(color = ink, fontFamily = ui, fontSize = 15.sp, lineHeight = 20.sp),
                cursorBrush = SolidColor(ink),
                decorationBox = { field ->
                    Box {
                        if (draft.isEmpty())
                            Text(str(R.string.hermes_composer_placeholder), color = muted, fontSize = 15.sp)
                        field()
                    }
                },
            )
            val ready = draft.isNotBlank()
            val fill by animateColorAsState(if (ready) ink else Color.Transparent, tween(160), label = "send")
            Box(
                Modifier.padding(start = 6.dp)
                    .size(40.dp)
                    .background(fill, CircleShape)
                    .tap(
                        str(if (ready) R.string.hermes_send else R.string.hermes_dictate),
                        enabled = if (ready) canSend else true,
                    ) {
                        if (ready) send() else dictate()
                    },
                contentAlignment = Alignment.Center,
            ) {
                AnimatedContent(
                    ready,
                    transitionSpec = {
                        (scaleIn(tween(180), .6f) + fadeIn(tween(140))) togetherWith
                            (scaleOut(tween(120), .6f) + fadeOut(tween(100)))
                    },
                    label = "mic",
                ) { send ->
                    Icon(
                        if (send) Icons.Rounded.ArrowUpward else Icons.Rounded.Mic,
                        null,
                        Modifier.size(20.dp),
                        tint = if (send) base.copy(if (canSend) 1f else .5f) else muted,
                    )
                }
            }
        }
    }
}

/**
 * Streaming reply. The whole text is laid out from the first frame (unrevealed characters are
 * transparent), so lines never re-wrap and nothing below jumps; a steady cursor reveals it with a
 * short soft edge and speeds up when the stream gets ahead, so bursty chunks read as even typing.
 */
@Composable
private fun Stream(text: String, done: Boolean) {
    val motion = LocalMotion.current
    var shown by remember { mutableFloatStateOf(if (done || !motion) text.length.toFloat() else 0f) }
    LaunchedEffect(text, motion) {
        if (!motion) {
            shown = text.length.toFloat()
            return@LaunchedEffect
        }
        var last = 0L
        while (shown < text.length) {
            withFrameNanos { now ->
                val ms = if (last == 0L) 16f else (now - last) / 1_000_000f
                last = now
                val speed = maxOf(55f, (text.length - shown) * 3.5f)
                shown = minOf(text.length.toFloat(), shown + speed * ms / 1000f)
            }
        }
    }
    val color = ink
    val visible = shown.coerceAtMost(text.length.toFloat())
    val styled =
        if (visible >= text.length) AnnotatedString(text)
        else
            buildAnnotatedString {
                append(text)
                val edge = 12f
                val from = (visible - edge).toInt().coerceAtLeast(0)
                val to = kotlin.math.ceil(visible).toInt().coerceAtMost(text.length)
                for (i in from until to)
                    addStyle(
                        SpanStyle(color = color.copy(alpha = ((visible - i) / edge).coerceIn(0f, 1f))),
                        i,
                        i + 1,
                    )
                if (to < text.length) addStyle(SpanStyle(color = Color.Transparent), to, text.length)
            }
    Text(
        styled,
        fontFamily = serif,
        fontSize = 18.sp,
        lineHeight = 26.sp,
        letterSpacing = (-.2).sp,
    )
}
