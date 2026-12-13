package com.evgarct.form.ui.hermes

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evgarct.form.R
import com.evgarct.form.core.theme.GreenAccent
import com.evgarct.form.data.hermes.HermesClient
import com.evgarct.form.data.models.MealPhotoBatch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.hypot

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HermesChatScreen(
    open: Boolean,
    revealOrigin: Offset,
    viewModel: HermesChatViewModel,
    screenContext: HermesScreenContext?,
    onOpenNutritionDate: (String) -> Unit,
    onClose: () -> Unit
) {
    val progress by animateFloatAsState(
        targetValue = if (open) 1f else 0f,
        animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
        label = "hermesReveal"
    )
    if (!open && progress == 0f) return
    BackHandler(enabled = open) { onClose() }

    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    var draft by remember { mutableStateOf("") }
    var showContext by remember(open, screenContext?.tabKey) { mutableStateOf(screenContext != null) }
    var attachedBytes by remember { mutableStateOf<ByteArray?>(null) }
    var attachedPreview by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(open) {
        if (open) {
            viewModel.refreshFeed(markRead = true)
        }
    }

    val messages = viewModel.messages
    val clarifications = viewModel.clarificationBatches
    val hasContent = messages.isNotEmpty() || clarifications.isNotEmpty() || viewModel.thinking

    LaunchedEffect(open, messages.size, messages.lastOrNull()?.text?.length, viewModel.thinking, clarifications.size) {
        val total = listState.layoutInfo.totalItemsCount
        if (open && hasContent && total > 0) {
            listState.animateScrollToItem(total - 1)
        }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val encoded = decodeAndCompressJpeg(context, uri)
                if (encoded != null) {
                    attachedBytes = encoded.first
                    attachedPreview = encoded.second
                }
            }
        }
    }

    val speechLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                draft = if (draft.isBlank()) spoken else "$draft $spoken"
            }
        }
    }

    val starters = listOf(
        stringResource(R.string.hermes_starter_1),
        stringResource(R.string.hermes_starter_2),
        stringResource(R.string.hermes_starter_3),
        stringResource(R.string.hermes_starter_4)
    )
    val presets = listOf(
        stringResource(R.string.hermes_preset_day) to starters[0],
        stringResource(R.string.hermes_preset_protein) to starters[0],
        stringResource(R.string.hermes_preset_workout) to starters[2],
        stringResource(R.string.hermes_preset_inbody) to starters[1]
    )

    fun submit(text: String = draft) {
        val clean = text.trim()
        val img = attachedBytes
        if ((clean.isEmpty() && img == null) || viewModel.thinking) return
        viewModel.send(
            question = clean,
            screenContext = if (showContext) screenContext else null,
            attachedImageJpeg = img
        )
        if (text == draft) draft = ""
        attachedBytes = null
        attachedPreview = null
    }

    val toolText = viewModel.activeTool?.let { toolLabelRes(it) }?.let { stringResource(it) }
    val statusText = when {
        !viewModel.hermesConfigured -> stringResource(R.string.hermes_status_not_configured)
        viewModel.thinking || toolText != null -> toolText ?: stringResource(R.string.hermes_status_thinking)
        viewModel.unreachable -> stringResource(R.string.hermes_status_unreachable)
        else -> stringResource(R.string.hermes_status_online)
    }
    val statusDotColor = when {
        !viewModel.hermesConfigured || viewModel.unreachable -> colorScheme.error
        viewModel.thinking || toolText != null -> colorScheme.primary
        else -> GreenAccent
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .drawWithContent {
                val origin = if (revealOrigin == Offset.Unspecified) {
                    Offset(size.width - 48.dp.toPx(), size.height - 96.dp.toPx())
                } else {
                    revealOrigin
                }
                val reach = hypot(
                    maxOf(origin.x, size.width - origin.x),
                    maxOf(origin.y, size.height - origin.y)
                )
                val circle = Path().apply { addOval(Rect(origin, reach * progress)) }
                clipPath(circle) { this@drawWithContent.drawContent() }
            }
            .background(colorScheme.background)
            .clickable(enabled = false, onClick = {})
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 10.dp, top = 12.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(colorScheme.surfaceContainer)
                    .border(1.dp, colorScheme.primary.copy(alpha = 0.35f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                BreathingHermesDot(size = 11.dp, color = colorScheme.primary)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.hermes_title),
                    fontFamily = FontFamily.Serif,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onBackground,
                    lineHeight = 24.sp
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(statusDotColor)
                    )
                    Text(
                        text = statusText,
                        fontSize = 12.sp,
                        color = if (viewModel.thinking || toolText != null) colorScheme.primary else colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (messages.any { it.source == "chat" }) {
                Text(
                    text = stringResource(R.string.hermes_new_chat),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.primary,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { viewModel.newChat() }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }

            IconButton(
                onClick = onClose,
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.hermes_close),
                    tint = colorScheme.onBackground
                )
            }
        }

        HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f), thickness = 0.8.dp)

        // Dismissible Context Banner
        AnimatedVisibility(
            visible = showContext && screenContext != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            screenContext?.let { ctx ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colorScheme.primaryContainer.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 18.dp, top = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colorScheme.background.copy(alpha = 0.35f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Restaurant,
                                contentDescription = null,
                                tint = colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ctx.eyebrow,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp,
                                color = colorScheme.primary
                            )
                            if (ctx.summary.isNotBlank()) {
                                Text(
                                    text = ctx.summary,
                                    fontSize = 13.sp,
                                    color = colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(
                            onClick = { showContext = false },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = null,
                                tint = colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        // Main feed or Empty Hero
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            state = listState,
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            if (!hasContent) {
                item(key = "hero") {
                    Column(modifier = Modifier.padding(top = 8.dp)) {
                        Text(
                            text = stringResource(R.string.hermes_hero_title),
                            fontFamily = FontFamily.Serif,
                            fontSize = 38.sp,
                            lineHeight = 40.sp,
                            color = colorScheme.onBackground
                        )
                        Text(
                            text = stringResource(R.string.hermes_hero_accent),
                            fontFamily = FontFamily.Serif,
                            fontStyle = FontStyle.Italic,
                            fontSize = 38.sp,
                            lineHeight = 42.sp,
                            color = colorScheme.primary
                        )
                        Text(
                            text = if (viewModel.hermesConfigured) {
                                stringResource(R.string.hermes_hero_subtitle)
                            } else {
                                stringResource(R.string.hermes_not_configured_hint)
                            },
                            fontSize = 14.5.sp,
                            lineHeight = 21.sp,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 12.dp)
                        )
                    }
                }
                itemsIndexed(starters, key = { idx, _ -> "starter-$idx" }) { index, prompt ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = viewModel.hermesConfigured) { submit(prompt) }
                    ) {
                        HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.6f))
                        Row(
                            modifier = Modifier.padding(vertical = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = (index + 1).toString().padStart(2, '0'),
                                fontFamily = FontFamily.Serif,
                                fontStyle = FontStyle.Italic,
                                fontSize = 16.sp,
                                color = colorScheme.primary,
                                modifier = Modifier.padding(top = 3.dp)
                            )
                            Text(
                                text = prompt,
                                fontFamily = FontFamily.Serif,
                                fontSize = 20.sp,
                                lineHeight = 25.sp,
                                color = colorScheme.onBackground,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            } else {
                // Unified chronological Form reports + chat turns
                items(messages, key = { it.id }) { msg ->
                    if (msg.mine) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (msg.hasAttachment) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = colorScheme.surfaceContainerHigh
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CameraAlt,
                                            contentDescription = null,
                                            tint = colorScheme.primary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = stringResource(R.string.hermes_photo_attached),
                                            fontSize = 12.sp,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            Text(
                                text = msg.text,
                                fontFamily = FontFamily.Serif,
                                fontStyle = FontStyle.Italic,
                                fontSize = 22.sp,
                                lineHeight = 27.sp,
                                textAlign = TextAlign.End,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.widthIn(max = 300.dp)
                            )
                        }
                    } else {
                        HermesAssistantMessageRow(
                            message = msg,
                            onOpenDay = { iso ->
                                onClose()
                                onOpenNutritionDate(iso)
                            }
                        )
                    }
                }

                // Inline rare clarification cards right inside Hermes Chat
                items(clarifications, key = { "clarify-${it.id}" }) { batch ->
                    HermesClarificationCard(
                        batch = batch,
                        onSelectOption = { answer -> viewModel.answerClarification(batch.id, answer) },
                        onFocusComposer = {
                            runCatching { focusRequester.requestFocus() }
                            keyboard?.show()
                        }
                    )
                }

                if (viewModel.thinking) {
                    item(key = "thinking") {
                        Row(
                            modifier = Modifier.padding(start = 2.dp, top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            repeat(3) { i -> HermesTypingDot(delayMs = i * 160) }
                            if (toolText != null) {
                                Text(
                                    text = toolText,
                                    fontSize = 13.sp,
                                    color = colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (viewModel.unreachable) {
                item(key = "offline-banner") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colorScheme.errorContainer.copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.hermes_offline_title),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.hermes_offline_body),
                                    fontSize = 12.sp,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // Quick preset chips once conversation has started
        if (hasContent) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                presets.forEach { (label, prompt) ->
                    Surface(
                        onClick = { submit(prompt) },
                        enabled = viewModel.hermesConfigured && !viewModel.thinking,
                        shape = CircleShape,
                        color = colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant)
                    ) {
                        Text(
                            text = label,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }

        // Attached photo chip above composer
        if (attachedPreview != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Image(
                            bitmap = attachedPreview!!.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(9.dp))
                        )
                        Text(
                            text = stringResource(R.string.hermes_photo_attached),
                            fontSize = 12.5.sp,
                            color = colorScheme.onSurface
                        )
                        IconButton(
                            onClick = {
                                attachedBytes = null
                                attachedPreview = null
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = null,
                                tint = colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }

        // Bottom Composer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 14.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 54.dp),
                shape = RoundedCornerShape(28.dp),
                color = colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(
                        onClick = {
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(colorScheme.surfaceContainerHigh)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CameraAlt,
                            contentDescription = stringResource(R.string.hermes_attach_photo),
                            tint = colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (draft.isEmpty()) {
                            Text(
                                text = stringResource(R.string.hermes_composer_placeholder),
                                fontSize = 15.5.sp,
                                color = colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 120.dp)
                                .focusRequester(focusRequester),
                            enabled = viewModel.hermesConfigured,
                            textStyle = TextStyle(
                                fontSize = 15.5.sp,
                                lineHeight = 21.sp,
                                color = colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(colorScheme.primary),
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Send
                            ),
                            keyboardActions = KeyboardActions(onSend = { submit() })
                        )
                    }

                    IconButton(
                        onClick = {
                            runCatching {
                                speechLauncher.launch(
                                    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                )
                            }
                        },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = stringResource(R.string.hermes_dictate),
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }

            val canSend = viewModel.hermesConfigured && !viewModel.thinking && (draft.isNotBlank() || attachedBytes != null)
            Surface(
                onClick = { submit() },
                enabled = canSend,
                shape = CircleShape,
                color = if (canSend) colorScheme.primary else colorScheme.primary.copy(alpha = 0.35f),
                modifier = Modifier.size(54.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowUpward,
                        contentDescription = stringResource(R.string.hermes_send),
                        tint = colorScheme.onPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HermesAssistantMessageRow(
    message: HermesUiMessage,
    onOpenDay: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val eyebrow = remember(message.title, message.createdAt, message.source) {
        if (message.source == "chat" && message.title.isNullOrBlank()) null
        else buildString {
            append((message.title ?: message.source).uppercase(Locale.getDefault()))
            val time = formatShortTimestamp(message.createdAt)
            if (time != null) {
                append(" · ")
                append(time)
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (eyebrow != null) {
            Text(
                text = eyebrow,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp,
                color = colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 22.dp)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 7.dp)
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (message.failed) colorScheme.error else colorScheme.primary)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = message.text,
                    fontSize = 15.sp,
                    lineHeight = 23.sp,
                    color = if (message.failed) colorScheme.onSurfaceVariant else colorScheme.onBackground
                )
                if (message.done && message.facts.isNotEmpty()) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        message.facts.forEach { fact ->
                            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.65f))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = fact.label,
                                    fontSize = 13.5.sp,
                                    color = colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = fact.value,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    fontFamily = FontFamily.Monospace,
                                    color = colorScheme.onBackground,
                                    textAlign = TextAlign.End
                                )
                            }
                        }
                    }
                }
                if (message.source != "chat" && !message.relatedDate.isNullOrBlank()) {
                    Surface(
                        onClick = { onOpenDay(message.relatedDate) },
                        shape = CircleShape,
                        color = colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant)
                    ) {
                        Text(
                            text = stringResource(R.string.hermes_open_day, formatShortDate(message.relatedDate)),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HermesClarificationCard(
    batch: MealPhotoBatch,
    onSelectOption: (String) -> Unit,
    onFocusComposer: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, colorScheme.primary),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = stringResource(R.string.hermes_clarify_title).uppercase(androidx.compose.ui.platform.LocalConfiguration.current.locales[0]),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp,
                    color = colorScheme.primary
                )
            }
            Text(
                text = batch.clarificationQuestion.orEmpty(),
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                lineHeight = 20.sp,
                color = colorScheme.onSurface
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                batch.clarificationOptions.forEach { option ->
                    Surface(
                        onClick = { onSelectOption(option) },
                        shape = CircleShape,
                        color = colorScheme.primaryContainer,
                        border = BorderStroke(1.dp, colorScheme.primary)
                    ) {
                        Text(
                            text = option,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp)
                        )
                    }
                }
                Surface(
                    onClick = onFocusComposer,
                    shape = CircleShape,
                    color = colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant)
                ) {
                    Text(
                        text = stringResource(R.string.hermes_clarify_write),
                        fontSize = 12.5.sp,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HermesTypingDot(delayMs: Int) {
    val colorScheme = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "hermesTyping")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 1200
                0f at 0
                1f at 480
                0f at 960
                0f at 1200
            },
            repeatMode = RepeatMode.Restart,
            initialStartOffset = StartOffset(delayMs)
        ),
        label = "typingPhase"
    )
    Box(
        modifier = Modifier
            .size(7.dp)
            .graphicsLayer {
                alpha = 0.25f + phase * 0.75f
                translationY = -3.dp.toPx() * phase
            }
            .background(colorScheme.primary, CircleShape)
    )
}

internal fun toolLabelRes(category: HermesClient.Companion.ToolCategory): Int = when (category) {
    HermesClient.Companion.ToolCategory.WRITING_FORM -> R.string.hermes_tool_writing
    HermesClient.Companion.ToolCategory.READING_NUTRITION -> R.string.hermes_tool_nutrition
    HermesClient.Companion.ToolCategory.READING_WORKOUT -> R.string.hermes_tool_workout
    HermesClient.Companion.ToolCategory.READING_BODY -> R.string.hermes_tool_body
    HermesClient.Companion.ToolCategory.READING_FORM -> R.string.hermes_tool_form
    HermesClient.Companion.ToolCategory.PREPARING_TOOLS -> R.string.hermes_tool_preparing
    HermesClient.Companion.ToolCategory.SEARCHING -> R.string.hermes_tool_searching
    HermesClient.Companion.ToolCategory.RECALLING -> R.string.hermes_tool_recalling
    HermesClient.Companion.ToolCategory.VISION -> R.string.hermes_tool_vision
    HermesClient.Companion.ToolCategory.WORKING -> R.string.hermes_tool_working
}

private fun formatShortTimestamp(iso: String): String? {
    if (iso.isBlank()) return null
    return runCatching {
        Instant.parse(iso)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("d MMM · HH:mm", Locale.getDefault()))
    }.getOrNull()
}

private fun formatShortDate(isoDate: String): String = runCatching {
    java.time.LocalDate.parse(isoDate)
        .format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))
}.getOrDefault(isoDate)

internal suspend fun decodeAndCompressJpeg(context: Context, uri: Uri): Pair<ByteArray, Bitmap>? =
    withContext(Dispatchers.IO) {
        runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
            val decoded = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: return@runCatching null
            val maxDim = 1280
            val scaled = if (decoded.width > maxDim || decoded.height > maxDim) {
                val ratio = minOf(maxDim.toFloat() / decoded.width, maxDim.toFloat() / decoded.height)
                Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * ratio).toInt().coerceAtLeast(1),
                    (decoded.height * ratio).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                decoded
            }
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
            out.toByteArray() to scaled
        }.getOrNull()
    }
