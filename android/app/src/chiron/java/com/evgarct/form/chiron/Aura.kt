package com.evgarct.form.chiron

import android.animation.ValueAnimator
import android.os.Build
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.evgarct.form.FormApp
import com.evgarct.form.R
import com.evgarct.form.core.theme.ThemeMode
import com.evgarct.form.data.models.*
import kotlinx.coroutines.delay

internal val Paper = Color(0xFFF3EEE5)
internal val Ink = Color(0xFF1E1A16)
internal val Peach = Color(0xFFF7C6A3)
internal val Sage = Color(0xFFC5D8B4)
internal val Dusk = Color(0xFFCFC4E6)
internal val Butter = Color(0xFFF4E3A1)
internal val Ease = CubicBezierEasing(.2f, .8f, .2f, 1f)
internal val ui = FontFamily(Font(R.font.geist), Font(R.font.geist_bold, FontWeight.Bold))
internal val mono = FontFamily(Font(R.font.jetbrainsmono))
internal val serif =
    FontFamily(
        Font(R.font.sourceserif4),
        Font(R.font.sourceserif4_italic, style = FontStyle.Italic),
    )
internal val display =
    FontFamily(Font(R.font.fraunces), Font(R.font.fraunces_italic, style = FontStyle.Italic))
internal val night
    @Composable get() = MaterialTheme.colorScheme.background != Paper
internal val ink
    @Composable get() = MaterialTheme.colorScheme.onBackground
internal val base
    @Composable get() = MaterialTheme.colorScheme.background
internal val muted
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
internal val glass
    @Composable get() = Color.White.copy(if (night) .07f else .55f)
internal val strong
    @Composable get() = Color.White.copy(if (night) .14f else 1f)
internal val edge
    @Composable get() = Color.White.copy(if (night) .1f else .88f)
internal val trace
    @Composable get() = MaterialTheme.colorScheme.primary
internal val LocalMotion = staticCompositionLocalOf { true }
internal val LocalAmbient = compositionLocalOf { true }
internal val LocalPhotos =
    staticCompositionLocalOf<coil.ImageLoader> { error("Missing photo loader") }

@Composable
internal fun ChironTheme(content: @Composable () -> Unit) {
    val isNight =
        when (FormApp.instance.appPreferences.themeMode) {
            ThemeMode.SYSTEM -> isSystemInDarkTheme()
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
        }
    val scheme =
        if (isNight)
            darkColorScheme(
                background = Color(0xFF15130F),
                onBackground = Color(0xFFFBF9F4),
                surface = Color(0xFF1C1A16),
                onSurface = Color(0xFFFBF9F4),
                onSurfaceVariant = Color(0xFFA8A196),
                primary = Color(0xFFC7A58C),
                onPrimary = Ink,
                surfaceContainer = Color(0xFF24211C),
                surfaceContainerHigh = Color(0xFF2C2822),
            )
        else
            lightColorScheme(
                background = Paper,
                onBackground = Ink,
                surface = Color(0xFFFAF7F1),
                onSurface = Ink,
                onSurfaceVariant = Color(0xFF5F574E),
                primary = Color(0xFF8A5E42),
                surfaceContainer = Color.White,
                surfaceContainerHigh = Color(0xFFEBE4D8),
            )
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val view = androidx.compose.ui.platform.LocalView.current
    val context = LocalContext.current
    val loader = remember {
        coil.ImageLoader.Builder(context)
            .okHttpClient(FormApp.instance.apiClient.okHttpClient)
            .diskCache(null)
            .build()
    }
    DisposableEffect(loader) { onDispose { loader.shutdown() } }
    SideEffect {
        val window = (view.context as? android.app.Activity)?.window
        if (window != null)
            androidx.core.view.WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !isNight
                isAppearanceLightNavigationBars = !isNight
            }
    }
    val motion = remember(lifecycle) { ValueAnimator.areAnimatorsEnabled() }
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(
            LocalContentColor provides ink,
            LocalPhotos provides loader,
            LocalMotion provides motion,
            LocalAmbient provides (motion && lifecycle == Lifecycle.State.RESUMED),
        ) {
            ProvideTextStyle(
                TextStyle(fontFamily = ui, fontSize = 15.sp, lineHeight = 20.sp),
                content,
            )
        }
    }
}

internal fun squirclePath(w: Float, h: Float) =
    Path().apply {
        moveTo(w / 2, 0f)
        cubicTo(.88f * w, 0f, w, .12f * h, w, h / 2)
        cubicTo(w, .88f * h, .88f * w, h, w / 2, h)
        cubicTo(.12f * w, h, 0f, .88f * h, 0f, h / 2)
        cubicTo(0f, .12f * h, .12f * w, 0f, w / 2, 0f)
        close()
    }

internal object Squircle : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) =
        Outline.Generic(squirclePath(size.width, size.height))
}

@Composable
internal fun phase(period: Int, reverse: Boolean = false): State<Float> {
    if (!LocalAmbient.current) return remember { mutableFloatStateOf(0f) }
    return rememberInfiniteTransition(label = "ambient")
        .animateFloat(
            0f,
            1f,
            infiniteRepeatable(
                tween(period, easing = if (reverse) FastOutSlowInEasing else LinearEasing),
                if (reverse) RepeatMode.Reverse else RepeatMode.Restart,
            ),
            label = "cycle",
        )
}

@Composable
internal fun Aura(state: AuraState, soft: Boolean = false) {
    val hues =
        if (night)
            listOf(Color(0xFF6E3F2A), Color(0xFF34492F), Color(0xFF5E4E22), Color(0xFF3C3360))
        else listOf(Peach, Sage, Butter, Dusk)
    val ids =
        when (state) {
            AuraState.MORNING -> listOf(2, 0, 1)
            AuraState.EVENING -> listOf(3, 0, 2)
            AuraState.CLOSED -> listOf(1, 3, 2)
            AuraState.MISSED -> listOf(0, 3, 2)
            else -> listOf(0, 1, 2)
        }
    val colors = ids.map { animateColorAsState(hues[it], tween(1200), label = "mood") }
    val drift = listOf(phase(20000, true), phase(22000, true), phase(26000, true))
    val paper = base
    Canvas(Modifier.fillMaxSize().background(paper)) {
        val w = size.width
        val centers =
            listOf(
                Offset(.23f * w, 120.dp.toPx()),
                Offset(.77f * w, 232.dp.toPx()),
                Offset(.81f * w, 47.dp.toPx()),
            )
        for (i in listOf(2, 0, 1)) {
            val d = (drift[i].value * 2 - 1) * 40.dp.toPx()
            val center = centers[i] + Offset(if (i == 0) d else -d, if (i == 2) d else -d * .6f)
            val color = colors[i].value.copy(alpha = if (soft) .55f else .94f)
            val radius = (if (i == 0) 240 else 200).dp.toPx()
            drawCircle(
                Brush.radialGradient(
                    0f to color,
                    .33f to color.copy(alpha = color.alpha * .78f),
                    1f to color.copy(alpha = 0f),
                    center = center,
                    radius = radius,
                ),
                radius,
                center,
            )
        }
    }
}

@Composable
internal fun Modifier.enter(delayMs: Int = 0, duration: Int = 480, pop: Boolean = false): Modifier {
    if (!LocalMotion.current) return this
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(delayMs.toLong())
        a.animateTo(1f, if (pop) spring(.55f, 500f) else tween(duration, easing = Ease))
    }
    return graphicsLayer {
        val left = (1 - a.value).coerceIn(0f, 1f)
        alpha = 1 - left
        if (pop) {
            scaleX = .6f + a.value * .4f
            scaleY = scaleX
        } else {
            translationY = 10.dp.toPx() * left
            if (Build.VERSION.SDK_INT >= 31 && left > .03f)
                renderEffect = BlurEffect(4.dp.toPx() * left, 4.dp.toPx() * left, TileMode.Decal)
            else renderEffect = null
        }
    }
}

@Composable
internal fun Modifier.tap(
    label: String? = null,
    enabled: Boolean = true,
    click: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(down) {
        if (down) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    val scale =
        animateFloatAsState(
            if (down) .93f else 1f,
            if (down) tween(90) else spring(.65f, 460f),
            label = "press",
        )
    return graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        }
        .semantics {
            if (label != null) {
                contentDescription = label
            }
        }
        .clickable(source, null, enabled, role = Role.Button, onClick = click)
}

@Composable
internal fun GlassButton(
    label: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    click: () -> Unit,
) {
    val shape = RoundedCornerShape(15.dp)
    val fill by animateColorAsState(if (primary) ink else glass, tween(150), label = "fill")
    Box(
        modifier
            .heightIn(min = 48.dp)
            .alpha(if (enabled) 1f else .52f)
            .tap(enabled = enabled, click = click)
            .background(fill, shape)
            .border(1.dp, if (primary) Color.Transparent else edge, shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (primary) base else ink,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun Caption(
    text: String,
    modifier: Modifier = Modifier,
    size: Int = 10,
    color: Color = muted,
) {
    Text(
        text.uppercase(androidx.compose.ui.platform.LocalConfiguration.current.locales[0]),
        modifier,
        fontFamily = mono,
        color = color,
        fontSize = size.sp,
        lineHeight = (size + 3).sp,
        letterSpacing = .35.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
internal fun NumberText(
    text: String,
    size: Int = 24,
    color: Color = ink,
    modifier: Modifier = Modifier,
) {
    Text(
        text,
        modifier,
        fontFamily = display,
        fontSize = size.sp,
        lineHeight = (size + 3).sp,
        letterSpacing = (-.035f * size).sp,
        color = color,
        maxLines = 1,
    )
}

@Composable
internal fun Orb(unread: Int, modifier: Modifier = Modifier, open: () -> Unit) {
    val spin = phase(12000)
    val ping = if (unread > 0) phase(2400) else null
    val wing = remember { Animatable(0f) }
    var previous by remember { mutableIntStateOf(unread) }
    LaunchedEffect(unread) {
        val flap = unread > previous
        previous = unread
        if (flap)
            wing.animateTo(
                0f,
                keyframes {
                    durationMillis = 500
                    -14f at 120
                    4f at 240
                    -6f at 360
                },
            )
    }
    val colors =
        if (night)
            listOf(Color(0xFF6E3F2A), Color(0xFF5E4E22), Color(0xFF34492F), Color(0xFF3C3360))
        else listOf(Peach, Butter, Sage, Dusk)
    val tint = ink
    Box(
        modifier.size(42.dp).tap(str(R.string.hermes_open_button), click = open),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize().shadow(9.dp, Squircle).clip(Squircle)) {
            rotate(spin.value * 360 + 210) {
                drawCircle(Brush.sweepGradient(colors + colors.first()), radius = size.width)
            }
        }
        Icon(
            painterResource(R.drawable.ic_stat_hermes),
            null,
            Modifier.size(22.dp).graphicsLayer { rotationZ = wing.value },
        )
        if (ping != null)
            Canvas(Modifier.align(Alignment.TopEnd).size(12.dp)) {
                drawCircle(
                    tint.copy(.35f * (1 - ping.value)),
                    size.width * (.5f + ping.value * .8f),
                    style = Stroke(2.dp.toPx()),
                )
                drawCircle(if (tint == Ink) Paper else Ink, size.width * .68f)
                drawCircle(tint, size.width * .45f)
            }
    }
}
