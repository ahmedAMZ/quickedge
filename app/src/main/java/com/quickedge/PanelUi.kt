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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import android.content.ContentResolver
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
    // Any change of a system state bumps this counter; the tile states are then re-read OFF the main thread.
    val tickState = remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val tileIds = remember(items) { items.filter { it !in Actions.SLIDER_IDS && !it.startsWith("app:") } }
    var states by remember { mutableStateOf(readStates(ctx, tileIds)) } // first frame is already correct
    LaunchedEffect(tileIds) {
        snapshotFlow { tickState.intValue }.drop(1).collectLatest {
            states = withContext(Dispatchers.Default) { readStates(ctx, tileIds) }
        }
    }
    // slow safety net for the few states that have no change event
    LaunchedEffect(Unit) { while (true) { delay(5000); tickState.intValue++ } }
    // after a tap: refresh now and once more when a toggle that did not happen has been given up
    val refresh: () -> Unit = {
        tickState.intValue++
        scope.launch { delay(2700); tickState.intValue++ }
    }
    // instant sync with the system: refresh the tiles as soon as a setting / radio / mode changes
    DisposableEffect(Unit) {
        val main = Handler(Looper.getMainLooper())
        var scheduled = false
        val bump = Runnable { scheduled = false; tickState.intValue++ }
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
        // auto-sync has no setting URI: it has its own status listener (called on a background thread)
        val syncHandle = ContentResolver.addStatusChangeListener(ContentResolver.SYNC_OBSERVER_TYPE_SETTINGS) {
            main.post { poke() }
        }
        onDispose {
            main.removeCallbacks(bump)
            ContentResolver.removeStatusChangeListener(syncHandle)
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
                            // consecutive sliders share one soft dark backdrop; tiles are laid out 4 per row
                            segments.forEach { (isSlider, ids) ->
                                if (isSlider) {
                                    // one soft dark backdrop that groups the sliders
                                    Surface(
                                        shape = RoundedCornerShape(26.dp),
                                        color = Color.Black.copy(alpha = 0.2f)
                                    ) {
                                        Column(
                                            Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            ids.forEach { id ->
                                                if (id == Action.VOLUME_SLIDER.name) VolumeRow() else BrightnessRow()
                                            }
                                        }
                                    }
                                } else {
                                    ids.chunked(4).forEach { row ->
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            row.forEach { id ->
                                                val active = states[id] == true
                                                PanelTile(
                                                    id, active,
                                                    onClick = { onItemClick(ctx, id, side, close) { refresh() } },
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

/** Reads the on/off state of every tile (several binder calls: never on the main thread). */
private fun readStates(ctx: Context, ids: List<String>): Map<String, Boolean> =
    ids.associateWith { Actions.state(ctx, Action.from(it)) }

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
 * Slider: dragging moves it RELATIVE to your finger (no jump when you touch it, proportional to the drag),
 * and a single tap jumps to the tapped position.
 */
@Composable
private fun RelSlider(
    value: Float,
    onChange: (Float) -> Unit,
    onFinish: () -> Unit,
    onDragState: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    var cur by remember { mutableFloatStateOf(value) }
    var dragging by remember { mutableStateOf(false) }
    var widthPx by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(value) { if (!dragging) cur = value }
    val active = cs.primary
    val inactive = cs.secondaryContainer
    val endDot = cs.onSurface.copy(alpha = 0.6f)
    Canvas(
        modifier
            .height(44.dp)
            .fillMaxWidth()
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                // a single tap jumps to that position
                detectTapGestures { pos ->
                    cur = (pos.x / widthPx).coerceIn(0f, 1f)
                    onChange(cur)
                    onFinish()
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { dragging = true; onDragState(true) },
                    onDragEnd = { dragging = false; onDragState(false); onFinish() },
                    onDragCancel = { dragging = false; onDragState(false); onFinish() }
                ) { change, amount ->
                    change.consume()
                    cur = (cur + amount / widthPx).coerceIn(0f, 1f)
                    onChange(cur)
                }
            }
    ) {
        val w = size.width
        val cy = size.height / 2f
        val th = 16.dp.toPx()
        val gap = 6.dp.toPx()
        val hw = 4.dp.toPx()
        val hh = 34.dp.toPx()
        val r = th / 2f
        val x = cur * (w - hw) + hw / 2f
        val ix = x + hw / 2f + gap
        if (ix < w) drawRoundRect(inactive, Offset(ix, cy - r), Size(w - ix, th), CornerRadius(r))
        val ax = x - hw / 2f - gap
        if (ax > 0f) drawRoundRect(active, Offset(0f, cy - r), Size(ax, th), CornerRadius(r))
        drawRoundRect(active, Offset(x - hw / 2f, cy - hh / 2f), Size(hw, hh), CornerRadius(hw / 2f))
        if (ix < w - r * 2) drawCircle(endDot, 2.dp.toPx(), Offset(w - r, cy))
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
    // follow the real media volume (hardware keys, other apps...) and the ringer mode
    fun syncNow() {
        ringer = am.ringerMode
        if (!dragging && SystemClock.uptimeMillis() - lastUser > 600) {
            frac = am.getStreamVolume(stream) / max.toFloat()
        }
    }
    DisposableEffect(Unit) {
        val rcv = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { syncNow() }
        }
        val f = IntentFilter().apply {
            addAction("android.media.VOLUME_CHANGED_ACTION")
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
        }
        ContextCompat.registerReceiver(ctx, rcv, f, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { try { ctx.unregisterReceiver(rcv) } catch (_: Exception) {} }
    }
    // slow fallback in case a ROM does not send the volume broadcast
    LaunchedEffect(Unit) { while (true) { syncNow(); delay(3000) } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        // tap: normal -> vibrate -> silent
        IconButton(onClick = { Actions.cycleRinger(ctx) }, modifier = Modifier.size(40.dp)) {
            Icon(
                painterResource(
                    when (ringer) {
                        AudioManager.RINGER_MODE_VIBRATE -> R.drawable.ic_vibration
                        AudioManager.RINGER_MODE_SILENT -> R.drawable.ic_notifications_off
                        else -> R.drawable.ic_volume_up
                    }
                ),
                stringResource(R.string.vol_media),
                tint = if (ringer == AudioManager.RINGER_MODE_NORMAL) LocalContentColor.current else MaterialTheme.colorScheme.primary
            )
        }
        RelSlider(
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
            modifier = Modifier.weight(1f).padding(start = 8.dp)
        )
    }
}

@Composable
private fun BrightnessRow() {
    val ctx = LocalContext.current
    var pos by remember { mutableFloatStateOf(Brightness.linearToGamma(currentBrightness(ctx))) }
    var dragging by remember { mutableStateOf(false) }
    var lastUser by remember { mutableLongStateOf(0L) }
    var lastSend by remember { mutableLongStateOf(0L) }
    var auto by remember { mutableStateOf(Actions.state(ctx, Action.AUTO_BRIGHTNESS)) }
    // manual mode: the brightness IS a setting, so an observer is enough (no polling)
    DisposableEffect(Unit) {
        val main = Handler(Looper.getMainLooper())
        val obs = object : ContentObserver(main) {
            override fun onChange(selfChange: Boolean) {
                auto = Actions.state(ctx, Action.AUTO_BRIGHTNESS)
                if (!dragging && SystemClock.uptimeMillis() - lastUser > 1500 && !(auto && Privileges.root)) {
                    pos = Brightness.linearToGamma(currentBrightness(ctx))
                }
            }
        }
        val cr = ctx.contentResolver
        listOf("screen_brightness", "screen_brightness_float", "screen_brightness_mode", "screen_auto_brightness_adj")
            .forEach { cr.registerContentObserver(Settings.System.getUriFor(it), false, obs) }
        onDispose {
            cr.unregisterContentObserver(obs)
            Brightness.release() // closes the root shell used to read the real brightness
        }
    }
    // auto mode: the light sensor moves the real brightness and it is not stored anywhere, so it is read
    // (slowly, through one persistent root shell) only while auto-brightness is on
    LaunchedEffect(auto) {
        if (!auto || !Privileges.root) return@LaunchedEffect
        while (true) {
            if (!dragging && SystemClock.uptimeMillis() - lastUser > 1500) {
                withContext(Dispatchers.IO) { Brightness.actual() }?.let { pos = Brightness.linearToGamma(it) }
            }
            delay(2500)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        // tap: manual <-> automatic brightness
        IconButton(
            onClick = { Actions.toggle(ctx, Action.AUTO_BRIGHTNESS); auto = !auto },
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                painterResource(if (auto) R.drawable.ic_brightness_auto else R.drawable.ic_brightness_medium),
                stringResource(R.string.brightness),
                tint = if (auto) MaterialTheme.colorScheme.primary else LocalContentColor.current
            )
        }
        RelSlider(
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
            modifier = Modifier.weight(1f).padding(start = 8.dp)
        )
    }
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
