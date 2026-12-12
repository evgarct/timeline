package com.evgarct.form.chiron

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import com.evgarct.form.R
import com.evgarct.form.data.models.*
import com.evgarct.form.ui.hermes.HermesUiMessage
import java.text.NumberFormat
import java.util.UUID
import kotlinx.serialization.json.*

private fun JsonObject.text(name: String) = (this[name] as? JsonPrimitive)?.contentOrNull.orEmpty()

private fun JsonObject.rows(name: String) = (this[name] as? JsonArray).orEmpty()

private fun JsonObject.decimal(name: String) = text(name).toDoubleOrNull() ?: 0.0

@Composable
internal fun Advice(h: Hub, msg: HermesUiMessage) {
    val blocks = msg.blocks
    val suggest = blocks.firstOrNull { it.text("type") == "suggest" }
    val grams = suggest?.decimal("grams") ?: 0.0
    var product by remember(msg.id) { mutableStateOf<NutritionProduct?>(null) }
    LaunchedEffect(msg.id) {
        val id = suggest?.text("productId") ?: return@LaunchedEffect
        val api = h.app.apiClient
        if (runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false))
            product =
                runCatching {
                        api.json.decodeFromString<NutritionProduct>(
                            api.get("api/nutrition/products/" + id)
                        )
                    }
                    .getOrNull()
                    ?.takeIf { it.baseUnit == "g" }
    }
    fun act(action: JsonObject) {
        val ref = action.text("ref")
        when (action.text("do")) {
            "open" ->
                when (ref) {
                    "camera" -> h.camera()
                    "nutrition",
                    "food" -> h.tab = Tab.Food
                    "goals" -> h.goalsOpen = true
                    else -> h.chatOpen = true
                }
            "reply" -> {
                h.send(ref)
                h.dismiss(msg.id)
            }
            "add_food" ->
                product?.let { p ->
                    if (grams > 0) {
                        val slot =
                            Slot.entries.find { it.meal.name.equals(ref, true) }
                                ?: Slot.now(h.minute)
                        h.record(p, FoodQuantity.Grams(grams), slot, true)
                        h.dismiss(msg.id)
                    }
                }
        }
    }
    var dx by remember { mutableFloatStateOf(0f) }
    Column(
        Modifier.fillMaxWidth()
            .graphicsLayer { translationX = dx }
            .pointerInput(msg.id) {
                detectHorizontalDragGestures(
                    onDragCancel = { dx = 0f },
                    onDragEnd = {
                        if (dx < -80.dp.toPx()) {
                            h.dismiss(msg.id)
                            h.send(h.app.getString(R.string.ch_dismiss))
                        }
                        dx = 0f
                    },
                ) { _, drag ->
                    dx = (dx + drag).coerceAtMost(0f)
                }
            },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        blocks.take(4).forEach { b ->
            when (b.text("type")) {
                "headline" -> Hero(b.text("lead"), b.text("accent"))
                "note" -> Text(b.text("text"), color = muted)
                "stat" -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        NumberText(b.text("value"), 48)
                        Text(b.text("unit"), color = muted)
                        Text(b.text("delta"), fontWeight = FontWeight.Bold, color = trace)
                    }
                    Text(b.text("caption"), color = muted, fontSize = 13.sp)
                }
                "table" -> {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        Text(b.text("title"), fontFamily = serif, fontStyle = FontStyle.Italic)
                        Caption(b.text("col"))
                    }
                    b.rows("rows").take(4).forEach { r ->
                        val cells =
                            (r as? JsonArray)
                                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                                .orEmpty()
                        HorizontalDivider(color = ink.copy(.08f))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(cells.getOrNull(0).orEmpty(), Modifier.weight(1f))
                            NumberText(cells.getOrNull(1).orEmpty(), 18)
                            Caption(cells.getOrNull(2).orEmpty())
                        }
                    }
                }
                "checklist" ->
                    b.rows("items").filterIsInstance<JsonObject>().forEach { item ->
                        var checked by
                            remember(msg.id, item.text("id")) {
                                mutableStateOf(item.text("done") == "true")
                            }
                        Row(
                            Modifier.fillMaxWidth().tap(enabled = !h.chat.thinking) {
                                checked = !checked
                                h.send((if (checked) "✓ " else "○ ") + item.text("text"))
                            },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked, null)
                            Text(
                                item.text("text"),
                                Modifier.padding(start = 10.dp),
                                textDecoration =
                                    if (checked)
                                        androidx.compose.ui.text.style.TextDecoration.LineThrough
                                    else null,
                            )
                        }
                    }
                "warn" ->
                    Row(Modifier.height(IntrinsicSize.Min)) {
                        Box(Modifier.width(2.dp).fillMaxHeight().background(trace))
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(b.text("title"), fontWeight = FontWeight.Bold)
                            Text(b.text("text"), fontSize = 14.sp, color = muted)
                        }
                    }
                "progress" -> {
                    val metric =
                        when (b.text("metric")) {
                            "water" -> R.string.ch_water
                            "protein" -> R.string.ch_protein
                            "fiber" -> R.string.ch_fiber
                            else -> R.string.ch_steps
                        }
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        Text(str(metric), fontWeight = FontWeight.Bold)
                        val fmt = NumberFormat.getInstance()
                        NumberText(
                            fmt.format(b.decimal("value")) + " / " + fmt.format(b.decimal("goal")),
                            18,
                        )
                    }
                    BoxWithConstraints(
                        Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Track(
                            (b.decimal("value") / b.decimal("goal").coerceAtLeast(.001)).toFloat(),
                            ink,
                        )
                        if ("pace" in b)
                            Box(
                                Modifier.offset(x = maxWidth * b.decimal("pace").toFloat())
                                    .size(2.dp, 12.dp)
                                    .background(trace)
                            )
                    }
                    Caption(b.text("caption"))
                }
                "suggest" ->
                    product?.let { p ->
                        Column(
                            Modifier.fillMaxWidth()
                                .background(glass, RoundedCornerShape(15.dp))
                                .padding(14.dp)
                        ) {
                            Text(p.name, fontWeight = FontWeight.Bold)
                            Caption(num(grams) + " " + str(R.string.ch_g))
                            val totals =
                                NutritionReportSummary.fromNutrients(
                                        p.scaledNutrients(FoodQuantity.Grams(grams))
                                    )
                                    .values()
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                listOf(1, 2, 3, 0).forEach {
                                    MetricIcon(it)
                                    NumberText(num(totals[it]), 17)
                                }
                            }
                            val protein =
                                NutritionReportSummary.fromEntries(h.dayEntries(h.date)).protein +
                                    totals[1]
                            Text(
                                str(R.string.ch_protein) +
                                    " · " +
                                    num(protein / h.targets[1] * 100) +
                                    "%",
                                color = trace,
                                fontSize = 13.sp,
                            )
                        }
                    }
                "ask" -> {
                    Text(b.text("text"))
                    val choices =
                        b.rows("options")
                            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                            .take(3)
                    Answers(choices) {
                        if (!h.chat.thinking) {
                            h.send(choices[it])
                            h.dismiss(msg.id)
                        }
                    }
                }
                "actions" ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("primary", "secondary").forEach { key ->
                            (b[key] as? JsonObject)?.let { action ->
                                GlassButton(
                                    action.text("label"),
                                    Modifier.weight(1f),
                                    key == "primary",
                                    !h.chat.thinking &&
                                        (action.text("do") != "add_food" || product != null),
                                ) {
                                    act(action)
                                }
                            }
                        }
                    }
            }
        }
        if (blocks.size > 4) GlassButton(str(R.string.hermes_open_button)) { h.chatOpen = true }
    }
}
