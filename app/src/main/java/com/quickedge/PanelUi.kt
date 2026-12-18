package com.quickedge

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.core.content.ContextCompat
import android.os.PowerManager
import android.os.Looper
import android.os.Handler
import android.nfc.NfcAdapter
import android.net.wifi.WifiManager
import android.net.ConnectivityManager
import android.location.LocationManager
import android.database.ContentObserver
import android.content.IntentFilter
import android.content.BroadcastReceiver
import android.bluetooth.BluetoothAdapter
import android.app.NotificationManager
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

private val BRIGHTNESS_KEYS =
    setOf("screen_brightness", "screen_brightness_float", "screen_auto_brightness_adj")

@Composable
fun PanelScreen(side: Int, anchorY: Float, imeBottomPx: Int, mode: Int, close: () -> Unit) {
    val ctx = LocalContext.current
    val realDir = LocalLayoutDirection.current
    val baseDensity = LocalDensity.current
    val screenW = LocalConfiguration.current.screenWidthDp
    val scale = Prefs.int(Prefs.PANEL_SCALE, 100) / 100f
    val noRipple = remember { MutableInteractionSource() }
    val launcher = mode == PanelController.MODE_LAUNCHER
    val items = remember {
        Prefs.panelItems().filter {
            if (it.startsWith("app:")) Apps.label(ctx, it.removePrefix("app:")) != null
            else Action.from(it) != Action.NONE
        }
    }
    // runs of sliders and runs of tiles, in the order chosen in the editor
    val segments = remember(items) {
        val out = mutableListOf<Pair<Boolean, List<String>>>()
        items.forEach { id ->
            val sl = id in Actions.SLIDER_IDS
            val last = out.lastOrNull()
            if (last != null && last.first == sl) out[out.lastIndex] = sl to (last.second + id) else out.add(sl to listOf(id))
        }
        out
    }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(800); tick++ } }
    // instant sync with the system: refresh the tiles as soon as a setting / radio / mode changes
    DisposableEffect(Unit) {
        val main = Handler(Looper.getMainLooper())
        var scheduled = false
        val bump = Runnable { scheduled = false; tick++ }
        val poke = {
            if (!scheduled) { scheduled = true; main.postDelayed(bump, 120) } // coalesce bursts of changes
        }
        val obs = object : ContentObserver(main) {
            override fun onChange(selfChange: Boolean, uri: android.net.Uri?) {
                // brightness values change continuously (slider, auto mode) and no tile shows them
                if (uri?.lastPathSegment !in BRIGHTNESS_KEYS) poke()
            }
        }
        val cr = ctx.contentResolver
        listOf(Settings.Global.CONTENT_URI, Settings.Secure.CONTENT_URI, Settings.System.CONTENT_URI)
            .forEach { cr.registerContentObserver(it, true, obs) }
        val rcv = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { poke() }
        }
        val filter = IntentFilter().apply {
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            addAction(LocationManager.MODE_CHANGED_ACTION)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
            addAction(Intent.ACTION_CONFIGURATION_CHANGED) // dark mode
            addAction(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED)
            addAction(ConnectivityManager.ACTION_RESTRICT_BACKGROUND_CHANGED)
            addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
        }
        ContextCompat.registerReceiver(ctx, rcv, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose {
            main.removeCallbacks(bump)
            cr.unregisterContentObserver(obs)
            try { ctx.unregisterReceiver(rcv) } catch (_: Exception) {}
        }
    }

    // enter / exit animation driven by the controller
    val vis = PanelController.visible.value
    val state = remember { MutableTransitionState(false) }
    LaunchedEffect(vis) { state.targetState = vis }
    val scrim = remember { Animatable(0f) }
    LaunchedEffect(vis) { scrim.animateTo(if (vis) 0.32f else 0f, tween(if (vis) 280 else 200)) }
    val origin = TransformOrigin(if (side == 0) 0f else 1f, 0.5f)
    // the launcher window uses exactly the same open/close animation as the quick panel
    val enterAnim: EnterTransition = slideInHorizontally(spring(dampingRatio = 0.82f, stiffness = 380f)) {
        if (side == 0) -it else it
    } + fadeIn(tween(200)) +
        scaleIn(spring(dampingRatio = 0.85f, stiffness = 400f), initialScale = 0.9f, transformOrigin = origin)
    val exitAnim: ExitTransition = slideOutHorizontally(tween(220, easing = FastOutLinearInEasing)) {
        if (side == 0) -it else it
    } + fadeOut(tween(180)) +
        scaleOut(tween(220), targetScale = 0.92f, transformOrigin = origin)
    val imeDp = with(baseDensity) { imeBottomPx.toDp() }
    val marginPx = with(baseDensity) { 12.dp.roundToPx() }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind { drawRect(Color.Black.copy(alpha = scrim.value)) }
                .clickable(noRipple, null) { close() }
                .padding(bottom = imeDp)
        ) {
            AnimatedVisibility(
                visibleState = state,
                modifier = Modifier.layout { measurable, c ->
                    val p = measurable.measure(c.copy(minWidth = 0, minHeight = 0))
                    layout(c.maxWidth, c.maxHeight) {
                        val x = if (side == 0) 0 else c.maxWidth - p.width
                        val maxY = (c.maxHeight - p.height - marginPx).coerceAtLeast(marginPx)
                        val y = if (anchorY >= 0f) {
                            (anchorY - p.height / 2f).toInt().coerceIn(marginPx, maxY)
                        } else {
                            (c.maxHeight - p.height) / 2
                        }
                        p.place(x, y)
                    }
                },
                enter = enterAnim,
                exit = exitAnim
            ) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides realDir,
                    LocalDensity provides Density(baseDensity.density * scale, baseDensity.fontScale)
                ) {
                    val cols = Prefs.int(Prefs.LAUNCHER_COLS, 4).coerceIn(2, 6)
                    val panelW = (if (launcher) minOf(cols * 72f + 40f, screenW / scale - 24f)
                        else minOf(330f, screenW / scale - 24f)).dp
                    Surface(
                        modifier = Modifier
                            .padding(12.dp)
                            .width(panelW)
                            .clickable(noRipple, null) {},
                        shape = RoundedCornerShape(32.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        tonalElevation = 3.dp
                    ) {
                        if (launcher) {
                            LauncherContent(side, panelW.value, close)
                        } else Column(
                            Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            // consecutive sliders sit side by side as vertical pills; tiles are laid out 4 per row
                            segments.forEach { (isSlider, ids) ->
                                if (isSlider) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                        ids.forEach { id ->
                                            if (id == Action.VOLUME_SLIDER.name) VolumeRow() else BrightnessRow()
                                        }
                                    }
                                } else {
                                    ids.chunked(4).forEach { row ->
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            row.forEach { id ->
                                                val active = tick >= 0 && !id.startsWith("app:") &&
                                                    Actions.state(ctx, Action.from(id))
                                                PanelTile(
                                                    id, active,
                                                    onClick = { onItemClick(ctx, id, side, close) { tick++ } },
                                                    onLongClick = {
                                                        if (!id.startsWith("app:") && Actions.openSettings(ctx, Action.from(id))) close()
                                                    }
                                                )
                                            }
                                            repeat(4 - row.size) { Spacer(Modifier.width(64.dp)) }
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
}

fun onItemClick(ctx: Context, id: String, side: Int, close: () -> Unit, refresh: () -> Unit) {
    if (id.startsWith("app:")) {
        val pkg = id.removePrefix("app:")
        val intent = ctx.packageManager.getLaunchIntentForPackage(pkg)
        try {
            if (intent == null) throw IllegalStateException()
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(intent)
        } catch (_: Exception) {
            if (Privileges.root) Root.run("monkey -p $pkg -c android.intent.category.LAUNCHER 1")
        }
        close()
        return
    }
    val a = Action.from(id)
    if (a in Actions.PANEL_STAY) {
        Actions.run(ctx, a, side)
        refresh()
    } else {
        close()
        Actions.run(ctx, a, side, delayed = true)
    }
}

/**
 * Android 16 style quick-settings tile (icon only, to save space): an inactive tile is fully round, an
 * active tile is a filled rounded square, and the corners morph (spring) on toggle and on press.
 * Tap = run, long-press = open the matching system settings page.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PanelTile(id: String, active: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val isApp = id.startsWith("app:")
    val haptic = LocalHapticFeedback.current
    val label = itemLabel(id)
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val radius by animateDpAsState(
        targetValue = when {
            pressed -> 14.dp
            active -> 20.dp
            else -> 32.dp
        },
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 520f),
        label = "tileRadius"
    )
    val bg by animateColorAsState(
        if (active) cs.primary else cs.surfaceContainerHighest, tween(180), label = "tileBg"
    )
    val fg by animateColorAsState(
        if (active) cs.onPrimary else cs.onSurface, tween(180), label = "tileFg"
    )
    Box(
        Modifier
            .size(64.dp)
            .clip(RoundedCornerShape(radius.coerceAtLeast(0.dp)))
            .background(bg)
            .combinedClickable(
                interactionSource = source,
                indication = LocalIndication.current,
                onClick = onClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                }
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        ItemIcon(id, Modifier.size(if (isApp) 36.dp else 26.dp), tint = fg, active = active)
    }
}

/**
 * Vertical level control in the style of the system volume panel: a tall pill with a round icon button on
 * top and a vertical slider under it (filled from the bottom). Colors are the quick panel's own: the pill is
 * like an inactive tile, the button and the fill are the primary color, the empty track the secondary container.
 * Dragging moves the value RELATIVE to the finger (no jump when you touch it); a single tap jumps to that level.
 */
@Composable
private fun LevelPill(
    value: Float,
    onChange: (Float) -> Unit,
    onFinish: () -> Unit,
    onDragState: (Boolean) -> Unit,
    @androidx.annotation.DrawableRes buttonIcon: Int,
    buttonDesc: String,
    onButton: () -> Unit,
    @androidx.annotation.DrawableRes trackIcon: Int,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    var cur by remember { mutableFloatStateOf(value) }
    var dragging by remember { mutableStateOf(false) }
    var heightPx by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(value) { if (!dragging) cur = value }
    Surface(shape = RoundedCornerShape(34.dp), color = cs.surfaceContainerHighest, modifier = modifier) {
        Column(
            Modifier.width(68.dp).padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                Modifier.size(52.dp).clip(CircleShape).background(cs.primary)
                    .clickable { onButton() }
                    .semantics { contentDescription = buttonDesc },
                contentAlignment = Alignment.Center
            ) {
                Icon(painterResource(buttonIcon), null, Modifier.size(24.dp), tint = cs.onPrimary)
            }
            Box(
                Modifier.width(52.dp).height(160.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(cs.secondaryContainer)
                    .onSizeChanged { heightPx = it.height.toFloat().coerceAtLeast(1f) }
                    .pointerInput(Unit) {
                        detectTapGestures { pos ->
                            cur = (1f - pos.y / heightPx).coerceIn(0f, 1f)
                            onChange(cur)
                            onFinish()
                        }
                    }
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { dragging = true; onDragState(true) },
                            onDragEnd = { dragging = false; onDragState(false); onFinish() },
                            onDragCancel = { dragging = false; onDragState(false); onFinish() }
                        ) { change, amount ->
                            change.consume()
                            cur = (cur - amount / heightPx).coerceIn(0f, 1f) // dragging up raises the value
                            onChange(cur)
                        }
                    }
            ) {
                Box(
                    Modifier.align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .fillMaxHeight(cur.coerceIn(0.04f, 1f))
                        .clip(RoundedCornerShape(18.dp))
                        .background(cs.primary)
                )
                Icon(
                    painterResource(trackIcon), null,
                    Modifier.align(Alignment.TopCenter).padding(top = 12.dp).size(22.dp),
                    tint = if (cur > 0.88f) cs.onPrimary else cs.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun VolumeRow() {
    val ctx = LocalContext.current
    val am = remember { ctx.getSystemService(AudioManager::class.java) }
    val stream = AudioManager.STREAM_MUSIC
    val max = remember { am.getStreamMaxVolume(stream).coerceAtLeast(1) }
    var frac by remember { mutableFloatStateOf(am.getStreamVolume(stream) / max.toFloat()) }
    var dragging by remember { mutableStateOf(false) }
    var lastUser by remember { mutableLongStateOf(0L) }
    var lastIdx by remember { mutableIntStateOf(-1) }
    var ringer by remember { mutableIntStateOf(am.ringerMode) }
    // stay in sync with the real media volume (hardware keys, other apps...) and the ringer mode
    LaunchedEffect(Unit) {
        while (true) {
            ringer = am.ringerMode
            if (!dragging && SystemClock.uptimeMillis() - lastUser > 600) {
                frac = am.getStreamVolume(stream) / max.toFloat()
            }
            delay(400)
        }
    }
    LevelPill(
        value = frac,
        onChange = {
            frac = it
            lastUser = SystemClock.uptimeMillis()
            val idx = (it * max).roundToInt()
            if (idx != lastIdx) {
                lastIdx = idx
                try { am.setStreamVolume(stream, idx, 0) } catch (_: Exception) {}
            }
        },
        onFinish = { lastUser = SystemClock.uptimeMillis() },
        onDragState = { dragging = it },
        // tap the round button: normal -> vibrate -> silent
        buttonIcon = when {
            ringer == AudioManager.RINGER_MODE_VIBRATE -> R.drawable.ic_vibration
            ringer == AudioManager.RINGER_MODE_SILENT -> R.drawable.ic_notifications_off
            frac <= 0.001f -> R.drawable.ic_volume_off
            frac < 0.5f -> R.drawable.ic_volume_down
            else -> R.drawable.ic_volume_up
        },
        buttonDesc = stringResource(R.string.vol_media),
        onButton = { Actions.cycleRinger(ctx) },
        trackIcon = R.drawable.ic_music_note
    )
}

@Composable
private fun BrightnessRow() {
    val ctx = LocalContext.current
    var pos by remember { mutableFloatStateOf(Brightness.linearToGamma(currentBrightness(ctx))) }
    var dragging by remember { mutableStateOf(false) }
    var lastUser by remember { mutableLongStateOf(0L) }
    var lastSend by remember { mutableLongStateOf(0L) }
    var auto by remember { mutableStateOf(Actions.state(ctx, Action.AUTO_BRIGHTNESS)) }
    // stay in sync with the real system brightness (also in auto mode)
    LaunchedEffect(Unit) {
        var n = 0
        while (true) {
            auto = Actions.state(ctx, Action.AUTO_BRIGHTNESS)
            if (!dragging && SystemClock.uptimeMillis() - lastUser > 1500) {
                if (auto && Privileges.root) {
                    if (n % 3 == 0) {
                        withContext(Dispatchers.IO) { Brightness.actual() }
                            ?.let { pos = Brightness.linearToGamma(it) }
                    }
                } else {
                    pos = Brightness.linearToGamma(currentBrightness(ctx))
                }
            }
            n++
            delay(700)
        }
    }
    LevelPill(
        value = pos,
        onChange = {
            pos = it
            val now = SystemClock.uptimeMillis()
            lastUser = now
            if (now - lastSend > 50) {
                lastSend = now
                setBrightness(ctx, Brightness.gammaToLinear(it))
            }
        },
        onFinish = {
            lastUser = SystemClock.uptimeMillis()
            setBrightness(ctx, Brightness.gammaToLinear(pos))
        },
        onDragState = { dragging = it },
        // tap the round button: manual <-> automatic brightness
        buttonIcon = when {
            auto -> R.drawable.ic_brightness_auto
            pos < 0.34f -> R.drawable.ic_brightness_low
            pos < 0.67f -> R.drawable.ic_brightness_medium
            else -> R.drawable.ic_brightness_high
        },
        buttonDesc = stringResource(R.string.brightness),
        onButton = { Actions.toggle(ctx, Action.AUTO_BRIGHTNESS); auto = !auto },
        trackIcon = R.drawable.ic_brightness_medium
    )
}

internal fun currentBrightness(ctx: Context): Float {
    val cr = ctx.contentResolver
    val f = Settings.System.getFloat(cr, "screen_brightness_float", -1f)
    val v = if (f >= 0f) f else Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
    return v.coerceIn(0f, 1f)
}

/** Never touches screen_brightness_mode, so auto-brightness stays on. f = linear brightness 0..1. */
internal fun setBrightness(ctx: Context, f0: Float) {
    val f = f0.coerceIn(0.004f, 1f)
    val auto = Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, 0) == 1
    if (!Privileges.root) {
        // no root: needs the "modify system settings" permission; auto-brightness stays on
        if (!Settings.System.canWrite(ctx)) {
            try {
                ctx.startActivity(
                    Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:${ctx.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {}
            return
        }
        try {
            if (auto) Settings.System.putFloat(ctx.contentResolver, "screen_auto_brightness_adj", f * 2 - 1)
            else Settings.System.putInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS, (f * 255).roundToInt().coerceAtLeast(1))
        } catch (_: Exception) {}
        return
    }
    val fs = String.format(Locale.US, "%.4f", f)
    val fallback = if (auto) {
        "settings put system screen_auto_brightness_adj ${String.format(Locale.US, "%.3f", f * 2 - 1)}"
    } else {
        "settings put system screen_brightness ${(f * 255).roundToInt().coerceAtLeast(1)}"
    }
    BrightnessShell.send("cmd display set-brightness $fs || $fallback")
}
