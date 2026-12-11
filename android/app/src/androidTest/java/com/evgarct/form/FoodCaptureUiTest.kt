package com.evgarct.form

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.evgarct.form.core.theme.FormTheme
import com.evgarct.form.data.models.LocalPendingPhoto
import com.evgarct.form.data.models.LocalPendingPhotoBatch
import com.evgarct.form.data.models.MealPhotoBatch
import com.evgarct.form.data.models.MealType
import com.evgarct.form.ui.nutrition.capture.CapturedShot
import com.evgarct.form.ui.nutrition.capture.FoodCaptureSendSheet
import com.evgarct.form.ui.nutrition.capture.LocalUploadingBatchCard
import com.evgarct.form.ui.nutrition.capture.RemoteMealPhotoBatchCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.Date

class FoodCaptureUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val ctx: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun sendSheetAllowsSwitchingMealAndSubmitting() {
        var chosenMeal = MealType.LUNCH
        var submitted = false
        val dummyShot = CapturedShot(previewFile = File("/nonexistent/test.jpg"))

        composeRule.setContent {
            FormTheme {
                FoodCaptureSendSheet(
                    shots = listOf(dummyShot),
                    selectedDate = Date(),
                    selectedMeal = chosenMeal,
                    note = "",
                    isSubmitting = false,
                    onDateChange = {},
                    onMealChange = { chosenMeal = it },
                    onNoteChange = {},
                    onInspectPhoto = {},
                    onAddFromGallery = {},
                    onDismiss = {},
                    onSend = { submitted = true }
                )
            }
        }

        composeRule.onNodeWithText(ctx.getString(R.string.food_capture_send_title)).assertIsDisplayed()
        composeRule.onNodeWithText(ctx.getString(R.string.nutrition_meal_dinner)).performClick()
        assertEquals(MealType.DINNER, chosenMeal)

        composeRule.onNodeWithText(ctx.getString(R.string.food_capture_send_cta, 1)).assertIsEnabled().performClick()
        assertTrue(submitted)
    }

    @Test
    fun clarificationCardSubmitsQuickReplyChip() {
        var replied: String? = null
        val batch = MealPhotoBatch(
            id = "00000000-0000-0000-0000-000000000001",
            mealDate = "2026-12-11",
            timezone = "Europe/Prague",
            mealType = "lunch",
            status = "needs_clarification",
            clarificationQuestion = "How much Greek yogurt did you eat?",
            clarificationOptions = listOf("Half (90 g)", "Whole tub (180 g)")
        )

        composeRule.setContent {
            FormTheme {
                RemoteMealPhotoBatchCard(
                    batch = batch,
                    onOpenPhotos = {},
                    onAnswerClarification = { replied = it },
                    onRetry = {}
                )
            }
        }

        composeRule.onNodeWithText("How much Greek yogurt did you eat?").assertIsDisplayed()
        composeRule.onNodeWithText("Half (90 g)").performClick()
        assertEquals("Half (90 g)", replied)
    }

    @Test
    fun localUploadingCardDisplaysProgressAndOfflineQueue() {
        val localBatch = LocalPendingPhotoBatch(
            localId = "local-1",
            mealDate = "2026-12-11",
            timezone = "Europe/Prague",
            mealType = "lunch",
            photos = listOf(
                LocalPendingPhoto("/a.jpg", "/at.jpg", 100, 100, 1000, 200),
                LocalPendingPhoto("/b.jpg", "/bt.jpg", 100, 100, 1000, 200),
                LocalPendingPhoto("/c.jpg", "/ct.jpg", 100, 100, 1000, 200)
            ),
            uploadedCount = 2
        )

        composeRule.setContent {
            FormTheme {
                LocalUploadingBatchCard(batch = localBatch, onRetry = {})
            }
        }

        composeRule.onNodeWithText(ctx.getString(R.string.food_capture_uploading_progress, 2, 3)).assertIsDisplayed()
        composeRule.onNodeWithText(ctx.getString(R.string.food_capture_offline_queue)).assertIsDisplayed()
    }
}
