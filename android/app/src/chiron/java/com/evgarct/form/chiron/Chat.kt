package com.evgarct.form.chiron

import android.net.Uri
import androidx.activity.compose.*
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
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
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import coil.compose.AsyncImage
import com.evgarct.form.R
import com.evgarct.form.data.models.*
import com.evgarct.form.ui.hermes.*
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun ChatOverlay(h: Hub, state: AuraState) {
    var progress by remember { mutableFloatStateOf(0f) }
    PredictiveBackHandler(h.chatOpen && h.capture == null) { events ->
        try {
            events.collect { progress = it.progress }
            h.chatOpen = false
        } catch (_: CancellationException) {} finally {
            progress = 0f
        }
    }
    LaunchedEffect(h.chatOpen) {
        if (h.chatOpen && !h.chat.thinking) h.chat.refreshFeed(true)
    }
    AnimatedVisibility(
        h.chatOpen,
        enter = fadeIn(tween(370)) + scaleIn(tween(380, easing = Ease), initialScale = .94f),
        exit = fadeOut(tween(160)) + scaleOut(tween(170), targetScale = .94f),
    ) {
        val vm = h.chat
        val list = rememberLazyListState()
        val context = LocalContext.current
        var draft by rememberSaveable { mutableStateOf("") }
        var image by remember { mutableStateOf<Uri?>(null) }
        var sending by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val dictate = voice { draft = (draft + " " + it).trim() }
        LaunchedEffect(h.dictation) {
            if (h.dictation.isNotBlank()) {
                draft = (draft + " " + h.dictation).trim()
                h.dictation = ""
            }
        }
        val gallery =
            rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) {
                image = it
            }
        val canSend = draft.isNotBlank() || image != null
        val messages = vm.messages.toList()
        LaunchedEffect(messages.lastOrNull()?.text, vm.thinking, image) {
            if (messages.isNotEmpty()) list.animateScrollToItem(0)
        }
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    scaleX = 1 - progress * .08f
                    scaleY = scaleX
                    translationX = progress * size.width * .12f
                }
                .background(base)
                .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
        ) {
            Aura(state, true)
            Column(
                Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(horizontal = 16.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().height(58.dp).padding(start = 60.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        str(R.string.hermes_title),
                        fontFamily = serif,
                        fontSize = 22.sp,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        { h.chatOpen = false },
                        Modifier.background(strong, Squircle).size(42.dp),
                    ) {
                        Icon(Icons.Rounded.Close, str(R.string.hermes_close))
                    }
                }
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(),
                    state = list,
                    reverseLayout = true,
                    contentPadding = PaddingValues(6.dp, 14.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.Bottom),
                ) {
                    if (vm.thinking) item { Caption(str(R.string.hermes_status_thinking)) }
                    if (!vm.hermesConfigured || vm.unreachable)
                        item {
                            Note(
                                str(
                                    if (vm.unreachable) R.string.hermes_offline_body
                                    else R.string.hermes_status_not_configured
                                )
                            )
                        }
                    items(vm.clarificationBatches, key = { it.id }) { b ->
                        Column {
                            Hero(
                                b.clarificationQuestion ?: str(R.string.hermes_clarify_title),
                                "",
                                21,
                            )
                            Answers(b.clarificationOptions) {
                                vm.answerClarification(b.id, b.clarificationOptions[it])
                            }
                        }
                    }
                    if (messages.isEmpty() && !vm.loadingHistory)
                        item {
                            val question = str(R.string.hermes_starter_1)
                            Column {
                                Hero(
                                    str(R.string.hermes_hero_title),
                                    str(R.string.hermes_hero_accent),
                                    30,
                                )
                                GlassButton(question, Modifier.padding(top = 16.dp)) {
                                    h.send(question)
                                }
                            }
                        }
                    items(messages.asReversed(), key = { it.id }) { m ->
                        Column(
                            Modifier.fillMaxWidth()
                                .animateItem(
                                    fadeInSpec = tween(250),
                                    placementSpec = spring(stiffness = 400f),
                                ),
                            horizontalAlignment = if (m.mine) Alignment.End else Alignment.Start,
                        ) {
                            if (m.mine) {
                                val pop = remember {
                                    Animatable(if (m.id.startsWith("local-")) .85f else 1f)
                                }
                                LaunchedEffect(Unit) { pop.animateTo(1f, spring(.7f, 440f)) }
                                Text(
                                    m.text,
                                    Modifier.widthIn(max = 290.dp)
                                        .graphicsLayer {
                                            scaleX = pop.value
                                            scaleY = scaleX
                                        }
                                        .background(
                                            ink,
                                            RoundedCornerShape(20.dp, 20.dp, 5.dp, 20.dp),
                                        )
                                        .padding(16.dp, 12.dp),
                                    color = base,
                                )
                            } else {
                                val time = runCatching {
                                    java.time.Instant.parse(m.createdAt)
                                        .atZone(ZoneId.systemDefault())
                                        .format(DateTimeFormatter.ofPattern("HH:mm"))
                                }.getOrNull()
                                Caption(
                                    listOfNotNull(time, m.title).joinToString(" · "),
                                    Modifier.padding(bottom = 7.dp),
                                )
                                Stream(m.text, m.done)
                                m.facts.forEach { f ->
                                    Row(
                                        Modifier.fillMaxWidth().padding(top = 6.dp),
                                        Arrangement.SpaceBetween,
                                    ) {
                                        Text(f.label, color = muted)
                                        Text(f.value, fontWeight = FontWeight.Bold)
                                    }
                                }
                                if (m.failed) Note(str(R.string.hermes_offline_title))
                                val date = runCatching {
                                    LocalDate.parse(m.relatedDate)
                                }.getOrNull()
                                if (date != null && date <= h.today && m.source != "chat")
                                    GlassButton(
                                        str(
                                            R.string.hermes_open_day,
                                            date.format(DateTimeFormatter.ofPattern("d MMM")),
                                        ),
                                        Modifier.padding(top = 8.dp),
                                    ) {
                                        h.date = date
                                        h.tab = Tab.Food
                                        h.chatOpen = false
                                    }
                            }
                        }
                    }
                }
                AnimatedVisibility(image != null, enter = expandVertically() + fadeIn()) {
                    AsyncImage(
                        image,
                        str(R.string.hermes_photo_attached),
                        Modifier.size(62.dp).clip(Squircle).tap { image = null },
                        contentScale = ContentScale.Crop,
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    CameraButton(50.dp) { h.camera() }
                    Row(
                        Modifier.weight(1f)
                            .animateContentSize()
                            .background(strong, RoundedCornerShape(18.dp))
                            .padding(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicTextField(
                            draft,
                            { draft = it },
                            Modifier.weight(1f).padding(start = 11.dp),
                            maxLines = 5,
                            textStyle = TextStyle(color = ink, fontFamily = ui, fontSize = 15.sp),
                            cursorBrush = SolidColor(ink),
                            decorationBox = { field ->
                                if (draft.isEmpty()) Text(str(R.string.ch_message), color = muted)
                                field()
                            },
                        )
                        IconButton(
                            {
                                gallery.launch(
                                    PickVisualMediaRequest(
                                        ActivityResultContracts.PickVisualMedia.ImageOnly
                                    )
                                )
                            },
                            Modifier.size(38.dp),
                        ) {
                            Icon(
                                Icons.Rounded.AttachFile,
                                str(R.string.hermes_attach_photo),
                                Modifier.size(19.dp),
                                muted,
                            )
                        }
                        IconButton(
                            {
                                if (!canSend) dictate()
                                else if (!vm.thinking && !sending) {
                                    sending = true
                                    val uri = image
                                    val question = draft
                                    scope.launch {
                                        val jpg = uri?.let {
                                            decodeAndCompressJpeg(context, it)?.first
                                        }
                                        if (uri != null && jpg == null) h.warn()
                                        else {
                                            h.send(question, jpg)
                                            draft = ""
                                            image = null
                                        }
                                        sending = false
                                    }
                                }
                            },
                            Modifier.size(40.dp).background(glass, Squircle),
                            enabled = !sending && !vm.thinking,
                        ) {
                            AnimatedContent(
                                canSend,
                                transitionSpec = {
                                    (scaleIn(initialScale = .6f) + fadeIn()) togetherWith
                                        (scaleOut(targetScale = .65f) + fadeOut(tween(100)))
                                },
                                label = "mic",
                            ) { ready ->
                                Icon(
                                    if (ready) Icons.Rounded.Send else Icons.Rounded.Mic,
                                    str(
                                        if (ready) R.string.hermes_send else R.string.hermes_dictate
                                    ),
                                    Modifier.size(19.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Stream(text: String, done: Boolean) {
    var old by remember { mutableIntStateOf(if (done) text.length else 0) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(text) {
        if (text.length > old) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(120))
        }
        old = text.length
    }
    val color = ink
    Text(
        buildAnnotatedString {
            append(text)
            if (old < text.length)
                addStyle(SpanStyle(color = color.copy(progress.value)), old, text.length)
        },
        fontFamily = serif,
        fontSize = 20.sp,
        lineHeight = 25.sp,
        letterSpacing = (-.4).sp,
    )
}
