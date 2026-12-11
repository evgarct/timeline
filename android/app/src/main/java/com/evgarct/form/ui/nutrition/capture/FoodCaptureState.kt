package com.evgarct.form.ui.nutrition.capture

import android.content.Context
import android.net.Uri
import com.evgarct.form.FormApp
import com.evgarct.form.R
import com.evgarct.form.data.models.LocalPendingPhoto
import com.evgarct.form.data.models.LocalPendingPhotoBatch
import com.evgarct.form.data.models.MealType
import com.evgarct.form.data.nutrition.MealPhotoImageProcessor
import com.evgarct.form.work.MealPhotoUploadWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

const val MAX_CAPTURE_PHOTOS = 10

data class CapturedShot(
    val id: String = UUID.randomUUID().toString(),
    val previewFile: File,
    val detectedBarcode: String? = null
)

fun defaultMealForNow(calendar: Calendar = Calendar.getInstance()): MealType {
    val hour = calendar.get(Calendar.HOUR_OF_DAY)
    return when (hour) {
        in 5..10 -> MealType.BREAKFAST
        in 11..15 -> MealType.LUNCH
        in 16..21 -> MealType.DINNER
        else -> MealType.SNACK
    }
}

fun formatMealDateIso(date: Date, timeZone: TimeZone = TimeZone.getDefault()): String {
    val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    fmt.timeZone = timeZone
    return fmt.format(date)
}

fun isSameLocalDay(a: Date, b: Date): Boolean {
    val calA = Calendar.getInstance().apply { time = a }
    val calB = Calendar.getInstance().apply { time = b }
    return calA.get(Calendar.YEAR) == calB.get(Calendar.YEAR) &&
        calA.get(Calendar.DAY_OF_YEAR) == calB.get(Calendar.DAY_OF_YEAR)
}

fun captureMealLabelRes(meal: MealType): Int = when (meal) {
    MealType.BREAKFAST -> R.string.nutrition_meal_breakfast
    MealType.LUNCH -> R.string.nutrition_meal_lunch
    MealType.DINNER -> R.string.nutrition_meal_dinner
    MealType.SNACK -> R.string.nutrition_meal_snack
}

/**
 * Normalizes every shot into app-private storage, persists a [LocalPendingPhotoBatch], and schedules
 * expedited WorkManager upload so the phone can be locked immediately after tapping Send.
 */
suspend fun enqueueFoodCaptureBatch(
    context: Context,
    shots: List<CapturedShot>,
    mealDate: Date,
    mealType: MealType,
    note: String?
): LocalPendingPhotoBatch? = withContext(Dispatchers.IO) {
    if (shots.isEmpty()) return@withContext null
    val localBatchId = UUID.randomUUID().toString()
    val prepared = mutableListOf<LocalPendingPhoto>()
    for (shot in shots) {
        val item = MealPhotoImageProcessor.prepareFromFile(
            context = context,
            localBatchId = localBatchId,
            sourceFile = shot.previewFile,
            detectedBarcode = shot.detectedBarcode
        )
        if (item != null) prepared.add(item)
    }
    if (prepared.isEmpty()) return@withContext null

    val tz = TimeZone.getDefault()
    val batch = LocalPendingPhotoBatch(
        localId = localBatchId,
        mealDate = formatMealDateIso(mealDate, tz),
        timezone = tz.id,
        mealType = mealType.name.lowercase(),
        note = note?.trim()?.takeIf { it.isNotEmpty() },
        photos = prepared
    )
    FormApp.instance.mealPhotoQueueStore.enqueue(batch)
    MealPhotoUploadWorker.enqueue(context.applicationContext)
    // Remove temporary camera/gallery draft copies immediately now that normalized files are queued.
    shots.forEach { it.previewFile.delete() }
    batch
}

suspend fun copyGalleryUrisToDraftFiles(
    context: Context,
    uris: List<Uri>,
    remainingSlots: Int
): List<CapturedShot> = withContext(Dispatchers.IO) {
    val draftDir = File(context.cacheDir, "food_capture_drafts").apply { mkdirs() }
    uris.take(remainingSlots).mapNotNull { uri ->
        val out = File(draftDir, "gal_${UUID.randomUUID()}.jpg")
        val copied = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                out.outputStream().use { output -> input.copyTo(output) }
                true
            } ?: false
        }.getOrDefault(false)
        if (copied && out.length() > 0L) CapturedShot(previewFile = out) else {
            out.delete()
            null
        }
    }
}
