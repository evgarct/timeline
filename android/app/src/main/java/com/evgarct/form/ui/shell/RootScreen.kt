package com.evgarct.form.ui.shell

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.evgarct.form.FormApp
import com.evgarct.form.R
import com.evgarct.form.data.models.FoodEntry
import com.evgarct.form.data.models.LocalPendingPhotoBatch
import com.evgarct.form.data.models.MealType
import com.evgarct.form.data.models.NutrientValue
import com.evgarct.form.data.models.NutritionProduct
import com.evgarct.form.data.models.NutritionSummary
import com.evgarct.form.data.models.PhotoItem
import com.evgarct.form.ui.activity.ActivityScreen
import com.evgarct.form.ui.export.ExportScreen
import com.evgarct.form.ui.hermes.HermesChatScreen
import com.evgarct.form.ui.hermes.HermesChatViewModel
import com.evgarct.form.ui.hermes.HermesOrbButton
import com.evgarct.form.ui.hermes.HermesScreenContext
import com.evgarct.form.ui.nutrition.BarcodeScannerSheet
import com.evgarct.form.ui.nutrition.BatchQuantityEditorSheet
import com.evgarct.form.ui.nutrition.FoodEntryEditorSheet
import com.evgarct.form.ui.nutrition.NutrientDetailsSheet
import com.evgarct.form.ui.nutrition.NutritionGoalsSheet
import com.evgarct.form.ui.nutrition.NutritionScreen
import com.evgarct.form.ui.nutrition.ProductSearchSheet
import com.evgarct.form.ui.nutrition.QuantityEditorSheet
import com.evgarct.form.ui.nutrition.capture.FoodCaptureScreen
import com.evgarct.form.ui.nutrition.capture.captureMealLabelRes
import com.evgarct.form.ui.nutrition.capture.defaultMealForNow
import com.evgarct.form.ui.nutrition.capture.formatMealDateIso
import com.evgarct.form.ui.settings.SettingsSheet
import com.evgarct.form.data.models.TimelineEvent
import com.evgarct.form.ui.timeline.InBodyDetailSheet
import com.evgarct.form.ui.timeline.MeasurementEditorSheet
import com.evgarct.form.ui.workout.WorkoutScreen
import com.evgarct.form.ui.timeline.TimelineScreen
import com.evgarct.form.ui.today.PhotoGallerySheet
import com.evgarct.form.ui.today.TodayScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class AppTab { TODAY, ACTIVITY, NUTRITION, WORKOUT, TIMELINE, EXPORT }

data class LaunchCaptureRequest(
    val id: String,
    val sharedUris: List<Uri> = emptyList(),
    val finishAfterSubmit: Boolean = false
)

@Composable
fun RootScreen(
    launchCaptureRequest: LaunchCaptureRequest? = null,
    onConsumeCaptureRequest: () -> Unit = {},
    onFinishActivity: () -> Unit = {},
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableStateOf(AppTab.TODAY) }

    // Food Capture camera mode state (full-screen overlay above bottom bar)
    data class ActiveFoodCapture(
        val initialDate: Date = Date(),
        val sharedUris: List<Uri> = emptyList(),
        val finishAfterSubmit: Boolean = false
    )
    var activeFoodCapture by remember { mutableStateOf<ActiveFoodCapture?>(null) }
    var lastQueuedBatch by remember { mutableStateOf<LocalPendingPhotoBatch?>(null) }

    LaunchedEffect(launchCaptureRequest?.id) {
        if (launchCaptureRequest != null) {
            activeFoodCapture = ActiveFoodCapture(
                initialDate = Date(),
                sharedUris = launchCaptureRequest.sharedUris,
                finishAfterSubmit = launchCaptureRequest.finishAfterSubmit
            )
            onConsumeCaptureRequest()
        }
    }

    // Navigation Sheets
    var showSettings by remember { mutableStateOf(false) }

    // Gallery sheet state
    data class GalleryState(val eventId: String, val photos: List<PhotoItem>, val initialIndex: Int)
    var activeGallery by remember { mutableStateOf<GalleryState?>(null) }

    // Measurement editor state
    var showMeasurementEditor by remember { mutableStateOf(false) }

    // InBody test sheet: the opened test and every test (oldest first) for the trend and the previous-test changes
    data class InBodyState(val event: TimelineEvent.InBody, val tests: List<TimelineEvent.InBody>)
    var activeInBody by remember { mutableStateOf<InBodyState?>(null) }

    // Nutrition sheets state
    data class AddProductState(val mealType: MealType, val date: Date)
    var activeAddProduct by remember { mutableStateOf<AddProductState?>(null) }
    var activeQuantityEditor by remember { mutableStateOf<Pair<NutritionProduct, AddProductState>?>(null) }
    var activeBatchQuantityEditor by remember { mutableStateOf<Pair<List<NutritionProduct>, AddProductState>?>(null) }
    var showBarcodeScanner by remember { mutableStateOf(false) }
    var barcodeNotFound by remember { mutableStateOf(false) }
    var activeEntryEditor by remember { mutableStateOf<FoodEntry?>(null) }
    var showGoalsEditor by remember { mutableStateOf(false) }
    var activeNutrientsList by remember { mutableStateOf<List<NutrientValue>?>(null) }

    val nutritionRepo = FormApp.instance.nutritionRepository
    val nutritionCacheMap by FormApp.instance.nutritionCache.state.collectAsState()
    val barcodeLookupScope = rememberCoroutineScope()

    // Hermes AI Chat overlay & unread background report badge
    val hermesViewModel: HermesChatViewModel = viewModel()
    var hermesOpen by remember { mutableStateOf(false) }
    var hermesOrigin by remember { mutableStateOf(Offset.Unspecified) }

    // Only while the app is on screen: a request every 25 s from the background never lets Neon sleep.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                hermesViewModel.refreshFeed(markRead = hermesOpen)
                delay(25_000)
            }
        }
    }

    val todayDate = remember { Date() }
    val todayIso = remember { formatMealDateIso(todayDate, TimeZone.getDefault()) }
    val todayShort = remember { SimpleDateFormat("d MMM", Locale.getDefault()).format(todayDate) }
    val todayNutritionEntries = remember(nutritionCacheMap) {
        FormApp.instance.nutritionCache.stateFor(todayDate, TimeZone.getDefault()).entries
    }
    val todayNutritionSummary = remember(todayNutritionEntries) {
        NutritionSummary.fromEntries(todayNutritionEntries)
    }
    val hermesContext = HermesScreenContext(
        tabKey = selectedTab.name,
        eyebrow = when (selectedTab) {
            AppTab.TODAY -> stringResource(R.string.hermes_context_today, todayShort)
            AppTab.ACTIVITY -> stringResource(R.string.hermes_context_activity, todayShort)
            AppTab.NUTRITION -> stringResource(R.string.hermes_context_nutrition, todayShort)
            AppTab.WORKOUT -> stringResource(R.string.hermes_context_workout, todayShort)
            AppTab.TIMELINE -> stringResource(R.string.hermes_context_timeline, todayShort)
            AppTab.EXPORT -> stringResource(R.string.hermes_context_export, todayShort)
        },
        summary = if (todayNutritionEntries.isNotEmpty()) {
            "${todayNutritionSummary.calories.toInt()} kcal · P ${todayNutritionSummary.protein.toInt()} g · ${todayNutritionEntries.size}"
        } else {
            ""
        },
        dateIso = todayIso
    )

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.background,
                tonalElevation = 0.dp
            ) {
                NavigationBarItem(
                    selected = selectedTab == AppTab.TODAY,
                    onClick = { selectedTab = AppTab.TODAY },
                    icon = { Icon(Icons.Rounded.Home, contentDescription = "Today") },
                    label = { Text("Today") }
                )
                NavigationBarItem(
                    selected = selectedTab == AppTab.ACTIVITY,
                    onClick = { selectedTab = AppTab.ACTIVITY },
                    icon = { Icon(Icons.AutoMirrored.Rounded.DirectionsWalk, contentDescription = "Activity") },
                    label = { Text("Activity") }
                )
                NavigationBarItem(
                    selected = selectedTab == AppTab.NUTRITION,
                    onClick = { selectedTab = AppTab.NUTRITION },
                    icon = { Icon(Icons.Rounded.Restaurant, contentDescription = "Nutrition") },
                    label = { Text("Nutrition") }
                )
                NavigationBarItem(
                    selected = selectedTab == AppTab.WORKOUT,
                    onClick = { selectedTab = AppTab.WORKOUT },
                    icon = { Icon(Icons.Rounded.FitnessCenter, contentDescription = stringResource(R.string.nav_workout)) },
                    label = { Text(stringResource(R.string.nav_workout)) }
                )
                NavigationBarItem(
                    selected = selectedTab == AppTab.TIMELINE,
                    onClick = { selectedTab = AppTab.TIMELINE },
                    icon = { Icon(Icons.AutoMirrored.Rounded.ShowChart, contentDescription = "Timeline") },
                    label = { Text("Timeline") }
                )
                NavigationBarItem(
                    selected = selectedTab == AppTab.EXPORT,
                    onClick = { selectedTab = AppTab.EXPORT },
                    icon = { Icon(Icons.Rounded.IosShare, contentDescription = "Export") },
                    label = { Text("Export") }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
                .background(MaterialTheme.colorScheme.background)
        ) {
            when (selectedTab) {
                AppTab.TODAY -> {
                    TodayScreen(
                        onOpenSettings = { showSettings = true },
                        onOpenPhotoGallery = { id, photos, idx ->
                            activeGallery = GalleryState(id, photos, idx)
                        },
                        onOpenActivityDetail = { selectedTab = AppTab.ACTIVITY },
                        onOpenNutrition = { selectedTab = AppTab.NUTRITION },
                        onOpenInBody = { event, tests -> activeInBody = InBodyState(event, tests) }
                    )
                }
                AppTab.ACTIVITY -> {
                    ActivityScreen()
                }
                AppTab.NUTRITION -> {
                    NutritionScreen(
                        onOpenNutrientsSheet = { activeNutrientsList = it },
                        onOpenGoalsEditor = { showGoalsEditor = true },
                        onOpenAddProduct = { meal, d -> activeAddProduct = AddProductState(meal, d) },
                        onOpenEntryEditor = { activeEntryEditor = it },
                        onOpenFoodCapture = { date ->
                            activeFoodCapture = ActiveFoodCapture(initialDate = date, finishAfterSubmit = false)
                        },
                        lastQueuedBatch = lastQueuedBatch,
                        onClearLastQueuedBatch = { lastQueuedBatch = null }
                    )
                }
                AppTab.WORKOUT -> {
                    WorkoutScreen()
                }
                AppTab.TIMELINE -> {
                    TimelineScreen(
                        onOpenPhotoGallery = { id, photos, idx ->
                            activeGallery = GalleryState(id, photos, idx)
                        },
                        onOpenMeasurementEditor = { showMeasurementEditor = true },
                        onOpenInBody = { event, tests -> activeInBody = InBodyState(event, tests) }
                    )
                }
                AppTab.EXPORT -> {
                    ExportScreen()
                }
            }

            // Sheets Overlays
            if (showSettings) {
                SettingsSheet(
                    onDismiss = { showSettings = false },
                    onSignedOut = {
                        showSettings = false
                        onSignOut()
                    }
                )
            }

            activeGallery?.let { gallery ->
                PhotoGallerySheet(
                    eventId = gallery.eventId,
                    photos = gallery.photos,
                    initialIndex = gallery.initialIndex,
                    canPinCover = selectedTab == AppTab.TODAY,
                    onDismiss = { activeGallery = null }
                )
            }

            activeInBody?.let { state ->
                InBodyDetailSheet(
                    event = state.event,
                    tests = state.tests,
                    onDismiss = { activeInBody = null }
                )
            }

            if (showMeasurementEditor) {
                MeasurementEditorSheet(
                    onDismiss = { showMeasurementEditor = false },
                    onSaved = { showMeasurementEditor = false }
                )
            }

            if (activeAddProduct != null && !showBarcodeScanner && activeBatchQuantityEditor == null) {
                val addState = activeAddProduct!!
                ProductSearchSheet(
                    mealType = addState.mealType,
                    onDismiss = { activeAddProduct = null },
                    onSelectProduct = { prod ->
                        activeQuantityEditor = prod to addState
                    },
                    onSelectMultiple = { products ->
                        activeBatchQuantityEditor = products to addState
                    },
                    onOpenBarcodeScanner = { showBarcodeScanner = true }
                )
            }

            activeQuantityEditor?.let { (product, addState) ->
                QuantityEditorSheet(
                    product = product,
                    mealType = addState.mealType,
                    date = addState.date,
                    onDismiss = { activeQuantityEditor = null },
                    onSaved = {
                        activeQuantityEditor = null
                        activeAddProduct = null
                    },
                    onOpenNutrients = { activeNutrientsList = it }
                )
            }

            activeBatchQuantityEditor?.let { (products, addState) ->
                BatchQuantityEditorSheet(
                    products = products,
                    mealType = addState.mealType,
                    date = addState.date,
                    onDismiss = { activeBatchQuantityEditor = null },
                    onSaved = {
                        activeBatchQuantityEditor = null
                        activeAddProduct = null
                    }
                )
            }

            if (showBarcodeScanner) {
                BarcodeScannerSheet(
                    onDismiss = { showBarcodeScanner = false },
                    onBarcodeScanned = { barcode ->
                        showBarcodeScanner = false
                        val addState = activeAddProduct
                        if (addState != null) {
                            barcodeLookupScope.launch {
                                nutritionRepo.findProductByBarcode(barcode)
                                    .onSuccess { product ->
                                        if (product != null) {
                                            activeQuantityEditor = product to addState
                                            activeAddProduct = null
                                        } else {
                                            barcodeNotFound = true
                                        }
                                    }
                                    .onFailure { barcodeNotFound = true }
                            }
                        }
                    }
                )
            }

            if (barcodeNotFound) {
                AlertDialog(
                    onDismissRequest = { barcodeNotFound = false },
                    confirmButton = {
                        TextButton(onClick = { barcodeNotFound = false }) { Text("OK") }
                    },
                    title = { Text("Product not found") },
                    text = { Text("No product with this barcode is in your database yet.") }
                )
            }

            activeEntryEditor?.let { entry ->
                FoodEntryEditorSheet(
                    entry = entry,
                    onDismiss = { activeEntryEditor = null },
                    onUpdated = { activeEntryEditor = null },
                    onDeleted = { activeEntryEditor = null },
                    onOpenNutrients = { activeNutrientsList = it }
                )
            }

            if (showGoalsEditor) {
                NutritionGoalsSheet(
                    onDismiss = { showGoalsEditor = false },
                    onSaved = { showGoalsEditor = false }
                )
            }

            activeNutrientsList?.let { nutrients ->
                NutrientDetailsSheet(
                    nutrients = nutrients,
                    onDismiss = { activeNutrientsList = null }
                )
            }

            // Floating Hermes Orb above the bottom NavigationBar
            if (activeFoodCapture == null && !hermesOpen) {
                HermesOrbButton(
                    unreadCount = hermesViewModel.unreadCount + hermesViewModel.clarificationBatches.size,
                    onPositioned = { origin -> hermesOrigin = origin },
                    onClick = { hermesOpen = true },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 18.dp, bottom = 18.dp)
                )
            }
        }
    }

    // Full-screen Hermes AI Chat sits ABOVE the Scaffold bottom bar with circular reveal
    HermesChatScreen(
        open = hermesOpen,
        revealOrigin = hermesOrigin,
        viewModel = hermesViewModel,
        screenContext = hermesContext,
        onOpenNutritionDate = {
            selectedTab = AppTab.NUTRITION
        },
        onClose = { hermesOpen = false }
    )

    // Full-screen Food Capture overlay sits ABOVE the Scaffold bottom bar
    activeFoodCapture?.let { captureState ->
        val resources = androidx.compose.ui.platform.LocalResources.current
        FoodCaptureScreen(
            initialDate = captureState.initialDate,
            initialMeal = defaultMealForNow(),
            initialSharedUris = captureState.sharedUris,
            onClose = {
                activeFoodCapture = null
                if (captureState.finishAfterSubmit) onFinishActivity()
            },
            onSubmitted = { batch ->
                activeFoodCapture = null
                if (captureState.finishAfterSubmit) {
                    val mealLabel = resources.getString(captureMealLabelRes(batch.parsedMealType))
                    Toast.makeText(
                        context,
                        resources.getString(R.string.food_capture_queued_toast, batch.photos.size, mealLabel),
                        Toast.LENGTH_LONG
                    ).show()
                    onFinishActivity()
                } else {
                    lastQueuedBatch = batch
                    selectedTab = AppTab.NUTRITION
                }
            }
        )
    }
}
