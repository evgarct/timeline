package com.evgarct.form.chiron

import android.content.Intent
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import com.evgarct.form.R
import com.evgarct.form.data.models.*
import com.evgarct.form.ui.nutrition.report.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.*
import kotlinx.coroutines.launch

@Composable
internal fun Report(h: Hub, entries: List<FoodEntry>, steps: Long?, batches: List<MealPhotoBatch>, account: String) {
    val context = LocalContext.current
    val errorText = str(R.string.ch_export_error)
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var busy by remember { mutableStateOf(false) }
    var lang by rememberSaveable {
        mutableStateOf(
            h.settings.getString("report", Locale.getDefault().language)?.takeIf { it in languages }
                ?: "en"
        )
    }
    var menu by remember { mutableStateOf(false) }
    val week = h.today.minusDays(h.today.dayOfWeek.value - 1L)
    val pager =
        rememberPagerState(
            5200 - (ChronoUnit.DAYS.between(h.date, week) + 6).coerceAtLeast(0).toInt() / 7
        ) {
            5201
        }
    LaunchedEffect(h.date) {
        val idx = 5200 - (ChronoUnit.DAYS.between(h.date, week) + 6).coerceAtLeast(0).toInt() / 7
        if (idx != pager.currentPage) pager.scrollToPage(idx.coerceIn(0, 5200))
    }
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp)
            .padding(bottom = 105.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().height(64.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f).tap(str(R.string.ch_date)) { chooseDay(h, context) },
                verticalAlignment = Alignment.CenterVertically) {
                Text(str(R.string.ch_report), fontSize = 28.sp, fontFamily = serif)
                Caption(str(R.string.ch_for_day), Modifier.padding(start = 12.dp))
            }
            ProfileButton(h, account)
        }
        HorizontalPager(pager, Modifier.fillMaxWidth().padding(vertical = 12.dp)) { p ->
            val start = week.minusWeeks((5200 - p).toLong())
            var dots by remember(start) { mutableStateOf(emptySet<LocalDate>()) }
            LaunchedEffect(start, entries) {
                if (p != pager.currentPage) return@LaunchedEffect
                dots =
                    (0L..6L)
                        .map { start.plusDays(it) }
                        .filter { day ->
                            day <= h.today &&
                                (if (day == h.date) entries.isNotEmpty()
                                else
                                    h.app.nutritionRepository
                                        .getEntries(day.at(), TimeZone.getDefault())
                                        .getOrNull()
                                        ?.isNotEmpty() == true)
                        }
                        .toSet()
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val width = (maxWidth - 36.dp) / 7
                val index = ChronoUnit.DAYS.between(start, h.date).toInt()
                val x by
                    animateDpAsState(
                        (width + 6.dp) * index.coerceIn(0, 6),
                        spring(.7f, 420f),
                        label = "weekday",
                    )
                if (index in 0..6)
                    Box(Modifier.offset(x).width(width).height(46.dp).background(ink, Squircle))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(7) { i ->
                        val d = start.plusDays(i.toLong())
                        val color = if (d == h.date) base else ink
                        Column(
                            Modifier.width(width)
                                .height(46.dp)
                                .alpha(if (d > h.today) .32f else 1f)
                                .background(
                                    if (d == h.date) Color.Transparent
                                    else if (d == h.today) strong else glass,
                                    Squircle,
                                )
                                .tap(enabled = d <= h.today) {
                                    h.date = d
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                },
                            Arrangement.Center,
                            Alignment.CenterHorizontally,
                        ) {
                            Caption(
                                d.format(DateTimeFormatter.ofPattern("EE")).take(2),
                                size = 9,
                                color = color.copy(.7f),
                            )
                            NumberText(d.dayOfMonth.toString(), 18, color)
                            Box(
                                Modifier.size(4.dp)
                                    .background(
                                        if (d in dots) color else Color.Transparent,
                                        Squircle,
                                    )
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Crossfade(h.date, animationSpec = tween(200), label = "report") { day ->
            val totals =
                NutritionReportSummary.fromEntries(
                        if (day == h.date) entries else h.dayEntries(day)
                    )
                    .values()
            val shape = RoundedCornerShape(18.dp)
            Column(
                Modifier.fillMaxWidth()
                    .shadow(14.dp, shape, ambientColor = Ink.copy(.12f), spotColor = Ink.copy(.1f))
                    .background(if (night) Color(0xFF24211C) else Color.White)
                    .background(
                        Brush.linearGradient(
                            listOf(
                                Color.Transparent,
                                Peach.copy(.38f),
                                Color.Transparent,
                                Sage.copy(.32f),
                            )
                        )
                    )
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Caption(day.format(DateTimeFormatter.ofPattern("EEE, d MMMM")))
                    Caption(str(R.string.ch_url))
                }
                Row(verticalAlignment = Alignment.Bottom) {
                    NumberText(num(totals[0]), 46)
                    Caption(
                        "/ " + num(h.targets[0]) + " " + str(R.string.ch_kcal),
                        Modifier.padding(8.dp),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    for (i in 1..4) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        MetricIcon(i)
                        NumberText(num(totals[i]), 20)
                    }
                }
                val photos = batches.flatMap { it.photos }.filter { it.includeInPdf }
                if (photos.isNotEmpty())
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(photos) { photo ->
                            Photo(
                                photo.thumbnailUrl,
                                Modifier.size(52.dp).tap {
                                    h.viewer =
                                        Slot.resolve(
                                            batches.first { photo in it.photos }.parsedMealType,
                                            batches.first { photo in it.photos }.createdAt,
                                        )
                                },
                            )
                        }
                    }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MetricIcon(5)
                    NumberText(steps?.let { num(it) } ?: "—", 20)
                    Caption(str(R.string.ch_steps))
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val enabled = entries.isNotEmpty() && !busy && h.outbox.isEmpty()
            Box(
                Modifier.weight(1f)
                    .height(56.dp)
                    .background(ink, RoundedCornerShape(14.dp))
                    .alpha(if (enabled || busy) 1f else .55f)
                    .tap(enabled = enabled) {
                        busy = true
                        val day = h.date.at()
                        val tz = TimeZone.getDefault()
                        val g = h.prefs.nutritionGoals
                        val locale = Locale.forLanguageTag(lang)
                        scope.launch {
                            try {
                                val repo = h.app.nutritionRepository
                                val payload =
                                    NutritionReportBuilder.buildPayload(
                                        day,
                                        entries,
                                        tz,
                                        h.targets[5],
                                        NutritionGoals(
                                            g.calories,
                                            g.protein,
                                            g.fat,
                                            g.carbohydrates,
                                        ),
                                        repo,
                                        h.app.healthConnectRepository,
                                    )
                                val (pdf, og) =
                                    withContext(Dispatchers.Default) {
                                        NutritionReportRenderer.renderPdf(
                                            context,
                                            payload,
                                            locale,
                                        ) to
                                            NutritionReportRenderer.renderOgImage(
                                                context,
                                                payload,
                                                locale,
                                            )
                                    }
                                val url = repo.submitReport(pdf, og, day, tz).getOrThrow()
                                ensureActive()
                                context.startActivity(
                                    Intent.createChooser(
                                        Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, url)
                                        },
                                        null,
                                    )
                                )
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                h.snack.showSnackbar(errorText)
                            } finally {
                                busy = false
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = base)
                else
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.IosShare, null, Modifier.size(19.dp), base)
                        Text(
                            str(R.string.ch_share),
                            Modifier.padding(start = 8.dp),
                            fontWeight = FontWeight.Bold,
                            color = base,
                        )
                    }
            }
            Box {
                GlassButton(lang.uppercase(), Modifier.width(64.dp).height(56.dp)) { menu = true }
                DropdownMenu(menu, { menu = false }) {
                    languages.forEach { item ->
                        DropdownMenuItem(
                            { Text(item.uppercase()) },
                            {
                                lang = item
                                h.prefs.reportLanguage = item
                                h.settings.edit().putString("report", item).apply()
                                menu = false
                            },
                        )
                    }
                }
            }
        }
        SyncPill(h)
    }
}
