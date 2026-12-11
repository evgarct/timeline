package com.evgarct.form

import com.evgarct.form.data.models.CreateMealPhotoBatchRequest
import com.evgarct.form.data.models.CreateMealPhotoItemRequest
import com.evgarct.form.data.models.MealType
import com.evgarct.form.data.models.PatchMealPhotoBatchRequest
import com.evgarct.form.ui.nutrition.capture.defaultMealForNow
import com.evgarct.form.ui.nutrition.capture.formatMealDateIso
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class FoodCaptureStateTest {

    @Test
    fun defaultMealForNowMapsHoursToExpectedMealType() {
        fun calAt(hour: Int): Calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 15)
        }
        assertEquals(MealType.BREAKFAST, defaultMealForNow(calAt(8)))
        assertEquals(MealType.LUNCH, defaultMealForNow(calAt(13)))
        assertEquals(MealType.DINNER, defaultMealForNow(calAt(19)))
        assertEquals(MealType.SNACK, defaultMealForNow(calAt(23)))
    }

    @Test
    fun formatMealDateIsoUsesExpectedYyyyMmDd() {
        val tz = TimeZone.getTimeZone("UTC")
        val cal = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 11, 13, 42, 0)
        }
        assertEquals("2026-12-11", formatMealDateIso(cal.time, tz))
    }

    @OptIn(ExperimentalSerializationApi::class)
    @Test
    fun requestJsonOmitsNullOptionalFields() {
        val json = Json { encodeDefaults = true; explicitNulls = false }
        val createJson = json.encodeToString(
            CreateMealPhotoBatchRequest(
                mealDate = "2026-12-11",
                timezone = "Europe/Prague",
                mealType = "dinner",
                note = null,
                photos = listOf(CreateMealPhotoItemRequest(sizeBytes = 100_000, detectedBarcode = null))
            )
        )
        assertFalse("Create JSON must not contain null: $createJson", createJson.contains(":null"))

        val patchJson = json.encodeToString(PatchMealPhotoBatchRequest(action = "complete"))
        assertFalse("Patch JSON must not contain null: $patchJson", patchJson.contains(":null"))
    }
}
