package com.evgarct.form.ui.nutrition.capture

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.evgarct.form.R
import com.evgarct.form.core.theme.GreenAccent
import com.evgarct.form.data.models.LocalPendingPhotoBatch
import com.evgarct.form.data.models.MealType
import com.evgarct.form.data.models.icon
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors

@Composable
fun FoodCaptureScreen(
    initialDate: Date = Date(),
    initialMeal: MealType = defaultMealForNow(),
    initialSharedUris: List<Uri> = emptyList(),
    onClose: () -> Unit,
    onSubmitted: (LocalPendingPhotoBatch) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colorScheme = MaterialTheme.colorScheme
    val snackbarHostState = remember { SnackbarHostState() }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted -> hasCameraPermission = granted }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission && initialSharedUris.isEmpty()) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    var shots by remember { mutableStateOf<List<CapturedShot>>(emptyList()) }
    var selectedDate by remember { mutableStateOf(initialDate) }
    var selectedMeal by remember { mutableStateOf(initialMeal) }
    var note by remember { mutableStateOf("") }
    var flashOn by remember { mutableStateOf(false) }
    var zoomRatio by remember { mutableFloatStateOf(1f) }
    var liveBarcode by remember { mutableStateOf<String?>(null) }
    var isTakingPhoto by remember { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }
    var showSendSheet by remember { mutableStateOf(false) }
    var previewIndex by remember { mutableStateOf<Int?>(null) }
    var showDiscardDialog by remember { mutableStateOf(false) }

    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }

    // Import photos shared from system Gallery / Camera via Android Share intent
    LaunchedEffect(initialSharedUris) {
        if (initialSharedUris.isNotEmpty()) {
            val imported = copyGalleryUrisToDraftFiles(context, initialSharedUris, MAX_CAPTURE_PHOTOS)
            if (imported.isNotEmpty()) {
                shots = imported
                showSendSheet = true
            }
        }
    }

    val galleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(MAX_CAPTURE_PHOTOS)
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val remaining = (MAX_CAPTURE_PHOTOS - shots.size).coerceAtLeast(0)
            if (remaining == 0) return@launch
            val added = copyGalleryUrisToDraftFiles(context, uris, remaining)
            if (added.isNotEmpty()) shots = shots + added
        }
    }

    fun requestClose() {
        if (shots.isEmpty()) onClose() else showDiscardDialog = true
    }

    BackHandler { requestClose() }

    val deletedMsg = stringResource(R.string.food_capture_photo_deleted)
    val undoLabel = stringResource(R.string.food_capture_undo)

    fun removeShotWithUndo(shot: CapturedShot) {
        val oldList = shots
        val removedIndex = oldList.indexOfFirst { it.id == shot.id }
        if (removedIndex < 0) return
        shots = oldList.filterNot { it.id == shot.id }
        previewIndex = null
        scope.launch {
            val result = snackbarHostState.showSnackbar(
                message = deletedMsg,
                actionLabel = undoLabel,
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                val restored = shots.toMutableList()
                restored.add(removedIndex.coerceAtMost(restored.size), shot)
                shots = restored
            }
        }
    }

    fun submitNow() {
        if (shots.isEmpty() || isSubmitting) return
        isSubmitting = true
        scope.launch {
            val batch = enqueueFoodCaptureBatch(
                context = context,
                shots = shots,
                mealDate = selectedDate,
                mealType = selectedMeal,
                note = note
            )
            isSubmitting = false
            if (batch != null) {
                showSendSheet = false
                onSubmitted(batch)
            }
        }
    }

    fun snapPhoto() {
        val capture = imageCapture ?: return
        if (isTakingPhoto || shots.size >= MAX_CAPTURE_PHOTOS) return
        isTakingPhoto = true
        capture.flashMode = if (flashOn) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF

        val draftDir = File(context.cacheDir, "food_capture_drafts").apply { mkdirs() }
        val photoFile = File(draftDir, "cap_${UUID.randomUUID()}.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(photoFile).build()
        val barcodeSnapshot = liveBarcode

        capture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    isTakingPhoto = false
                    shots = shots + CapturedShot(previewFile = photoFile, detectedBarcode = barcodeSnapshot)
                }

                override fun onError(exception: ImageCaptureException) {
                    isTakingPhoto = false
                    photoFile.delete()
                }
            }
        )
    }

    val todayLabel = stringResource(R.string.nutrition_today)
    val dateChipText = remember(selectedDate, todayLabel) {
        if (isSameLocalDay(selectedDate, Date())) {
            todayLabel
        } else {
            SimpleDateFormat("d MMM", Locale.getDefault()).format(selectedDate)
        }
    }
    val mealName = stringResource(captureMealLabelRes(selectedMeal))

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0908))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Fixed 52dp Top Camera Bar (all 48dp hit targets, unobstructed viewfinder)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = { requestClose() },
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(colorScheme.surfaceContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.common_close),
                            tint = colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Tappable "Сегодня · Обед ▾" pill -> opens FormModalSheet
                Surface(
                    onClick = { showSendSheet = true },
                    shape = CircleShape,
                    color = if (shots.isNotEmpty()) colorScheme.primaryContainer else colorScheme.surfaceContainer,
                    border = BorderStroke(
                        1.dp,
                        if (shots.isNotEmpty()) colorScheme.primary else colorScheme.outlineVariant
                    ),
                    modifier = Modifier.height(44.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(start = 14.dp, end = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = selectedMeal.icon,
                            contentDescription = null,
                            tint = if (shots.isNotEmpty()) colorScheme.onPrimaryContainer else colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "$dateChipText · $mealName",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (shots.isNotEmpty()) colorScheme.onPrimaryContainer else colorScheme.onSurface
                        )
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = if (shots.isNotEmpty()) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                IconButton(
                    onClick = {
                        flashOn = !flashOn
                        boundCamera?.cameraControl?.enableTorch(false)
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(if (flashOn) colorScheme.primaryContainer else colorScheme.surfaceContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (flashOn) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                            contentDescription = null,
                            tint = if (flashOn) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Consistent 3:4 CameraX Viewfinder (zero layout jump between 0 and N shots!)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(3f / 4f)
                        .clip(RoundedCornerShape(24.dp))
                        .background(colorScheme.surface)
                        .pointerInput(boundCamera) {
                            detectTransformGestures { _, _, zoom, _ ->
                                val cam = boundCamera ?: return@detectTransformGestures
                                val state = cam.cameraInfo.zoomState.value ?: return@detectTransformGestures
                                val next = (state.zoomRatio * zoom).coerceIn(state.minZoomRatio, state.maxZoomRatio)
                                zoomRatio = next
                                cam.cameraControl.setZoomRatio(next)
                            }
                        }
                ) {
                    if (hasCameraPermission) {
                        FoodCameraPreview(
                            onCameraBound = { cam, capture ->
                                boundCamera = cam
                                imageCapture = capture
                            },
                            onBarcodeDetected = { code -> liveBarcode = code }
                        )

                        // Bottom gradient scrim + live ML Kit barcode badge + zoom pills
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, Color(0xB80A0908))
                                    )
                                )
                                .padding(bottom = 12.dp, top = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (liveBarcode != null) {
                                Surface(
                                    shape = CircleShape,
                                    color = Color(0xC415130F),
                                    border = BorderStroke(1.dp, GreenAccent.copy(alpha = 0.5f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircleOutline,
                                            contentDescription = null,
                                            tint = GreenAccent,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = stringResource(R.string.food_capture_barcode_ready),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = Color.White
                                        )
                                    }
                                }
                            }

                            ZoomPillRow(
                                currentZoom = zoomRatio,
                                onSelectZoom = { target ->
                                    val cam = boundCamera ?: return@ZoomPillRow
                                    val state = cam.cameraInfo.zoomState.value ?: return@ZoomPillRow
                                    val clamped = target.coerceIn(state.minZoomRatio, state.maxZoomRatio)
                                    zoomRatio = clamped
                                    cam.cameraControl.setZoomRatio(clamped)
                                }
                            )
                        }
                    } else {
                        CameraPermissionRationale(
                            onOpenSettings = {
                                val intent = Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null)
                                )
                                context.startActivity(intent)
                            },
                            onPickGallery = {
                                galleryPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        )
                    }
                }
            }

            // Reserved 114dp Tray Band (identical height at 0 and N photos -> zero jump!)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(114.dp)
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                if (shots.isEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = stringResource(R.string.food_capture_hint_title),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFFFBF9F4),
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.food_capture_hint_subtitle, dateChipText, mealName),
                            fontSize = 12.sp,
                            color = Color(0xFFA8A196),
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.food_capture_count_of_max, shots.size, MAX_CAPTURE_PHOTOS),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFFA8A196)
                            )
                            Text(
                                text = stringResource(R.string.food_capture_tap_to_check),
                                fontSize = 12.sp,
                                color = Color(0xFFA8A196)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LazyRow(
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(end = 4.dp)
                            ) {
                                itemsIndexed(shots, key = { _, s -> s.id }) { idx, shot ->
                                    Box(
                                        modifier = Modifier
                                            .size(width = 62.dp, height = 74.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .border(1.5.dp, Color(0x38FBF9F4), RoundedCornerShape(12.dp))
                                            .clickable { previewIndex = idx }
                                    ) {
                                        AsyncImage(
                                            model = shot.previewFile,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .padding(5.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xC815130F))
                                                .padding(horizontal = 5.dp, vertical = 1.dp)
                                        ) {
                                            Text(
                                                text = "${idx + 1}",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color.White
                                            )
                                        }
                                    }
                                }
                            }

                            Surface(
                                onClick = { showSendSheet = true },
                                shape = RoundedCornerShape(16.dp),
                                color = colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, colorScheme.outlineVariant),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Tune,
                                        contentDescription = null,
                                        tint = colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.food_capture_note_button),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Fixed 112dp Bottom Camera Dock (Gallery left, Shutter dead-center, 1-tap Send right)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp)
                    .padding(horizontal = 16.dp)
            ) {
                Surface(
                    onClick = {
                        galleryPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(52.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = stringResource(R.string.food_capture_pick_gallery),
                            tint = colorScheme.onSurface,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                // Dead-center Shutter button (never moves horizontally!)
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(76.dp)
                        .clip(CircleShape)
                        .border(3.dp, Color(0xFFFBF9F4), CircleShape)
                        .clickable(enabled = hasCameraPermission && !isTakingPhoto && shots.size < MAX_CAPTURE_PHOTOS) {
                            snapPhoto()
                        }
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(
                            if (shots.size < MAX_CAPTURE_PHOTOS && hasCameraPermission) {
                                Color(0xFFFBF9F4)
                            } else {
                                Color(0x55FBF9F4)
                            }
                        )
                )

                // Direct 1-tap Send pill (disabled when 0 shots, primary when >= 1)
                Button(
                    onClick = { submitNow() },
                    enabled = shots.isNotEmpty() && !isSubmitting,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colorScheme.primary,
                        contentColor = colorScheme.onPrimary,
                        disabledContainerColor = colorScheme.surfaceContainer,
                        disabledContentColor = colorScheme.outline
                    ),
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .height(48.dp)
                ) {
                    Text(
                        text = if (shots.isEmpty()) {
                            stringResource(R.string.food_capture_send)
                        } else {
                            stringResource(R.string.food_capture_send_count, shots.size)
                        },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 116.dp)
        )
    }

    val activePreviewIdx = previewIndex
    if (activePreviewIdx != null && shots.isNotEmpty()) {
        FoodCapturePhotoPreviewDialog(
            shots = shots,
            initialIndex = activePreviewIdx,
            onDismiss = { previewIndex = null },
            onDelete = { shot -> removeShotWithUndo(shot) },
            onRetake = { shot ->
                shots = shots.filterNot { it.id == shot.id }
                previewIndex = null
            }
        )
    }

    if (showSendSheet) {
        FoodCaptureSendSheet(
            shots = shots,
            selectedDate = selectedDate,
            selectedMeal = selectedMeal,
            note = note,
            isSubmitting = isSubmitting,
            onDateChange = { selectedDate = it },
            onMealChange = { selectedMeal = it },
            onNoteChange = { note = it },
            onInspectPhoto = { idx ->
                showSendSheet = false
                previewIndex = idx
            },
            onAddFromGallery = {
                galleryPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onDismiss = { showSendSheet = false },
            onSend = { submitNow() }
        )
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text(stringResource(R.string.food_capture_discard_title, shots.size)) },
            confirmButton = {
                TextButton(onClick = {
                    showDiscardDialog = false
                    shots.forEach { it.previewFile.delete() }
                    onClose()
                }) {
                    Text(stringResource(R.string.food_capture_discard_confirm), color = colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }
}

@Composable
private fun ZoomPillRow(
    currentZoom: Float,
    onSelectZoom: (Float) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val stops = listOf(0.6f to ".6×", 1.0f to "1×", 2.0f to "2×")
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(Color(0xAD15130F))
            .border(1.dp, Color(0x22FBF9F4), CircleShape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        stops.forEach { (value, label) ->
            val selected = kotlin.math.abs(currentZoom - value) < 0.35f
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (selected) colorScheme.primaryContainer else Color.Transparent)
                    .clickable { onSelectZoom(value) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) colorScheme.onPrimaryContainer else Color(0xCCA8A196)
                )
            }
        }
    }
}

@Composable
private fun CameraPermissionRationale(
    onOpenSettings: () -> Unit,
    onPickGallery: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.food_capture_permission_title),
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.food_capture_permission_body),
            fontSize = 14.sp,
            color = colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(20.dp))
        Button(onClick = onOpenSettings, shape = CircleShape) {
            Text(stringResource(R.string.food_capture_open_settings))
        }
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(onClick = onPickGallery, shape = CircleShape) {
            Text(stringResource(R.string.food_capture_pick_gallery))
        }
    }
}

@OptIn(ExperimentalGetImage::class)
@Composable
internal fun FoodCameraPreview(
    onCameraBound: (Camera, ImageCapture) -> Unit,
    onBarcodeDetected: (String?) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember { BarcodeScanning.getClient() }
    val providerFuture = remember { ProcessCameraProvider.getInstance(context) }
    val disposed = remember { java.util.concurrent.atomic.AtomicBoolean(false) }

    DisposableEffect(Unit) {
        onDispose {
            disposed.set(true)
            if (providerFuture.isDone) runCatching { providerFuture.get().unbindAll() }
            executor.shutdown()
            scanner.close()
        }
    }

    AndroidView(
        factory = { ctx ->
            val previewView = PreviewView(ctx).apply {
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FILL_CENTER
            }
            providerFuture.addListener({
                if (disposed.get()) return@addListener
                val cameraProvider = providerFuture.get()
                val preview = Preview.Builder()
                    .setTargetAspectRatio(AspectRatio.RATIO_4_3)
                    .build()
                    .also { it.setSurfaceProvider(previewView.surfaceProvider) }

                val imageCapture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .setTargetAspectRatio(AspectRatio.RATIO_4_3)
                    .build()

                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { imgAnalysis ->
                        imgAnalysis.setAnalyzer(executor) { imageProxy ->
                            val mediaImage = imageProxy.image
                            if (mediaImage != null) {
                                val input = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
                                scanner.process(input)
                                    .addOnSuccessListener { codes ->
                                        val code = codes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                                        onBarcodeDetected(code)
                                    }
                                    .addOnCompleteListener { imageProxy.close() }
                            } else {
                                imageProxy.close()
                            }
                        }
                    }

                runCatching {
                    cameraProvider.unbindAll()
                    val camera = cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        imageCapture,
                        analysis
                    )
                    onCameraBound(camera, imageCapture)
                }
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        },
        modifier = Modifier.fillMaxSize()
    )
}
