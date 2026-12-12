package com.evgarct.form.chiron

import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import androidx.activity.compose.*
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.evgarct.form.R
import com.evgarct.form.data.models.*
import com.evgarct.form.ui.nutrition.capture.*
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.launch

@Composable
internal fun voice(onText: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            res.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.let(onText)
        }
    return {
        runCatching {
                launcher.launch(
                    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(
                            RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                        )
                        .putExtra(
                            RecognizerIntent.EXTRA_LANGUAGE,
                            Locale.getDefault().toLanguageTag(),
                        )
                )
            }
            .onFailure {
                android.widget.Toast.makeText(
                        context,
                        R.string.common_unavailable,
                        android.widget.Toast.LENGTH_SHORT,
                    )
                    .show()
            }
    }
}

// Keep only file references in saved state, never the photo bytes or CameraX bindings.
private val shotSaver =
    listSaver<List<CapturedShot>, String>(
        save = { shots ->
            shots.flatMap { listOf(it.id, it.previewFile.path, it.detectedBarcode.orEmpty()) }
        },
        restore = { fields ->
            fields.chunked(3).mapNotNull { (id, path, barcode) ->
                val file = File(path)
                if (file.isFile) CapturedShot(id, file, barcode.ifEmpty { null }) else null
            }
        },
    )

@Composable
internal fun Camera(h: Hub, launch: Launch, close: (LocalPendingPhotoBatch?) -> Unit) {
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA) == 0
        )
    }
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            granted = it
        }
    var capture by remember { mutableStateOf<ImageCapture?>(null) }
    var camera by remember { mutableStateOf<androidx.camera.core.Camera?>(null) }
    var flash by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val flare = remember { Animatable(0f) }
    var barcode by remember { mutableStateOf<String?>(null) }
    var mode by remember { mutableIntStateOf(0) }
    var shots by rememberSaveable(stateSaver = shotSaver) {
        mutableStateOf(emptyList<CapturedShot>())
    }
    var date by rememberSaveable { mutableStateOf((launch.date ?: h.today).at()) }
    var meal by rememberSaveable { mutableStateOf(launch.meal ?: Slot.now(h.minute).meal) }
    var imported by rememberSaveable { mutableStateOf(false) }
    var note by rememberSaveable { mutableStateOf("") }
    var details by rememberSaveable { mutableStateOf(false) }
    var preview by remember { mutableStateOf<Int?>(null) }
    var discard by remember { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }
    fun exit() {
        if (!busy) {
            if (shots.isEmpty()) close(null) else discard = true
        }
    }
    BackHandler { exit() }
    fun importPhotos(uris: List<Uri>, initial: Boolean = false) {
        scope.launch {
            busy = true
            val added = copyGalleryUrisToDraftFiles(context, uris, 10 - shots.size)
            shots = shots + added
            if (initial) imported = true
            busy = false
            if (added.isEmpty())
                snack.showSnackbar(resources.getString(R.string.common_unavailable))
        }
    }
    LaunchedEffect(Unit) {
        if (launch.photos.isNotEmpty()) {
            if (!imported) importPhotos(launch.photos, initial = true)
        } else if (!granted) permission.launch(android.Manifest.permission.CAMERA)
    }
    val gallery =
        rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) {
            if (it.isNotEmpty()) importPhotos(it)
        }
    fun pick() {
        gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
    val dictate = voice { spoken ->
        if (shots.isEmpty()) {
            h.chatOpen = true
            h.dictation = spoken
            close(null)
        } else {
            note = spoken
            details = true
        }
    }
    fun submit() {
        if (busy || shots.isEmpty()) return
        busy = true
        scope.launch {
            val batch = runCatching {
                enqueueFoodCaptureBatch(context, shots, date, meal, note)
            }.getOrNull()
            busy = false
            if (batch != null) {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                close(batch)
            } else snack.showSnackbar(resources.getString(R.string.ch_save_error))
        }
    }
    fun shoot() {
        if (!granted) {
            permission.launch(android.Manifest.permission.CAMERA)
            return
        }
        if (mode == 2) {
            dictate()
            return
        }
        val c = capture ?: return
        if (busy || shots.size >= 10) return
        busy = true
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch {
            flare.snapTo(.8f)
            flare.animateTo(0f, tween(80))
        }
        c.flashMode = if (flash) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
        val file = File(context.cacheDir, "food_capture_drafts/" + UUID.randomUUID() + ".jpg")
        file.parentFile?.mkdirs()
        val code = barcode
        c.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    busy = false
                    shots = shots + CapturedShot(previewFile = file, detectedBarcode = code)
                }

                override fun onError(error: ImageCaptureException) {
                    busy = false
                    scope.launch { snack.showSnackbar(resources.getString(R.string.ch_save_error)) }
                }
            },
        )
    }
    val frost = Color.White.copy(.22f)
    Box(Modifier.fillMaxSize().background(Color(0xFF171411))) {
        if (granted)
            Box(
                Modifier.fillMaxSize().pointerInput(camera) {
                    detectTransformGestures { _, _, factor, _ ->
                        camera?.let { c ->
                            c.cameraInfo.zoomState.value?.let { z ->
                                c.cameraControl.setZoomRatio(
                                    (z.zoomRatio * factor).coerceIn(z.minZoomRatio, z.maxZoomRatio)
                                )
                            }
                        }
                    }
                }
            ) {
                FoodCameraPreview(
                    { cam, cap ->
                        camera = cam
                        capture = cap
                    },
                    { barcode = it },
                )
            }
        else
            GlassButton(
                str(R.string.food_capture_permission_body),
                Modifier.align(Alignment.Center).padding(24.dp),
                true,
            ) {
                permission.launch(android.Manifest.permission.CAMERA)
            }
        Box(
            Modifier.fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Black.copy(.42f),
                            Color.Transparent,
                            Color.Transparent,
                            Color.Black.copy(.75f),
                        )
                    )
                )
        )
        if (granted)
            Canvas(
                Modifier.align(Alignment.Center)
                    .offset(y = (-50).dp)
                    .fillMaxWidth(.74f)
                    .aspectRatio(1f)
            ) {
                repeat(4) {
                    rotate(it * 90f) {
                        val l = 32.dp.toPx()
                        drawLine(Color.White, Offset(l, 0f), Offset.Zero, 2.dp.toPx())
                        drawLine(Color.White, Offset.Zero, Offset(0f, l), 2.dp.toPx())
                    }
                }
            }
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = flare.value }.background(Color.White))
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(16.dp, 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                IconButton({ exit() }, Modifier.background(frost, RoundedCornerShape(12.dp))) {
                    Icon(Icons.Rounded.Close, str(R.string.common_close), tint = Color.White)
                }
                val window = Slot.entries.firstOrNull { it.meal == meal }
                val suffix = if (meal == MealType.SNACK) "" else " · " + clock(window!!.end)
                Text(
                    str(captureMealLabelRes(meal)) + suffix,
                    Modifier.background(frost, RoundedCornerShape(32.dp))
                        .tap { details = true }
                        .padding(16.dp, 11.dp),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                )
                IconButton(
                    { flash = !flash },
                    Modifier.background(frost, RoundedCornerShape(12.dp)),
                ) {
                    Icon(
                        if (flash) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                        str(R.string.ch_flash),
                        tint = Color.White,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            if (barcode != null && mode == 1)
                Text(str(R.string.food_capture_barcode_ready), color = Color.White)
            AnimatedVisibility(shots.isNotEmpty()) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    shots.forEachIndexed { i, shot ->
                        AsyncImage(
                            shot.previewFile,
                            str(R.string.ch_photo),
                            Modifier.size(54.dp).clip(Squircle).tap { preview = i },
                            contentScale = ContentScale.Crop,
                        )
                    }
                }
            }
            Row(
                Modifier.padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(R.string.ch_photo, R.string.ch_label, R.string.ch_voice).forEachIndexed {
                    i,
                    id ->
                    Caption(
                        str(id),
                        Modifier.background(
                                if (i == mode) Color.White else Color.Transparent,
                                RoundedCornerShape(18.dp),
                            )
                            .tap {
                                mode = i
                                if (i == 2) dictate()
                            }
                            .padding(12.dp, 7.dp),
                        10,
                        if (i == mode) Ink else Color.White,
                    )
                }
            }
            Box(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                IconButton(
                    { pick() },
                    Modifier.align(Alignment.CenterStart).background(frost, Squircle),
                    enabled = !busy && shots.size < 10,
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, str(R.string.ch_gallery), tint = Color.White)
                }
                Box(
                    Modifier.size(80.dp)
                        .tap(str(R.string.ch_photo), !busy) { shoot() }
                        .border(3.dp, Color.White, RoundedCornerShape(22.dp))
                        .padding(8.dp)
                        .background(Color.White, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(30.dp), color = Ink)
                }
                if (shots.isEmpty())
                    IconButton(
                        dictate,
                        Modifier.align(Alignment.CenterEnd).background(frost, Squircle),
                    ) {
                        Icon(Icons.Rounded.Mic, str(R.string.ch_voice), tint = Color.White)
                    }
                else
                    IconButton(
                        { submit() },
                        Modifier.align(Alignment.CenterEnd).background(Color.White, Squircle),
                        enabled = !busy,
                    ) {
                        Icon(
                            Icons.Rounded.Send,
                            str(R.string.food_capture_send_count, shots.size),
                            tint = Ink,
                        )
                    }
            }
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).padding(bottom = 140.dp))
    }
    if (details)
        FoodCaptureSendSheet(
            shots,
            date,
            meal,
            note,
            busy,
            { date = it },
            { meal = it },
            { note = it },
            {
                details = false
                preview = it
            },
            { pick() },
            { details = false },
            { submit() },
        )
    preview?.let { i ->
        FoodCapturePhotoPreviewDialog(
            shots,
            i,
            { preview = null },
            { shot ->
                shots = shots - shot
                preview = null
                scope.launch {
                    if (
                        snack.showSnackbar(
                            resources.getString(R.string.food_capture_photo_deleted),
                            resources.getString(R.string.food_capture_undo),
                            duration = SnackbarDuration.Short,
                        ) == SnackbarResult.ActionPerformed && shots.size < 10
                    )
                        shots = shots + shot
                    else shot.previewFile.delete()
                }
            },
            { shot ->
                shots = shots - shot
                shot.previewFile.delete()
                preview = null
            },
        )
    }
    if (discard)
        AlertDialog(
            onDismissRequest = { discard = false },
            title = { Text(str(R.string.food_capture_discard_title, shots.size)) },
            confirmButton = {
                TextButton({
                    shots.forEach { it.previewFile.delete() }
                    discard = false
                    close(null)
                }) {
                    Text(str(R.string.food_capture_discard_confirm))
                }
            },
            dismissButton = {
                TextButton({ discard = false }) { Text(str(R.string.common_cancel)) }
            },
        )
}
