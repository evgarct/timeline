package com.evgarct.form.chiron

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.evgarct.form.R
import com.evgarct.form.data.models.*
import com.evgarct.form.ui.nutrition.capture.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

internal fun chooseDay(h: Hub, activity: android.content.Context) {
    val day = h.date
    android.app
        .DatePickerDialog(
            activity,
            { _, y, m, d -> h.date = LocalDate.of(y, m + 1, d) },
            day.year,
            day.monthValue - 1,
            day.dayOfMonth,
        )
        .apply {
            datePicker.maxDate = System.currentTimeMillis()
        }
        .show()
}

@Composable
internal fun Diary(h: Hub, queue: List<LocalPendingPhotoBatch>, account: String) {
    val context = LocalContext.current
    val max = 36500
    fun page(day: LocalDate) =
        (max + day.toEpochDay() - h.today.toEpochDay()).toInt().coerceIn(0, max)
    val pager = rememberPagerState(page(h.date)) { max + 1 }
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(h.date, h.today) {
        if (pager.currentPage != page(h.date)) pager.scrollToPage(page(h.date))
    }
    LaunchedEffect(pager, h.today) {
        snapshotFlow { pager.settledPage }
            .collect { p ->
                if (!pager.isScrollInProgress && p != page(h.date)) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    h.date = h.today.minusDays((max - p).toLong())
                }
            }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 22.dp)) {
        Row(
            Modifier.fillMaxWidth().height(58.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                Modifier.size(40.dp).background(strong, Squircle).tap(str(R.string.ch_targets)) {
                    h.goalsOpen = true
                },
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ch_target), null, Modifier.size(18.dp))
            }
            Row(
                Modifier.widthIn(max = 206.dp)
                    .height(40.dp)
                    .background(glass, RoundedCornerShape(15.dp))
                    .border(1.dp, edge, RoundedCornerShape(15.dp)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton({ h.date = h.date.minusDays(1) }, Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.ChevronLeft, str(R.string.ch_back), Modifier.size(18.dp))
                }
                AnimatedContent(
                    h.date,
                    Modifier.weight(1f).tap(str(R.string.ch_date)) { chooseDay(h, context) },
                    transitionSpec = {
                        val dir = if (targetState > initialState) 1 else -1
                        (slideInHorizontally(tween(220)) { dir * it / 2 } +
                            fadeIn(tween(170))) togetherWith
                            (slideOutHorizontally(tween(220)) { -dir * it / 2 } +
                                fadeOut(tween(120)))
                    },
                    label = "date",
                ) { date ->
                    val label =
                        when (date) {
                            h.today -> str(R.string.nutrition_today)
                            h.today.minusDays(1) -> str(R.string.ch_ago)
                            else -> date.format(DateTimeFormatter.ofPattern("EEE"))
                        }
                    Text(
                        label + ", " + date.format(DateTimeFormatter.ofPattern("d MMM")),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                    )
                }
                IconButton(
                    { h.date = h.date.plusDays(1) },
                    Modifier.size(36.dp),
                    enabled = h.date < h.today,
                ) {
                    Icon(Icons.Rounded.ChevronRight, str(R.string.ch_next), Modifier.size(18.dp))
                }
            }
            ProfileButton(h, account)
        }
        SyncPill(h)
        HorizontalPager(
            pager,
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxSize(),
            pageSpacing = 22.dp,
        ) { p ->
            val date = h.today.minusDays((max - p).toLong())
            LaunchedEffect(date) { if (date != h.date) h.food.refresh(date.at()) }
            val cache by h.food.cacheState.collectAsStateWithLifecycle()
            val entries = remember(cache, date, h.outbox) { h.dayEntries(date) }
            val batches = h.food.remotePhotoBatchesByDate[date.toString()].orEmpty()
            val meals =
                remember(entries, batches, queue) {
                    meals(entries, batches, queue.filter { it.mealDate == date.toString() })
                }
            val totals = NutritionReportSummary.fromEntries(entries).values()
            val state = rememberLazyListState()
            LaunchedEffect(h.selected, pager.settledPage) {
                if (date == h.date) h.selected?.let { state.animateScrollToItem(it.ordinal + 1) }
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                state,
                contentPadding = PaddingValues(top = 10.dp, bottom = 110.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item("summary") {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            NumberText(num(totals[0]), 38)
                            Caption("/ " + num(h.targets[0]) + " " + str(R.string.ch_kcal))
                        }
                        listOf(1, 2, 3, 0).forEach { i ->
                            Column(
                                Modifier.width(if (i == 0) 49.dp else 38.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                MetricIcon(i)
                                NumberText(
                                    if (i == 0) "${(totals[0]*100/h.targets[0]).roundToInt()}%"
                                    else num(totals[i]),
                                    17,
                                )
                                Caption(
                                    if (i == 0) str(R.string.ch_goal) else "/" + h.targets[i],
                                    size = 9,
                                )
                            }
                        }
                    }
                }
                items(meals, key = { it.slot.name }) { meal ->
                    val slot = meal.slot
                    var expanded by
                        rememberSaveable(date) {
                            mutableStateOf(
                                meal.entries.isNotEmpty() ||
                                    meal.processing ||
                                    slot == Slot.now(h.minute)
                            )
                        }
                    LaunchedEffect(h.selected, meal.processing) {
                        if (h.selected == slot && h.date == date) {
                            expanded = true
                            h.selected = null
                        }
                        if (meal.processing) expanded = true
                    }
                    val totalsMeal = NutritionReportSummary.fromEntries(meal.entries).values()
                    Column(
                        Modifier.animateItem()
                            .fillMaxWidth()
                            .background(glass, RoundedCornerShape(15.dp))
                            .animateContentSize(spring(.8f, 400f))
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 32.dp).tap {
                                expanded = !expanded
                            },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    str(slot.label),
                                    fontFamily = serif,
                                    fontStyle = FontStyle.Italic,
                                    fontSize = 20.sp,
                                    maxLines = 1,
                                )
                                if (slot.meal != MealType.SNACK)
                                    Caption(
                                        clock(slot.start).removeSuffix(":00").trimStart('0') +
                                            "–" +
                                            clock(slot.end).removeSuffix(":00"),
                                        Modifier.padding(start = 5.dp),
                                        9,
                                    )
                            }
                            if (meal.entries.isNotEmpty()) Columns(totalsMeal, true)
                            else if (!expanded) Icon(Icons.Rounded.ExpandMore, null)
                        }
                        if (expanded) {
                            if (meal.empty)
                                Text(
                                    str(R.string.nutrition_meal_empty),
                                    fontFamily = serif,
                                    fontStyle = FontStyle.Italic,
                                    color = muted,
                                )
                            meal.entries.forEachIndexed { i, e ->
                                key(e.id) { Entry(h, e, date, i) }
                            }
                            meal.pending.forEach { batch ->
                                LocalUploadingBatchCard(
                                    batch,
                                    { h.food.retryLocalUpload(h.app) },
                                    { h.food.cancelQueuedBatch(batch, date.at()) },
                                )
                            }
                            val ready =
                                meal.batches.filter { it.status == "done" }.flatMap { it.photos }
                            if (ready.isNotEmpty())
                                Row(
                                    Modifier.horizontalScroll(rememberScrollState())
                                        .padding(vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    ready.forEach { photo ->
                                        Photo(
                                            photo.thumbnailUrl,
                                            Modifier.size(46.dp).tap(str(R.string.ch_pics)) {
                                                h.viewer = slot
                                            },
                                        )
                                    }
                                }
                            meal.batches
                                .filter { it.isPending || it.status == "failed" }
                                .forEach { batch ->
                                    RemoteMealPhotoBatchCard(
                                        batch,
                                        { h.viewer = slot },
                                        {
                                            h.food.answerPhotoClarification(batch.id, it, date.at())
                                        },
                                        { h.food.retryRemotePhotoBatch(batch.id, date.at()) },
                                        { h.food.deleteRemotePhotoBatch(batch.id, date.at()) },
                                    )
                                }
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                str(R.string.ch_add),
                                Modifier.tap { h.add = slot }.padding(vertical = 6.dp),
                                fontWeight = FontWeight.Bold,
                                color = muted,
                                fontSize = 13.sp,
                            )
                            Text(
                                str(R.string.ch_again),
                                Modifier.tap { h.repeat(slot) },
                                fontWeight = FontWeight.Bold,
                                color = muted,
                                fontSize = 13.sp,
                            )
                            Spacer(Modifier.weight(1f))
                            Icon(
                                painterResource(R.drawable.ch_camera),
                                str(R.string.ch_camera),
                                Modifier.tap { h.camera(slot) }.padding(5.dp).size(18.dp),
                                tint = muted,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun Columns(totals: List<Double>, header: Boolean = false) {
    listOf(1, 2, 3, 0).forEach { i ->
        Text(
            num(totals[i]),
            Modifier.width(if (i == 0) 49.dp else 38.dp),
            textAlign = TextAlign.End,
            fontFamily = mono,
            fontWeight = if (header || i == 0) FontWeight.Bold else FontWeight.Normal,
            fontSize = 12.sp,
            color = if (header || i == 0) ink else muted,
        )
    }
}

@Composable
private fun Entry(h: Hub, e: FoodEntry, date: LocalDate, index: Int) {
    val pending = h.outbox.any { it.id == e.id }
    val deleting = h.deleting.contains(e.id)
    AnimatedVisibility(!deleting, exit = shrinkVertically() + fadeOut(tween(150))) {
        val state = rememberSwipeToDismissBoxState()
        SwipeToDismissBox(
            state,
            backgroundContent = {
                Box(
                    Modifier.fillMaxSize()
                        .drawWithContent {
                            val x = (size.width + state.requireOffset()).coerceIn(0f, size.width)
                            clipRect(left = x) { this@drawWithContent.drawContent() }
                        }
                        .background(trace, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Icon(
                        Icons.Rounded.Delete,
                        str(R.string.nutrition_delete),
                        Modifier.padding(12.dp),
                        base,
                    )
                }
            },
            enableDismissFromStartToEnd = false,
            enableDismissFromEndToStart = !pending,
            onDismiss = { h.remove(e, date) },
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .enter(index.coerceAtMost(10) * 30, 250)
                    .tap(enabled = !pending) { h.edit = e }
                    .padding(vertical = 5.dp)
            ) {
                Text(
                    (if (pending) "• " else "") + e.productSnapshot.name,
                    Modifier.fillMaxWidth(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val q = e.quantity
                    val unit =
                        when (q) {
                            is FoodQuantity.Grams -> str(R.string.ch_g)
                            is FoodQuantity.Milliliters -> str(R.string.ch_ml)
                            else -> q.unitLabel
                        }
                    Text(
                        java.text.NumberFormat.getInstance().format(q.amount) + " " + unit,
                        Modifier.weight(1f),
                        fontFamily = mono,
                        color = muted,
                        fontSize = 11.sp,
                    )
                    Columns(NutritionReportSummary.fromEntries(listOf(e)).values())
                }
            }
        }
    }
}
