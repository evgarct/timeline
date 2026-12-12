package com.evgarct.form.ui.nutrition

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Adjust
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BakeryDining
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.OilBarrel
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.evgarct.form.FormApp
import com.evgarct.form.R
import com.evgarct.form.core.preferences.StoredNutritionGoals
import com.evgarct.form.core.theme.GreenAccent
import com.evgarct.form.core.theme.OrangeAccent
import com.evgarct.form.core.theme.RedAccent
import com.evgarct.form.core.theme.TextMuted
import com.evgarct.form.core.theme.TextPrimary
import com.evgarct.form.core.theme.TextSecondary
import com.evgarct.form.data.models.FoodEntry
import com.evgarct.form.data.models.FoodQuantity
import com.evgarct.form.data.models.GoalStatus
import com.evgarct.form.data.models.LocalPendingPhotoBatch
import com.evgarct.form.data.models.MealPhotoBatch
import com.evgarct.form.data.models.MealType
import com.evgarct.form.data.models.NutrientValue
import com.evgarct.form.data.models.NutritionSummary
import com.evgarct.form.data.models.icon
import com.evgarct.form.ui.nutrition.capture.LocalUploadingBatchCard
import com.evgarct.form.ui.nutrition.capture.MealPhotoViewerSheet
import com.evgarct.form.ui.nutrition.capture.RemoteMealPhotoBatchCard
import com.evgarct.form.ui.nutrition.capture.captureMealLabelRes
import com.evgarct.form.ui.nutrition.capture.formatMealDateIso
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Composable
fun MacroColumnsHeader(color: Color = TextMuted) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = stringResource(R.string.nutrition_protein_short).uppercase(),
            fontSize = 11.sp,
            color = color,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.End
        )
        Text(
            text = stringResource(R.string.nutrition_fat_short).uppercase(),
            fontSize = 11.sp,
            color = color,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.End
        )
        Text(
            text = stringResource(R.string.nutrition_carbohydrates_short).uppercase(),
            fontSize = 11.sp,
            color = color,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.End
        )
        Text(
            text = stringResource(R.string.summary_calories_unit).uppercase(),
            fontSize = 11.sp,
            color = color,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.End
        )
    }
}

@Composable
fun MacroColumns(
    summary: NutritionSummary,
    fontSize: TextUnit = 14.sp,
    fontWeight: FontWeight = FontWeight.Normal,
    secondaryColor: Color = TextSecondary,
    primaryColor: Color = TextPrimary
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = String.format(Locale.US, "%.0f", summary.protein),
            fontSize = fontSize,
            fontWeight = fontWeight,
            fontFamily = FontFamily.Monospace,
            color = secondaryColor,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.End
        )
        Text(
            text = String.format(Locale.US, "%.0f", summary.fat),
            fontSize = fontSize,
            fontWeight = fontWeight,
            fontFamily = FontFamily.Monospace,
            color = secondaryColor,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.End
        )
        Text(
            text = String.format(Locale.US, "%.0f", summary.carbohydrates),
            fontSize = fontSize,
            fontWeight = fontWeight,
            fontFamily = FontFamily.Monospace,
            color = secondaryColor,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.End
        )
        Text(
            text = String.format(Locale.US, "%.0f", summary.calories),
            fontSize = fontSize,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            color = primaryColor,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.End
        )
    }
}

private fun goalStatusColor(status: GoalStatus, neutralColor: Color): Color = when (status) {
    is GoalStatus.OnTarget -> GreenAccent
    is GoalStatus.Under -> neutralColor
    is GoalStatus.Over -> OrangeAccent
}

/** One compact icon+number(+percent) column, replacing the old letter-header + numbers + chip rows. */
@Composable
private fun DayTotalStat(
    icon: ImageVector,
    value: Double,
    goal: Double?,
    onContainer: Color,
    modifier: Modifier,
    emphasized: Boolean = false
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = onContainer.copy(alpha = 0.7f),
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = String.format(Locale.US, "%.0f", value),
            fontSize = 22.sp,
            fontWeight = if (emphasized) FontWeight.Bold else FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            color = onContainer
        )
        if (goal != null && goal > 0) {
            val percent = (value * 100 / goal).toInt()
            val color = goalStatusColor(GoalStatus.compute(value, goal), onContainer.copy(alpha = 0.6f))
            Text(
                text = "$percent%",
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = color
            )
        }
    }
}

@Composable
private fun DayTotalCard(
    daySummary: NutritionSummary,
    goals: StoredNutritionGoals,
    pendingBatchCount: Int = 0
) {
    val colorScheme = MaterialTheme.colorScheme
    val onContainer = colorScheme.onPrimaryContainer
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(colorScheme.primaryContainer)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            DayTotalStat(Icons.Default.FitnessCenter, daySummary.protein, goals.protein, onContainer, Modifier.weight(1f))
            DayTotalStat(Icons.Default.OilBarrel, daySummary.fat, goals.fat, onContainer, Modifier.weight(1f))
            DayTotalStat(Icons.Default.BakeryDining, daySummary.carbohydrates, goals.carbohydrates, onContainer, Modifier.weight(1f))
            DayTotalStat(Icons.Default.LocalFireDepartment, daySummary.calories, goals.calories, onContainer, Modifier.weight(1f), emphasized = true)
        }
        if (pendingBatchCount > 0) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.8.dp)
                    .background(onContainer.copy(alpha = 0.22f))
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = onContainer.copy(alpha = 0.85f),
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = stringResource(R.string.food_capture_provisional_total, pendingBatchCount),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = onContainer.copy(alpha = 0.85f)
                )
            }
        }
    }
}

private fun mealLabelRes(meal: MealType): Int = when (meal) {
    MealType.BREAKFAST -> R.string.nutrition_meal_breakfast
    MealType.LUNCH -> R.string.nutrition_meal_lunch
    MealType.DINNER -> R.string.nutrition_meal_dinner
    MealType.SNACK -> R.string.nutrition_meal_snack
}

@Composable
private fun HairlineDivider(color: Color, alpha: Float = 0.6f) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(0.8.dp)
            .background(color.copy(alpha = alpha))
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun FoodEntryRow(
    entry: FoodEntry,
    cardColor: Color,
    onOpen: () -> Unit,
    onRepeat: () -> Unit,
    onDelete: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }
    val itemSummary = remember(entry) { NutritionSummary.fromNutrients(entry.productSnapshot.nutrients) }
    val quantityText = remember(entry) {
        when (val q = entry.quantity) {
            is FoodQuantity.Grams -> "${q.amount.toInt()} g"
            is FoodQuantity.Milliliters -> "${q.amount.toInt()} ml"
            is FoodQuantity.Pieces -> "${q.amount.toInt()} ${q.size}"
            is FoodQuantity.Serving -> "${q.amount.toInt()} serv"
            is FoodQuantity.AsConsumed -> ""
        }
    }

    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value -> value != SwipeToDismissBoxValue.StartToEnd }
    )
    var dismissed by remember { mutableStateOf(false) }

    // Mutating the list backing this row synchronously inside confirmValueChange froze the
    // gesture (the row got torn out of composition mid-drag-settle). Defer the actual delete
    // to a LaunchedEffect that runs after the swipe state has settled, per the documented
    // SwipeToDismissBox pattern.
    LaunchedEffect(dismissState.currentValue) {
        if (dismissState.currentValue == SwipeToDismissBoxValue.EndToStart) {
            dismissed = true
        }
    }

    // Let the row finish sliding off horizontally before collapsing its height, instead of
    // both happening at once (which reads as a jarring pop). The delay matches the
    // shrinkVertically animation below so the surrounding meal card's height only starts
    // animating once the row itself is gone.
    LaunchedEffect(dismissed) {
        if (dismissed) {
            delay(220)
            onDelete()
        }
    }

    AnimatedVisibility(
        visible = !dismissed,
        exit = shrinkVertically(animationSpec = tween(220), shrinkTowards = Alignment.Top) + fadeOut(tween(150))
    ) {
        SwipeToDismissBox(
            state = dismissState,
            enableDismissFromStartToEnd = false,
            backgroundContent = {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(16.dp))
                        .background(RedAccent.copy(alpha = 0.85f))
                        .padding(horizontal = 18.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Icon(imageVector = Icons.Default.Delete, contentDescription = null, tint = TextPrimary)
                }
            }
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(cardColor)
                    .combinedClickable(onClick = onOpen, onLongClick = { showMenu = true })
                    .padding(vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = entry.productSnapshot.name,
                        fontSize = 16.sp,
                        color = TextPrimary,
                        modifier = Modifier.weight(1f),
                        maxLines = 1
                    )
                    if (quantityText.isNotEmpty()) {
                        Text(
                            text = quantityText,
                            fontSize = 13.sp,
                            color = TextSecondary,
                            modifier = Modifier.padding(horizontal = 6.dp)
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }

                if (itemSummary.calories > 0) {
                    MacroColumns(summary = itemSummary, fontSize = 12.sp, fontWeight = FontWeight.Normal)
                }
            }

            DropdownMenu(
                expanded = showMenu,
                onDismissRequest = { showMenu = false },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
            ) {
                DropdownMenuItem(
                    colors = com.evgarct.form.core.theme.formMenuItemColors(),
                    text = { Text(stringResource(R.string.nutrition_edit)) },
                    leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                    onClick = { showMenu = false; onOpen() }
                )
                DropdownMenuItem(
                    colors = com.evgarct.form.core.theme.formMenuItemColors(),
                    text = { Text(stringResource(R.string.nutrition_repeat)) },
                    leadingIcon = { Icon(Icons.Default.Repeat, contentDescription = null) },
                    onClick = { showMenu = false; onRepeat() }
                )
                DropdownMenuItem(
                    colors = com.evgarct.form.core.theme.formMenuItemColors(),
                    text = { Text(stringResource(R.string.nutrition_delete)) },
                    leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                    onClick = { showMenu = false; onDelete() }
                )
            }
        }
        }
    }
}

@Composable
private fun MealSectionHeader(
    meal: MealType,
    photoCount: Int,
    isRepeating: Boolean,
    onToggleExpand: () -> Unit,
    onOpenPhotos: () -> Unit,
    onAdd: () -> Unit,
    onRepeatFromYesterday: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggleExpand
            ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = meal.icon,
                    contentDescription = null,
                    tint = colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = stringResource(mealLabelRes(meal)),
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
            if (photoCount > 0) {
                Surface(
                    onClick = onOpenPhotos,
                    shape = CircleShape,
                    color = colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = stringResource(R.string.food_capture_meal_photos_badge, photoCount),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextSecondary,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(colorScheme.surfaceContainerHigh)
                    .clickable(enabled = !isRepeating, onClick = onRepeatFromYesterday),
                contentAlignment = Alignment.Center
            ) {
                if (isRepeating) {
                    CircularProgressIndicator(
                        color = TextSecondary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(14.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Repeat,
                        contentDescription = stringResource(R.string.nutrition_repeat),
                        tint = TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(colorScheme.tertiaryContainer)
                    .clickable(onClick = onAdd),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = stringResource(R.string.nutrition_add),
                    tint = colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NutritionScreen(
    onOpenNutrientsSheet: (List<NutrientValue>) -> Unit,
    onOpenGoalsEditor: () -> Unit,
    onOpenAddProduct: (MealType, Date) -> Unit,
    onOpenEntryEditor: (FoodEntry) -> Unit,
    onOpenFoodCapture: (Date) -> Unit = {},
    lastQueuedBatch: LocalPendingPhotoBatch? = null,
    onClearLastQueuedBatch: () -> Unit = {}
) {
    val context = LocalContext.current
    val prefs = FormApp.instance.appPreferences
    val viewModel: NutritionViewModel = viewModel()
    val timezone = remember { TimeZone.getDefault() }
    val colorScheme = MaterialTheme.colorScheme
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedDate by remember { mutableStateOf(Date()) }
    var activePhotoViewerMeal by remember { mutableStateOf<MealType?>(null) }
    val cacheMap by viewModel.cacheState.collectAsState()
    val localPendingAll by viewModel.localPendingPhotoBatches.collectAsState()
    val dayState = remember(cacheMap, selectedDate) { viewModel.dayState(selectedDate, timezone) }
    val entries = dayState.entries
    val selectedDateIso = remember(selectedDate, timezone) { formatMealDateIso(selectedDate, timezone) }
    val localPendingForDay = remember(localPendingAll, selectedDateIso) {
        localPendingAll.filter { it.mealDate == selectedDateIso }
    }
    val remoteBatchesForDay = viewModel.remotePhotoBatchesByDate[selectedDateIso].orEmpty()
    val pendingBatchCount = remember(localPendingForDay, remoteBatchesForDay) {
        localPendingForDay.size + remoteBatchesForDay.count { it.isPending }
    }
    val hasProcessingBatches = remember(localPendingForDay, remoteBatchesForDay) {
        localPendingForDay.any { it.errorMessage == null } || remoteBatchesForDay.any { it.isProcessing }
    }

    LaunchedEffect(selectedDate) {
        viewModel.refresh(selectedDate, timezone)
        viewModel.refreshPhotoBatches(selectedDate, timezone)
    }

    LaunchedEffect(selectedDateIso, hasProcessingBatches) {
        if (!hasProcessingBatches) return@LaunchedEffect
        while (true) {
            delay(6_000)
            viewModel.pollPendingPhotoBatches(selectedDate, timezone)
        }
    }

    val queueResources = androidx.compose.ui.platform.LocalResources.current
    LaunchedEffect(lastQueuedBatch?.localId) {
        val batch = lastQueuedBatch ?: return@LaunchedEffect
        val mealLabel = queueResources.getString(captureMealLabelRes(batch.parsedMealType))
        val msg = queueResources.getString(R.string.food_capture_queued_snackbar, batch.photos.size, mealLabel)
        val undoLabel = queueResources.getString(R.string.food_capture_undo)
        val result = snackbarHostState.showSnackbar(
            message = msg,
            actionLabel = undoLabel,
            duration = SnackbarDuration.Long
        )
        if (result == SnackbarResult.ActionPerformed) {
            viewModel.cancelQueuedBatch(batch, selectedDate, timezone)
        }
        onClearLastQueuedBatch()
    }

    val daySummary = remember(entries) { NutritionSummary.fromEntries(entries) }
    val goals = prefs.nutritionGoals

    fun moveDay(offset: Int) {
        val cal = Calendar.getInstance().apply {
            time = selectedDate
            add(Calendar.DAY_OF_YEAR, offset)
        }
        selectedDate = cal.time
    }

    fun isToday(d: Date): Boolean {
        val cal1 = Calendar.getInstance().apply { time = d }
        val cal2 = Calendar.getInstance()
        return cal1.get(Calendar.YEAR) == cal2.get(Calendar.YEAR) &&
            cal1.get(Calendar.DAY_OF_YEAR) == cal2.get(Calendar.DAY_OF_YEAR)
    }

    val dateLabel = remember(selectedDate) {
        if (isToday(selectedDate)) {
            "Today"
        } else {
            SimpleDateFormat("d MMM", Locale.getDefault()).format(selectedDate)
        }
    }

    fun triggerDelete(entry: FoodEntry) {
        viewModel.deleteEntryOptimistic(entry, selectedDate, timezone)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colorScheme.surface)
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0)
        ) { padding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .statusBarsPadding(),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 110.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                item(key = "header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colorScheme.surfaceContainerHigh)
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .clickable { moveDay(-1) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = stringResource(R.string.nutrition_previousday),
                                        tint = TextPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }

                                Text(
                                    text = dateLabel,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TextPrimary,
                                    modifier = Modifier.padding(horizontal = 12.dp)
                                )

                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .clickable { moveDay(1) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                        contentDescription = stringResource(R.string.nutrition_nextday),
                                        tint = TextPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(colorScheme.primaryContainer)
                                    .clickable { onOpenFoodCapture(selectedDate) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AddAPhoto,
                                    contentDescription = stringResource(R.string.food_capture_shortcut_short),
                                    tint = colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(colorScheme.secondaryContainer)
                                    .clickable { onOpenGoalsEditor() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Adjust,
                                    contentDescription = stringResource(R.string.nutrition_goals_edit),
                                    tint = colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                item(key = "day-total") {
                    DayTotalCard(
                        daySummary = daySummary,
                        goals = goals,
                        pendingBatchCount = pendingBatchCount
                    )
                }

                MealType.values().forEach { meal ->
                    item(key = meal.name) {
                        val mealEntries = entries.filter { it.mealType == meal }
                        val mealLocalBatches = localPendingForDay.filter { it.parsedMealType == meal }
                        val mealRemoteBatches = remoteBatchesForDay.filter { it.parsedMealType == meal }
                        val activeRemoteBatches = mealRemoteBatches.filter { it.status != "done" }
                        val totalMealPhotos = mealRemoteBatches.sumOf { it.photos.size }
                        val mealSummary = remember(mealEntries) { NutritionSummary.fromEntries(mealEntries) }
                        val expanded = meal.name !in viewModel.collapsedMeals

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(24.dp))
                                .background(colorScheme.surfaceContainer)
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            MealSectionHeader(
                                meal = meal,
                                photoCount = totalMealPhotos,
                                isRepeating = meal.name in viewModel.repeatingMeals,
                                onToggleExpand = { viewModel.toggleMealCollapsed(meal) },
                                onOpenPhotos = { activePhotoViewerMeal = meal },
                                onAdd = { onOpenAddProduct(meal, selectedDate) },
                                onRepeatFromYesterday = { viewModel.repeatMealFromYesterday(meal, selectedDate) }
                            )

                            AnimatedVisibility(visible = expanded) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    mealLocalBatches.forEach { localBatch ->
                                        LocalUploadingBatchCard(
                                            batch = localBatch,
                                            onRetry = { viewModel.retryLocalUpload(context) },
                                            onDelete = { viewModel.cancelQueuedBatch(localBatch, selectedDate, timezone) }
                                        )
                                    }
                                    activeRemoteBatches.forEach { remoteBatch ->
                                        RemoteMealPhotoBatchCard(
                                            batch = remoteBatch,
                                            onOpenPhotos = { activePhotoViewerMeal = meal },
                                            onAnswerClarification = { answer ->
                                                viewModel.answerPhotoClarification(remoteBatch.id, answer, selectedDate, timezone)
                                            },
                                            onRetry = {
                                                viewModel.retryRemotePhotoBatch(remoteBatch.id, selectedDate, timezone)
                                            },
                                            onDelete = {
                                                viewModel.deleteRemotePhotoBatch(remoteBatch.id, selectedDate, timezone)
                                            }
                                        )
                                    }
                                    if (mealEntries.isNotEmpty()) {
                                        MacroColumns(summary = mealSummary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                        HairlineDivider(color = colorScheme.outlineVariant)
                                    }
                                    if (mealEntries.isEmpty() && mealLocalBatches.isEmpty() && activeRemoteBatches.isEmpty()) {
                                        Text(
                                            text = stringResource(R.string.nutrition_meal_empty),
                                            fontSize = 14.sp,
                                            color = TextMuted,
                                            modifier = Modifier.padding(vertical = 6.dp)
                                        )
                                    } else if (mealEntries.isNotEmpty()) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(16.dp))
                                        ) {
                                            mealEntries.forEachIndexed { index, entry ->
                                                key(entry.id) {
                                                    FoodEntryRow(
                                                        entry = entry,
                                                        cardColor = colorScheme.surfaceContainer,
                                                        onOpen = { onOpenEntryEditor(entry) },
                                                        onRepeat = { viewModel.repeatEntry(entry) },
                                                        onDelete = { triggerDelete(entry) }
                                                    )
                                                    if (index != mealEntries.lastIndex) {
                                                        HairlineDivider(color = colorScheme.outlineVariant, alpha = 0.4f)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "all-nutrients") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(colorScheme.surfaceContainer)
                            .clickable { onOpenNutrientsSheet(entries.flatMap { it.productSnapshot.nutrients }) }
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.nutrition_allnutrients),
                            fontSize = 16.sp,
                            color = TextSecondary
                        )
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        activePhotoViewerMeal?.let { meal ->
            val mealBatches = remoteBatchesForDay.filter { it.parsedMealType == meal && it.photos.isNotEmpty() }
            if (mealBatches.isNotEmpty()) {
                MealPhotoViewerSheet(
                    mealType = meal,
                    batches = mealBatches,
                    onToggleIncludeInPdf = { batchId, photoId, include ->
                        viewModel.togglePhotoIncludeInPdf(batchId, photoId, include, selectedDate, timezone)
                    },
                    onDismiss = { activePhotoViewerMeal = null }
                )
            } else {
                activePhotoViewerMeal = null
            }
        }
    }
}
