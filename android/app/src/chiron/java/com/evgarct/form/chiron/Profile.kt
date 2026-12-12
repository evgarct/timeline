package com.evgarct.form.chiron

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.health.connect.client.PermissionController
import com.evgarct.form.BuildConfig
import com.evgarct.form.R
import com.evgarct.form.core.preferences.StoredNutritionGoals
import com.evgarct.form.core.theme.ThemeMode
import com.evgarct.form.data.models.*
import kotlinx.coroutines.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal val languages = listOf("ru", "en", "cs")

@Composable
internal fun Profile(h: Hub, account: String, signOut: () -> Unit) {
    if (h.goalsOpen) {
        Goals(h)
        return
    }
    if (h.reminders) {
        Reminders(h)
        return
    }
    val prefs = h.prefs
    val scope = rememberCoroutineScope()
    val activity = checkNotNull(androidx.activity.compose.LocalActivity.current)
    val health = h.app.healthConnectRepository
    var granted by remember { mutableStateOf(false) }
    val launcher =
        rememberLauncherForActivityResult(
            PermissionController.createRequestPermissionResultContract()
        ) {
            granted = it.containsAll(health.permissions)
            if (granted) h.refresh(true)
        }
    LaunchedEffect(Unit) { granted = health.hasPermissions() }
    var confirm by remember { mutableStateOf(false) }
    var start by remember { mutableStateOf(h.settings.getBoolean("cameraStart", false)) }
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(22.dp, 20.dp)
            .padding(bottom = 86.dp),
        verticalArrangement = Arrangement.spacedBy(17.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Avatar(account, 56.dp)
            Column {
                Text(
                    account,
                    fontFamily = serif,
                    fontSize = 28.sp,
                    lineHeight = 32.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Caption(
                    str(
                        if (!h.chat.hermesConfigured) R.string.hermes_status_not_configured
                        else if (h.chat.unreachable || h.offline) R.string.hermes_status_unreachable
                        else R.string.ch_on
                    )
                )
            }
        }
        Column(Modifier.background(glass, RoundedCornerShape(15.dp)).padding(horizontal = 14.dp)) {
            Setting(
                R.drawable.ch_tools_kitchen_2,
                str(R.string.ch_nutrition),
                num(h.targets[0]) + " " + str(R.string.ch_kcal),
            ) {
                h.goalsOpen = true
            }
            HorizontalDivider(color = ink.copy(.08f))
            Setting(R.drawable.ch_shoe, str(R.string.ch_activity), num(h.targets[5])) {
                h.goalsOpen = true
            }
        }
        Column {
            Caption(str(R.string.ch_lang), Modifier.padding(bottom = 6.dp))
            Segment(
                str(R.string.ch_language_names).split(','),
                languages
                    .indexOf(
                        androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language
                    )
                    .let { if (it < 0) 1 else it },
            ) {
                prefs.appLanguage = languages[it]
                h.settings.edit().putString("locale", languages[it]).apply()
                activity.recreate()
            }
        }
        Column {
            Caption(str(R.string.ch_theme), Modifier.padding(bottom = 6.dp))
            Segment(
                listOf(
                    str(R.string.settings_appearance_system),
                    str(R.string.settings_appearance_light),
                    str(R.string.settings_appearance_dark),
                ),
                prefs.themeMode.ordinal,
            ) {
                prefs.updateThemeMode(ThemeMode.entries[it])
            }
        }
        Column(Modifier.background(glass, RoundedCornerShape(15.dp)).padding(horizontal = 14.dp)) {
            Setting(R.drawable.ch_sun, str(R.string.ch_notifications), str(R.string.hermes_title)) {
                h.reminders = true
            }
            HorizontalDivider(color = ink.copy(.08f))
            Setting(
                R.drawable.ch_target,
                str(R.string.ch_health),
                str(if (granted) R.string.ch_connected else R.string.ch_connect),
            ) {
                runCatching {
                        if (granted)
                            activity.startActivity(
                                android.content.Intent(
                                    "android.health.connect.action.HEALTH_HOME_SETTINGS"
                                )
                            )
                        else launcher.launch(health.permissions)
                    }
                    .onFailure { h.warn() }
            }
            HorizontalDivider(color = ink.copy(.08f))
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(str(R.string.ch_camera_start), fontWeight = FontWeight.Bold)
                Switch(
                    start,
                    {
                        start = it
                        h.settings.edit().putBoolean("cameraStart", it).apply()
                    },
                )
            }
        }
        Caption(
            str(R.string.app_name) + " ${BuildConfig.VERSION_NAME} · " + str(R.string.settings_signout),
            Modifier.tap { confirm = true }.padding(6.dp),
        )
        Text(str(R.string.ch_credits), fontSize = 11.sp, lineHeight = 15.sp, color = muted)
    }
    if (confirm)
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(str(R.string.settings_signout)) },
            text = {
                if (h.outbox.isNotEmpty() || h.app.mealPhotoQueueStore.snapshot().isNotEmpty())
                    Text(str(R.string.ch_queue))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            h.app.authRepository.signOut()
                            signOut()
                        }
                    },
                    enabled = h.outbox.isEmpty() && h.app.mealPhotoQueueStore.snapshot().isEmpty(),
                ) {
                    Text(str(R.string.settings_signout))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) { Text(str(R.string.common_cancel)) }
            },
        )
}

@Composable
private fun Setting(icon: Int, title: String, value: String, click: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).tap(click = click),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(painterResource(icon), null, Modifier.size(20.dp), muted)
        Text(title, Modifier.weight(1f), fontWeight = FontWeight.Bold)
        Text(value, fontSize = 13.sp, color = muted)
        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(16.dp), muted)
    }
}

@Composable
internal fun Segment(items: List<String>, selected: Int, select: (Int) -> Unit) {
    BoxWithConstraints(
        Modifier.fillMaxWidth()
            .height(48.dp)
            .background(glass, RoundedCornerShape(17.dp))
            .border(1.dp, edge, RoundedCornerShape(17.dp))
            .padding(5.dp)
    ) {
        val width = maxWidth / items.size
        val x by animateDpAsState(width * selected, spring(.8f, 420f), label = "segment")
        Box(
            Modifier.offset(x)
                .width(width)
                .fillMaxHeight()
                .shadow(4.dp, RoundedCornerShape(13.dp))
                .background(strong)
        )
        Row {
            items.forEachIndexed { i, name ->
                Box(
                    Modifier.width(width).fillMaxHeight().tap { select(i) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        name,
                        fontSize = 14.sp,
                        maxLines = 1,
                        fontWeight = FontWeight.Bold,
                        color = if (i == selected) ink else muted,
                    )
                }
            }
        }
    }
}

@Composable
internal fun Subhead(title: String, back: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(back, Modifier.size(40.dp).background(strong, Squircle)) {
            Icon(Icons.Rounded.ChevronLeft, str(R.string.ch_back))
        }
        Text(title, Modifier.padding(start = 10.dp), fontFamily = serif, fontSize = 28.sp)
    }
}

@Composable
internal fun Goals(h: Hub) {
    val values = remember { h.targets.map { it.toString() }.toMutableStateList() }
    val goals = values.map { it.toIntOrNull() ?: 0 }
    val macro = goals[1] * 4 + goals[2] * 9 + goals[3] * 4
    val haptic = LocalHapticFeedback.current
    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 22.dp).enter()) {
        Subhead(str(R.string.ch_targets)) { h.goalsOpen = false }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            listOf(0..4, 5..6).forEach { indices ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    Arrangement.SpaceBetween,
                    Alignment.CenterVertically,
                ) {
                    Caption(
                        str(if (indices.first == 0) R.string.ch_nutrition else R.string.ch_activity)
                    )
                    if (indices.first == 0)
                        Text(
                            str(R.string.ch_suggest),
                            Modifier.tap {
                                h.chatOpen = true
                                h.send(h.app.getString(R.string.ch_suggest_msg))
                            },
                            color = trace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                        )
                }
                Column(
                    Modifier.background(glass, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp)
                ) {
                    indices.forEach { i ->
                        if (i != indices.first) HorizontalDivider(color = ink.copy(.08f))
                        Row(
                            Modifier.heightIn(min = 60.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            MetricIcon(i)
                            Text(
                                str(labels[i]),
                                Modifier.weight(1f),
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                            )
                            BasicTextField(
                                values[i],
                                { v -> if (v.length <= 6 && v.all(Char::isDigit)) values[i] = v },
                                Modifier.width(90.dp),
                                singleLine = true,
                                textStyle =
                                    TextStyle(
                                        color = ink,
                                        fontFamily = display,
                                        fontSize = 23.sp,
                                        textAlign = TextAlign.End,
                                    ),
                                keyboardOptions =
                                    KeyboardOptions(keyboardType = KeyboardType.Number),
                                cursorBrush = SolidColor(ink),
                            )
                            if (i != 5)
                                Text(
                                    str(if (i == 0 || i == 6) R.string.ch_kcal else R.string.ch_g),
                                    fontFamily = mono,
                                    color = muted,
                                    fontSize = 10.sp,
                                )
                            listOf(-1, 1).forEach { dir ->
                                fun step() {
                                    values[i] =
                                        ((values[i].toIntOrNull() ?: 0) + dir * increments[i])
                                            .coerceIn(1, 999999)
                                            .toString()
                                }
                                val name =
                                    str(if (dir == 1) R.string.ch_plus else R.string.ch_minus)
                                Box(
                                    Modifier.size(36.dp)
                                        .background(strong, Squircle)
                                        .pointerInput(i, dir) {
                                            detectTapGestures(
                                                onPress = {
                                                    coroutineScope {
                                                        val job = launch {
                                                            delay(450)
                                                            while (isActive) {
                                                                step()
                                                                delay(100)
                                                            }
                                                        }
                                                        try {
                                                            tryAwaitRelease()
                                                        } finally {
                                                            job.cancel()
                                                        }
                                                    }
                                                },
                                                onTap = { step() },
                                            )
                                        }
                                        .semantics {
                                            contentDescription = name
                                            onClick {
                                                step()
                                                true
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        if (dir > 0) Icons.Rounded.Add else Icons.Rounded.Remove,
                                        null,
                                        Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                if (indices.first == 0)
                    Text(
                        str(R.string.ch_balance, num(macro), num(macro - goals[0])),
                        Modifier.padding(vertical = 8.dp),
                        fontSize = 13.sp,
                        color = muted,
                    )
            }
        }
        GlassButton(
            str(R.string.common_save),
            Modifier.fillMaxWidth().padding(vertical = 12.dp),
            true,
            goals.all { it > 0 },
        ) {
            h.targets = goals
            h.prefs.nutritionGoals =
                StoredNutritionGoals(
                    goals[0].toDouble(),
                    goals[1].toDouble(),
                    goals[2].toDouble(),
                    goals[3].toDouble(),
                )
            h.prefs.stepGoal = goals[5]
            h.settings.edit().putInt("fiber", goals[4]).putInt("active", goals[6]).apply()
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            h.goalsOpen = false
            h.refresh()
        }
    }
}
