@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.evgarct.form.chiron

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.evgarct.form.R
import com.evgarct.form.data.models.*
import com.evgarct.form.ui.nutrition.BarcodeScannerSheet
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

@Composable
internal fun AddSheet(h: Hub, slot: Slot) {
    val repo = h.app.nutritionRepository
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf<NutritionProduct?>(null) }
    var search by rememberSaveable { mutableStateOf("") }
    var source by rememberSaveable { mutableIntStateOf(0) }
    var products by remember { mutableStateOf(ProductSearchPage()) }
    var scan by remember { mutableStateOf(false) }
    var create by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var page by remember { mutableIntStateOf(1) }
    LaunchedEffect(search, source, page) {
        busy = true
        delay(190)
        val result =
            if (source == 2 || search.isNotBlank()) repo.searchProducts(search.trim(), page)
            else repo.recentProducts(if (source == 0) slot.meal else null, page)
        ensureActive()
        val rows = result.getOrNull() ?: ProductSearchPage()
        products = if (page == 1) rows else rows.copy(items = products.items + rows.items)
        busy = false
        error = result.isFailure
    }
    if (scan) {
        BarcodeScannerSheet({ scan = false }) { code ->
            scan = false
            scope.launch {
                val p = repo.findProductByBarcode(code).getOrNull()
                if (p != null) selected = p
                else {
                    search = code
                    source = 2
                }
            }
        }
        return
    }
    ModalBottomSheet(
        onDismissRequest = { h.add = null },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = base,
    ) {
        val product = selected
        Column(
            Modifier.fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(
                    str(slot.label),
                    fontFamily = serif,
                    fontStyle = FontStyle.Italic,
                    fontSize = 28.sp,
                )
                Caption(h.date.format(DateTimeFormatter.ofPattern("EEE · d MMM")))
            }
            if (product != null) Quantity(h, slot, product) { selected = null }
            else if (create)
                CreateProduct(h, search, { create = false }) {
                    selected = it
                    create = false
                }
            else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        search,
                        {
                            search = it
                            page = 1
                        },
                        Modifier.weight(1f).background(strong, RoundedCornerShape(28.dp)),
                        singleLine = true,
                        placeholder = { Text(str(R.string.nutrition_search), fontSize = 14.sp) },
                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                        shape = RoundedCornerShape(28.dp),
                    )
                    IconButton({ scan = true }, Modifier.size(50.dp).background(ink, Squircle)) {
                        Icon(Icons.Rounded.QrCodeScanner, str(R.string.ch_code), tint = base)
                    }
                }
                Segment(
                    listOf(
                        str(R.string.ch_mine),
                        str(R.string.ch_frequent),
                        str(R.string.ch_catalog),
                    ),
                    source,
                ) {
                    source = it
                    page = 1
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                else if (error || products.items.isEmpty())
                    Note(str(if (error) R.string.ch_fail else R.string.nutrition_search_empty))
                products.items.forEach { p ->
                    Row(
                        Modifier.fillMaxWidth().tap { selected = p },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(
                                        p.brand,
                                        num(p.referenceSummary.calories) +
                                            " " +
                                            str(R.string.ch_kcal) +
                                            " / " +
                                            p.referenceBase?.label.orEmpty(),
                                    )
                                    .joinToString(" · "),
                                color = muted,
                                fontSize = 12.sp,
                            )
                        }
                        Icon(
                            Icons.Rounded.Add,
                            null,
                            Modifier.size(32.dp).border(1.dp, ink.copy(.1f), Squircle).padding(7.dp),
                        )
                    }
                    HorizontalDivider(color = ink.copy(.1f))
                }
                if (products.hasMore && !busy) GlassButton(str(R.string.ch_next)) { page++ }
                TextButton(onClick = { create = true }) { Text(str(R.string.ch_create)) }
            }
        }
    }
}

@Composable
private fun Quantity(h: Hub, slot: Slot, p: NutritionProduct, back: () -> Unit) {
    var input by rememberSaveable(p.id) { mutableStateOf("100") }
    var fresh by rememberSaveable(p.id) { mutableStateOf(true) }
    var unit by rememberSaveable(p.id) { mutableIntStateOf(0) }
    val choices =
        listOf(str(if (p.baseUnit == "ml") R.string.ch_ml else R.string.ch_g)) +
            p.pieceSizes.map { it.size } +
            p.servingSizes.map { it.label }
    val value = input.toDoubleOrNull() ?: 0.0
    val quantity =
        when {
            unit == 0 ->
                if (p.baseUnit == "ml") FoodQuantity.Milliliters(value)
                else FoodQuantity.Grams(value)
            unit <= p.pieceSizes.size -> FoodQuantity.Pieces(value, p.pieceSizes[unit - 1].size)
            else ->
                p.servingSizes[unit - p.pieceSizes.size - 1].let {
                    FoodQuantity.Serving(value, it.label, it.id)
                }
        }
    androidx.activity.compose.BackHandler { back() }
    Text(p.name, Modifier.tap { back() }, fontWeight = FontWeight.Bold)
    Row(verticalAlignment = Alignment.Bottom) {
        NumberText(input.ifEmpty { "0" }, 60)
        Text(choices[unit], Modifier.padding(6.dp), color = muted)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(100, 200).forEach { grams ->
            GlassButton(
                grams.toString() + " " + choices[0],
                primary = unit == 0 && value == grams.toDouble(),
            ) {
                unit = 0
                input = grams.toString()
                fresh = true
            }
        }
        if (choices.size > 1)
            GlassButton(choices[1], Modifier.weight(1f), unit == 1) {
                unit = 1
                input = "1"
                fresh = true
            }
        GlassButton("½") {
            input = (value / 2).toString()
            fresh = true
        }
    }
    val totals = NutritionReportSummary.fromNutrients(p.scaledNutrients(quantity)).values()
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(22.dp)) {
        for (i in 0..3) Column {
            MetricIcon(i)
            NumberText(num(totals[i]), 21)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("123", "456", "789", "*0<").forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                line.forEach { digit ->
                    Box(
                        Modifier.weight(1f)
                            .height(50.dp)
                            .background(strong, RoundedCornerShape(14.dp))
                            .tap {
                                when (digit) {
                                    '*' ->
                                        if (choices.size > 1) {
                                            unit = (unit + 1) % choices.size
                                            input = if (unit == 0) "100" else "1"
                                            fresh = true
                                        } else if (!input.contains('.')) {
                                            input = input.ifEmpty { "0" } + "."
                                            fresh = false
                                        }
                                    '<' -> {
                                        input = input.dropLast(1)
                                        fresh = false
                                    }
                                    else -> {
                                        input = ((if (fresh) "" else input) + digit).take(7)
                                        fresh = false
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        when (digit) {
                            '*' ->
                                Text(
                                    if (choices.size == 1) "."
                                    else choices[(unit + 1) % choices.size],
                                    maxLines = 1,
                                )
                            '<' -> Icon(Icons.Rounded.Backspace, str(R.string.ch_minus))
                            else -> NumberText(digit.toString(), 23)
                        }
                    }
                }
            }
        }
    }
    GlassButton(
        str(R.string.ch_add) + " · " + str(slot.label),
        Modifier.fillMaxWidth(),
        true,
        value > 0 && value <= 100000,
    ) {
        h.record(p, quantity, slot)
        h.add = null
    }
}

@Composable
private fun CreateProduct(
    h: Hub,
    query: String,
    back: () -> Unit,
    saved: (NutritionProduct) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(query) }
    val fields = remember { List(5) { mutableStateOf("") } }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    OutlinedTextField(
        name,
        { name = it },
        Modifier.fillMaxWidth(),
        label = { Text(str(R.string.ch_create)) },
    )
    Caption("100 " + str(R.string.ch_g))
    fields.forEachIndexed { i, v ->
        OutlinedTextField(
            v.value,
            { v.value = it.replace(',', '.') },
            Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            label = { Text(str(labels[i])) },
        )
    }
    if (error) Note(str(R.string.ch_save_error))
    GlassButton(
        str(R.string.common_save),
        Modifier.fillMaxWidth(),
        true,
        !busy &&
            name.isNotBlank() &&
            fields.take(4).all { (it.value.toDoubleOrNull() ?: -1.0) >= 0 },
    ) {
        val nutrients = buildJsonArray {
            listOf("energy_kcal", "protein", "fat", "carbohydrates", "fiber").forEachIndexed {
                i,
                key ->
                fields[i].value.toDoubleOrNull()?.let { v ->
                    addJsonObject {
                        put("key", key)
                        put("label", h.app.getString(labels[i]))
                        put("value", v)
                        put("unit", if (i == 0) "kcal" else "g")
                        put("provenance", "stated")
                    }
                }
            }
        }
        val payload = buildJsonObject {
            put("name", name.trim())
            put("baseUnit", "g")
            putJsonArray("nutrientBases") {
                addJsonObject {
                    put("id", "100g")
                    put("label", "100 g")
                    put("amount", 100)
                    put("unit", "g")
                    put("nutrients", nutrients)
                }
            }
        }
        busy = true
        scope.launch {
            val api = h.app.apiClient
            runCatching {
                    api.json.decodeFromString<NutritionProduct>(
                        api.postJson("api/nutrition/products", payload.toString())
                    )
                }
                .onSuccess(saved)
                .onFailure { error = true }
            busy = false
        }
    }
    TextButton(onClick = back) { Text(str(R.string.common_cancel)) }
}
