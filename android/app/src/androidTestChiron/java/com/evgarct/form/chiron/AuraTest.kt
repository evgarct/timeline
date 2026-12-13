package com.evgarct.form.chiron

import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.SnackbarHost
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.evgarct.form.FormApp
import com.evgarct.form.R
import com.evgarct.form.core.theme.ThemeMode
import com.evgarct.form.data.models.*
import com.evgarct.form.ui.hermes.HermesChatViewModel
import com.evgarct.form.ui.hermes.HermesUiMessage
import com.evgarct.form.ui.nutrition.NutritionViewModel
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AuraTest {
    @org.junit.Before
    fun emulatorOnly() {
        org.junit.Assume.assumeTrue(
            android.os.Build.MODEL.contains("sdk", ignoreCase = true) &&
                !app.settings.contains("profile")
        )
    }

    @get:Rule val rule = createComposeRule()
    private val app
        get() = FormApp.instance

    private fun capture(name: String) {
        rule.waitForIdle()
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        File(app.getExternalFilesDir(null), "aura-$name.png").outputStream().use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun shellOpensChatAndReturnsToDay() {
        val h = Hub()
        rule.setContent {
            ChironTheme { ChironRoot(h, "Eva", null, {}, {}) }
        }
        rule
            .onNodeWithContentDescription(app.getString(R.string.hermes_open_button))
            .assertExists()
            .performClick()
        rule.onNodeWithContentDescription(app.getString(R.string.hermes_close)).assertIsDisplayed()
        capture("chat")
        rule.onNodeWithContentDescription(app.getString(R.string.hermes_close)).performClick()
        rule.onNodeWithContentDescription(app.getString(R.string.ch_day)).assertIsDisplayed()
    }

    @Test
    fun dockTargetsStayInPlaceDuringRapidSelection() {
        val hub = Hub()
        rule.setContent {
            ChironTheme {
                hub.chat = viewModel<HermesChatViewModel>()
                Dock(hub, Modifier.width(320.dp))
            }
        }
        val controls = listOf(R.string.ch_camera, R.string.ch_day, R.string.ch_food,
            R.string.ch_export, R.string.hermes_open_button).map {
            rule.onNodeWithContentDescription(app.getString(it))
        }
        fun bounds() = controls.map { it.fetchSemanticsNode().boundsInRoot }
        val initial = bounds()
        check(initial.zipWithNext().all { (left, right) -> left.right <= right.left })
        rule.mainClock.autoAdvance = false
        for (index in listOf(3, 2, 1)) {
            controls[index].performClick()
            rule.mainClock.advanceTimeBy(64)
            controls[index].assertIsSelected()
            check(bounds() == initial)
        }
        rule.mainClock.autoAdvance = true
    }

    @Test
    fun profileAvatarStaysFixedWhileTabsSwitch() {
        val h = Hub()
        rule.setContent { ChironTheme { ChironRoot(h, "Eva", null, {}, {}) } }
        val profile = rule.onNodeWithContentDescription(app.getString(R.string.ch_profile))
        val initial = profile.fetchSemanticsNode().boundsInRoot
        rule.mainClock.autoAdvance = false
        for (tab in listOf(R.string.ch_food, R.string.ch_export, R.string.ch_day)) {
            rule.onNodeWithContentDescription(app.getString(tab)).performClick()
            for (frame in 0 until 6) {
                rule.mainClock.advanceTimeBy(48)
                check(profile.fetchSemanticsNode().boundsInRoot == initial)
            }
        }
        rule.mainClock.autoAdvance = true
    }

    @Test
    fun launcherIconUsesNightPaletteAndSameCompactMark() {
        fun icon(mode: Int): android.graphics.drawable.AdaptiveIconDrawable {
            val config = Configuration(app.resources.configuration).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or mode
            }
            val context = app.createConfigurationContext(config)
            val activity = context.packageManager.getLaunchIntentForPackage(app.packageName)!!
                .resolveActivityInfo(context.packageManager, 0)
            return context.getDrawable(activity.iconResource) as android.graphics.drawable.AdaptiveIconDrawable
        }
        fun render(layer: android.graphics.drawable.Drawable): Bitmap {
            val bitmap = Bitmap.createBitmap(108, 108, Bitmap.Config.ARGB_8888)
            layer.setBounds(0, 0, 108, 108)
            layer.draw(android.graphics.Canvas(bitmap))
            return bitmap
        }
        val day = icon(Configuration.UI_MODE_NIGHT_NO)
        val night = icon(Configuration.UI_MODE_NIGHT_YES)
        // Full icons as the launcher draws them (circle mask), saved for visual review.
        for ((name, ic) in listOf("day" to day, "night" to night)) {
            val size = 432
            val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(out)
            val clip = android.graphics.Path().apply {
                addCircle(size / 2f, size / 2f, size / 2f, android.graphics.Path.Direction.CW)
            }
            canvas.drawColor(if (name == "day") 0xFFE9E6EE.toInt() else 0xFF0B0B0E.toInt())
            canvas.clipPath(clip)
            // An adaptive icon shows the middle 72 of its 108 units.
            canvas.scale(1.5f, 1.5f, size / 2f, size / 2f)
            for (layer in listOf(ic.background, ic.foreground)) {
                layer.setBounds(0, 0, size, size)
                layer.draw(canvas)
            }
            File(app.getExternalFilesDir(null), "aura-icon-$name.png").outputStream().use {
                out.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        check(android.graphics.Color.luminance(render(day.background).getPixel(54, 54)) > .5f)
        val darkAura = render(night.background)
        check(android.graphics.Color.luminance(darkAura.getPixel(54, 54)) < .2f)
        val stops = listOf(21 to 21, 87 to 21, 21 to 87, 87 to 87)
        check(stops.map { (x, y) -> darkAura.getPixel(x, y) }.distinct().size == stops.size)
        val mark = render(night.foreground)
        check(android.graphics.Color.luminance(mark.getPixel(54, 54)) > .5f)
        val widths = (0 until mark.width).filter { x ->
            (0 until mark.height).any { y -> android.graphics.Color.alpha(mark.getPixel(x, y)) > 127 }
        }
        check(widths.first() + widths.last() == 107 && widths.size in 34..37)
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            val mono = render(checkNotNull(night.monochrome))
            check(android.graphics.Color.alpha(mono.getPixel(54, 54)) == 255)
        }
    }

    @Test
    fun russianDayAndQuestion() {
        val hub = Hub().apply { minute = 760 }
        val localized =
            Configuration(app.resources.configuration).apply {
                setLocale(java.util.Locale.forLanguageTag("ru"))
            }
        val ctx = app.createConfigurationContext(localized)
        val asking = mutableStateOf(false)
        rule.setContent {
            CompositionLocalProvider(
                LocalConfiguration provides localized,
                LocalResources provides ctx.resources,
            ) {
                ChironTheme {
                    hub.food = viewModel<NutritionViewModel>()
                    hub.chat = viewModel<HermesChatViewModel>()
                    val question =
                        MealPhotoBatch(
                            "q",
                            hub.today.toString(),
                            "Europe/Prague",
                            "lunch",
                            status = "needs_clarification",
                            clarificationQuestion = "Это курица или индейка?",
                            clarificationOptions = listOf("Курица", "Индейка", "Другое"),
                        )
                    Box(Modifier.fillMaxSize().systemBarsPadding()) {
                        Aura(AuraState.LUNCH)
                        Day(
                            hub,
                            AuraState.LUNCH,
                            meals(
                                emptyList(),
                                if (asking.value) listOf(question) else emptyList(),
                                emptyList(),
                            ),
                            6240,
                            null,
                            remember { mutableStateMapOf() },
                        )
                        Dock(hub, Modifier.align(Alignment.BottomCenter))
                    }
                }
            }
        }
        capture("ru")
        rule.runOnIdle { asking.value = true }
        rule.onNodeWithText("Индейка").assertIsDisplayed()
        capture("question")
    }

    @Test
    fun cameraShutterRestoreAndDiscard() {
        val hub = Hub()
        val instrumentation =
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        if (
            app.checkSelfPermission(android.Manifest.permission.CAMERA) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
        )
            instrumentation.uiAutomation.grantRuntimePermission(
                app.packageName,
                android.Manifest.permission.CAMERA,
            )
        val restoration = StateRestorationTester(rule)
        restoration.setContent { ChironTheme { Camera(hub, Launch("camera")) {} } }
        val shutter = hasContentDescription(app.getString(R.string.ch_photo)) and hasClickAction()
        val send = hasContentDescription(app.getString(R.string.food_capture_send_count, 1))
        rule.waitUntil(15000) {
            if (rule.onAllNodes(send).fetchSemanticsNodes().isNotEmpty()) true
            else {
                rule.onNode(shutter).performClick()
                Thread.sleep(500)
                false
            }
        }
        capture("camera")
        restoration.emulateSavedInstanceStateRestore()
        rule.onNode(send).assertIsDisplayed()
        rule.onNodeWithContentDescription(app.getString(R.string.common_close)).performClick()
        rule.onNodeWithText(app.getString(R.string.food_capture_discard_confirm)).performClick()
        rule.runOnIdle { check(app.mealPhotoQueueStore.snapshot().isEmpty()) }
    }

    @Test
    fun dayProfileAndTargets() {
        val entries =
            listOf(
                FoodEntry(
                    "sample",
                    occurredAt = "2026-06-01T07:00:00Z",
                    timezone = "UTC",
                    mealType = MealType.BREAKFAST,
                    quantity = FoodQuantity.Grams(200.0),
                    productSnapshot =
                        FoodProductSnapshot(
                            "Oats",
                            nutrients =
                                listOf("energy_kcal", "protein", "fat", "carbohydrates", "fiber")
                                    .zip(listOf(420.0, 41.0, 72.0, 118.0, 5.0))
                                    .map { NutrientValue(it.first, it.first, it.second) },
                        ),
                )
            )
        val hub = Hub().apply { minute = 760 }
        val original = app.appPreferences.themeMode
        try {
            rule.setContent {
                ChironTheme {
                    hub.food = viewModel<NutritionViewModel>()
                    hub.chat = viewModel<HermesChatViewModel>()
                    Box(Modifier.fillMaxSize()) {
                        Aura(AuraState.LUNCH)
                        Box(Modifier.fillMaxSize().systemBarsPadding()) {
                            when (hub.tab) {
                                Tab.Day ->
                                    Day(
                                        hub,
                                        AuraState.LUNCH,
                                        meals(entries, emptyList(), emptyList()),
                                        6240,
                                        null,
                                        remember { mutableStateMapOf() },
                                    )
                                Tab.Profile -> Profile(hub, "Eva") {}
                                Tab.Export -> Report(hub, entries, 6240, emptyList())
                                Tab.Food -> Diary(hub, emptyList())
                            }
                            ProfileCorner(hub, "Eva", !hub.goalsOpen, Modifier.align(Alignment.TopEnd))
                            if (!hub.goalsOpen)
                                Dock(hub, Modifier.align(Alignment.BottomCenter))
                            SnackbarHost(hub.snack, Modifier.align(Alignment.Center))
                        }
                    }
                }
            }
            rule.runOnIdle { app.appPreferences.updateThemeMode(ThemeMode.LIGHT) }
            capture("light")
            rule.runOnIdle { app.appPreferences.updateThemeMode(ThemeMode.DARK) }
            capture("dark")
            rule.runOnIdle { app.appPreferences.updateThemeMode(ThemeMode.LIGHT) }
            rule.onNodeWithContentDescription(app.getString(R.string.ch_profile)).performClick()
            capture("profile")
            rule.onNodeWithText(app.getString(R.string.ch_nutrition)).performClick()
            rule.onNodeWithText(app.getString(R.string.common_save)).assertIsDisplayed()
            capture("goals")
            rule.runOnIdle { hub.goalsOpen = false }
            rule.onNodeWithContentDescription(app.getString(R.string.ch_export)).performClick()
            capture("export")
            rule.runOnIdle {
                app.nutritionCache.applyOptimisticUpsert(
                    hub.date.at(),
                    java.util.TimeZone.getDefault(),
                    entries.first(),
                )
            }
            rule.onNodeWithContentDescription(app.getString(R.string.ch_food)).performClick()
            rule.onNodeWithText("Oats").assertIsDisplayed()
            capture("food")
            rule.onNodeWithText("Oats").performTouchInput { swipeLeft() }
            rule
                .onNodeWithText(app.getString(R.string.food_capture_undo))
                .assertIsDisplayed()
                .performClick()
            rule.waitUntil(2000) { hub.deleting.isEmpty() }
            rule.onNodeWithText("Oats").assertIsDisplayed()
        } finally {
            rule.runOnIdle { app.appPreferences.updateThemeMode(original) }
        }
    }

    @Test
    fun hermesChatStreamsAnchoredWithoutPaperclip() {
        val h = Hub()
        rule.setContent { ChironTheme { ChironRoot(h, "Eva", null, {}, {}) } }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription(app.getString(R.string.hermes_open_button)).performClick()
        rule.mainClock.advanceTimeBy(220)
        capture("chat-opening")
        rule.mainClock.autoAdvance = true
        rule.onNodeWithContentDescription(app.getString(R.string.hermes_close)).assertIsDisplayed()
        rule.onAllNodesWithContentDescription(app.getString(R.string.hermes_attach_photo))
            .assertCountEquals(0)
        rule.onNodeWithContentDescription(app.getString(R.string.ch_camera)).assertIsDisplayed()
        rule.waitUntil(8000) { !h.chat.loadingHistory }
        capture("chat-empty")

        val question = "How did I eat today?"
        val words = ("Protein is on track at 118 g of 140 g. Calories are 1,640 of 2,100, " +
            "so dinner has room for a full plate. Fibre is low: add vegetables or beans.")
            .split(" ")
        rule.runOnIdle {
            h.chat.messages += HermesUiMessage(id = "local-u-test", mine = true, source = "chat",
                text = question)
        }
        val asked = rule.onNodeWithText(question)
        var top = asked.fetchSemanticsNode().boundsInRoot.top
        var anchor: Float? = null
        for (n in listOf(3, 9, 17, words.size)) {
            val text = words.take(n).joinToString(" ")
            rule.runOnIdle {
                val reply = HermesUiMessage(id = "local-a-test", mine = false, source = "chat",
                    text = text, done = n == words.size)
                val i = h.chat.messages.indexOfFirst { it.id == reply.id }
                if (i >= 0) h.chat.messages[i] = reply else h.chat.messages += reply
            }
            rule.waitForIdle()
            val bottom = rule.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.bottom
            // The growing reply stays pinned above the composer; earlier bubbles only move up.
            check(anchor == null || kotlin.math.abs(bottom - anchor!!) < 2f) { "$bottom vs $anchor" }
            anchor = bottom
            val now = asked.fetchSemanticsNode().boundsInRoot.top
            check(now <= top + 1f) { "question moved down: $top -> $now" }
            top = now
        }
        capture("chat-reply")
        val original = app.appPreferences.themeMode
        try {
            rule.runOnIdle { app.appPreferences.updateThemeMode(ThemeMode.DARK) }
            capture("chat-dark")
        } finally {
            rule.runOnIdle { app.appPreferences.updateThemeMode(original) }
        }
        rule.onNodeWithContentDescription(app.getString(R.string.hermes_close)).performClick()
        rule.onNodeWithContentDescription(app.getString(R.string.ch_day)).assertIsDisplayed()
    }

    @Test
    fun loginFlowValidatesAndSignsIn() {
        var requestedEmail: String? = null
        var verifiedPair: Pair<String, String>? = null
        var signedIn = false
        rule.setContent {
            ChironTheme {
                Box(Modifier.fillMaxSize()) {
                    Login(
                        requestOtp = { email ->
                            requestedEmail = email
                            Result.success(Unit)
                        },
                        verifyOtp = { email, code ->
                            verifiedPair = email to code
                            Result.success(Unit)
                        },
                        onSignedIn = {
                            signedIn = true
                            RestoreOutcome.SignedIn
                        },
                    )
                }
            }
        }
        val emailField = hasSetTextAction()
        rule.onNode(emailField).performTextInput("bad-email")
        rule.onNodeWithText(app.getString(R.string.auth_send)).performClick()
        rule.onNodeWithText(app.getString(R.string.auth_error_email)).assertIsDisplayed()
        assert(requestedEmail == null)

        rule.onNode(emailField).performTextReplacement("demo@example.com")
        capture("login-email")
        rule.onNodeWithText(app.getString(R.string.auth_send)).performClick()
        rule.waitUntil(3000) { requestedEmail == "demo@example.com" }
        rule.onNodeWithText("demo@example.com").assertIsDisplayed()
        capture("login-code")

        rule.onNode(hasSetTextAction()).performTextInput("12")
        rule.onNodeWithText(app.getString(R.string.auth_verify)).performClick()
        rule.onNodeWithText(app.getString(R.string.auth_error_code)).assertIsDisplayed()
        assert(verifiedPair == null)

        rule.onNode(hasSetTextAction()).performTextReplacement("123456")
        rule.onNodeWithText(app.getString(R.string.auth_verify)).performClick()
        rule.waitUntil(3000) { signedIn }
        assert(verifiedPair == ("demo@example.com" to "123456"))
    }
}
