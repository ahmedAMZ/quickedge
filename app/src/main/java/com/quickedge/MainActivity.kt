package com.quickedge

import android.app.LocaleManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.LocaleList
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Save
import kotlinx.coroutines.delay
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.focus.focusRequester
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Prefs.raw().getBoolean(Prefs.ENABLED, false) && Settings.canDrawOverlays(this)) {
            ContextCompat.startForegroundService(this, Intent(this, EdgeService::class.java))
        }
        setContent { QuickEdgeTheme { HomeScreen() } }
    }

    override fun onStop() {
        super.onStop()
        EdgePreview.hide()
    }
}

private val TABS = listOf(R.string.left_edge, R.string.right_edge, R.string.settings_tab)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen() {
    val ctx = LocalContext.current
    val realDir = LocalLayoutDirection.current
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState(pageCount = { TABS.size })
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh++ }
    val overlay = remember(refresh) { Settings.canDrawOverlays(ctx) }
    val root by produceState<Boolean?>(null, refresh) {
        value = withContext(Dispatchers.IO) { Root.hasRoot().also { Privileges.root = it } }
    }
    val enabled = Prefs.bool(Prefs.ENABLED, false)
    var picker by remember { mutableStateOf<Pair<Int, Gesture>?>(null) }
    var langDialog by remember { mutableStateOf(false) }
    var editor by remember { mutableStateOf(false) }
    var launcherEditor by remember { mutableStateOf(false) }
    var imeTest by remember { mutableStateOf(false) }
    var about by remember { mutableStateOf(false) }
    var updateOpen by remember { mutableStateOf(false) }
    var autoFound by remember { mutableStateOf<Updater.Check?>(null) }
    // optional daily check: only speaks up when there is something new
    LaunchedEffect(Unit) {
        if (Prefs.raw().getBoolean(Prefs.UPDATE_AUTO, false) && Updater.due()) {
            val c = Updater.check(ctx)
            if (c is Updater.Check.Newer) { autoFound = c; updateOpen = true }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    PowerToggle(enabled) { on ->
                        Prefs.put(Prefs.ENABLED, on)
                        val i = Intent(ctx, EdgeService::class.java)
                        if (on) ContextCompat.startForegroundService(ctx, i) else ctx.stopService(i)
                    }
                    Spacer(Modifier.width(16.dp))
                }
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad)) {
            if (!overlay) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp).fillMaxWidth().clickable {
                        ctx.startActivity(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                        )
                    }
                ) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.overlay_banner)) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }
            }
            // tabs: Left | Right | Settings (always in this physical order, also in Arabic)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                TabRow(selectedTabIndex = pager.currentPage) {
                    TABS.forEachIndexed { i, t ->
                        Tab(
                            selected = pager.currentPage == i,
                            onClick = { scope.launch { pager.animateScrollToPage(i) } },
                            text = { Text(stringResource(t), maxLines = 1) }
                        )
                    }
                }
                HorizontalPager(pager, Modifier.weight(1f)) { page ->
                    CompositionLocalProvider(LocalLayoutDirection provides realDir) {
                        if (page < 2) {
                            SidePage(page, onPick = { s, g -> picker = s to g })
                        } else {
                            SettingsPage(
                                root = root, overlay = overlay, refresh = refresh,
                                onRefresh = { refresh++ },
                                onEditor = { editor = true }, onLauncherEditor = { launcherEditor = true },
                                onLang = { langDialog = true }, onIme = { imeTest = true },
                                onAbout = { about = true },
                                onUpdates = { autoFound = null; updateOpen = true }
                            )
                        }
                    }
                }
            }
        }
    }

    picker?.let { (side, g) ->
        ActionDialog(g.label, Prefs.action(side, g), onPick = {
            Prefs.put(Prefs.gkey(side, g), it.name)
            picker = null
        }, onDismiss = { picker = null })
    }
    if (langDialog) LanguageDialog { langDialog = false }
    if (editor) PanelEditorDialog { editor = false }
    if (launcherEditor) {
        PanelEditorDialog(
            titleRes = R.string.launcher_apps, key = Prefs.LAUNCHER_ITEMS, default = "", appsOnly = true
        ) { launcherEditor = false }
    }
    if (imeTest) ImeTestDialog { imeTest = false }
    if (about) AboutDialog { about = false }
    if (updateOpen) UpdateDialog(initial = autoFound) { updateOpen = false; autoFound = null }
}

/** Pill-shaped on/off button next to the app title. */
@Composable
private fun PowerToggle(on: Boolean, onToggle: (Boolean) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val bg by animateColorAsState(if (on) cs.primary else cs.surfaceContainerHighest, label = "powerBg")
    val fg by animateColorAsState(if (on) cs.onPrimary else cs.onSurfaceVariant, label = "powerFg")
    val rot by animateFloatAsState(
        if (on) 0f else -90f, spring(dampingRatio = 0.55f, stiffness = 300f), label = "powerRot"
    )
    Surface(
        onClick = { onToggle(!on) },
        shape = RoundedCornerShape(50),
        color = bg,
        contentColor = fg,
        shadowElevation = if (on) 3.dp else 0.dp,
        modifier = Modifier.height(40.dp)
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                Icons.Outlined.PowerSettingsNew, null,
                Modifier.size(20.dp).graphicsLayer { rotationZ = rot }
            )
            Text(
                stringResource(if (on) R.string.power_on else R.string.power_off),
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

/** One edge (0 = left, 1 = right): its own page with its own gestures. */
@Composable
private fun SidePage(side: Int, onPick: (Int, Gesture) -> Unit) {
    LazyColumn(
        modifier = Modifier.padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 32.dp)
    ) {
        item {
            Card {
                Column(Modifier.padding(vertical = 8.dp)) {
                    PrefSwitch(R.string.edge_enabled, Prefs.sideOn(side), true)
                }
            }
        }
        item {
            Card {
                Column(Modifier.padding(vertical = 8.dp)) {
                    Gesture.entries.forEach { g ->
                        val a = Prefs.action(side, g)
                        ListItem(
                            modifier = Modifier.clickable { onPick(side, g) },
                            leadingContent = { GestureIcon(g, side) },
                            headlineContent = { Text(stringResource(g.label)) },
                            supportingContent = { Text(stringResource(a.label)) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                        )
                    }
                }
            }
        }
    }
}

/** Everything that is not tied to one edge: status, handle, gestures, angles, keyboard, panel, launcher. */
@Composable
private fun SettingsPage(
    root: Boolean?, overlay: Boolean, refresh: Int, onRefresh: () -> Unit,
    onEditor: () -> Unit, onLauncherEditor: () -> Unit, onLang: () -> Unit, onIme: () -> Unit,
    onAbout: () -> Unit, onUpdates: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    // backup: the system file picker lets the user keep the file anywhere
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            val ok = Backup.export(ctx, uri)
            Toast.makeText(ctx, if (ok) R.string.backup_saved else R.string.backup_failed, Toast.LENGTH_SHORT).show()
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val n = Backup.import(ctx, uri)
            Toast.makeText(ctx, if (n >= 0) R.string.backup_restored else R.string.backup_bad_file, Toast.LENGTH_LONG).show()
            if (n >= 0) onRefresh()
        }
    }
    LazyColumn(
        modifier = Modifier.padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 32.dp)
    ) {
        // Status
        item {
            Card {
                Column(Modifier.padding(vertical = 8.dp)) {
                    SectionTitle(R.string.status_title)
                    StatusRow(R.string.root_access, root)
                    StatusRow(R.string.overlay_perm, overlay)
                    if (root == false) {
                        StatusRow(R.string.write_settings_perm, remember(refresh) { Settings.System.canWrite(ctx) })
                        Text(
                            stringResource(R.string.limited_mode_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    }
                    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = {
                            val p = ctx.packageName
                            scope.launch(Dispatchers.IO) {
                                Root.exec(
                                    "appops set $p SYSTEM_ALERT_WINDOW allow; " +
                                        "pm grant $p android.permission.POST_NOTIFICATIONS; " +
                                        "pm grant $p android.permission.READ_PHONE_STATE; " +
                                        "dumpsys deviceidle whitelist +$p"
                                )
                                withContext(Dispatchers.Main) { onRefresh() }
                            }
                        }) { Text(stringResource(R.string.grant_root)) }
                    }
                    if (root == false) {
                        TextButton(
                            onClick = {
                                ctx.startActivity(
                                    Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                                )
                            },
                            modifier = Modifier.padding(horizontal = 8.dp)
                        ) { Text(stringResource(R.string.open_write_settings)) }
                    }
                    if (!overlay) {
                        TextButton(
                            onClick = {
                                ctx.startActivity(
                                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                                )
                            },
                            modifier = Modifier.padding(horizontal = 8.dp)
                        ) { Text(stringResource(R.string.open_overlay_settings)) }
                    }
                }
            }
        }
        // Handle
        item {
            Card {
                Column(Modifier.padding(vertical = 8.dp)) {
                    SectionTitle(R.string.handle_section)
                    PrefSlider(R.string.edge_width, Prefs.WIDTH, 22, 10..48, "dp", preview = true)
                    PrefSlider(R.string.edge_height, Prefs.HEIGHT, 60, 20..100, "%", preview = true)
                    PrefSlider(R.string.edge_offset, Prefs.OFFSET, 0, -40..40, "%", preview = true)
                    PrefSlider(R.string.edge_inset, Prefs.INSET, 0, 0..40, "dp", preview = true)
                    PrefSwitch(R.string.show_handle, Prefs.HANDLE, true)
                }
            }
        }
        // Gestures
        item {
            Card {
                Column(Modifier.padding(vertical = 8.dp)) {
                    SectionTitle(R.string.gestures_section)
                    PrefSlider(R.string.swipe_sens, Prefs.SENS, 56, 24..160, "dp")
                    PrefSlider(R.string.long_swipe_dist, Prefs.LONG_SENS, 150, 80..400, "dp")
                    PrefSwitch(R.string.visual_feedback, Prefs.FEEDBACK, true)
                    PrefSwitch(R.string.back_fallback, Prefs.BACK_FALLBACK, true)
                    PrefSwitch(R.string.haptic, Prefs.HAPTIC, true)
                    PrefSlider(R.string.haptic_strength, Prefs.HAPTIC_STRENGTH, 60, 0..100, "%",
                        onDone = { Haptics.play(ctx) })
                }
            }
        }
        // Angles (left + right together)
        item { AnglesCard() }
        // Keyboard
        item {
            Card {
                Column(Modifier.padding(vertical = 8.dp)) {
                    SectionTitle(R.string.keyboard_section)
                    PrefSwitch(R.string.above_keyboard, Prefs.ABOVE_KEYBOARD, true)
                    PrefSlider(R.string.kb_height, Prefs.KB_HEIGHT, 30, 10..60, "%", preview = true)
                    ListItem(
                        modifier = Modifier.clickable { onIme() },
                        leadingContent = { Icon(Icons.Outlined.Keyboard, null) },
                        headlineContent = { Text(stringResource(R.string.ime_test)) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }
            }
        }
        // Quick panel
        item {
            Card {
                Column(Modifier.padding(vertical = 8.dp)) {
                    SectionTitle(R.string.panel_section)
                    PrefSlider(R.string.panel_scale, Prefs.PANEL_SCALE, 100, 70..130, "%")
                    ListItem(
                        modifier = Modifier.clickable { onEditor() },
                        leadingContent = { Icon(Icons.Outlined.Edit, null) },
                        headlineContent = { Text(stringResource(R.string.customize_panel)) },
                        supportingContent = { Text(stringResource(R.string.customize_desc)) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }
            }
        }
        // App launcher
        item {
            Card {
                Column(Modifier.padding(vertical = 8.dp)) {
                    SectionTitle(R.string.launcher_section)
                    ListItem(
                        modifier = Modifier.clickable { onLauncherEditor() },
                        leadingContent = { Icon(Icons.Outlined.Apps, null) },
                        headlineContent = { Text(stringResource(R.string.launcher_apps)) },
                        supportingContent = { Text(stringResource(R.string.launcher_apps_desc, Prefs.launcherItems().size)) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                    PrefSlider(R.string.launcher_rows, Prefs.LAUNCHER_ROWS, 3, 1..6, "")
                    PrefSlider(R.string.launcher_cols, Prefs.LAUNCHER_COLS, 4, 2..6, "")
                    ListItem(
                        modifier = Modifier.clickable { Actions.run(ctx, Action.LAUNCHER, 0) },
                        leadingContent = { Icon(Icons.Outlined.PlayArrow, null) },
                        headlineContent = { Text(stringResource(R.string.launcher_try)) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }
            }
        }
        // Backup
        item {
            Card {
                Column(Modifier.padding(vertical = 8.dp)) {
                    SectionTitle(R.string.backup_section)
                    ListItem(
                        modifier = Modifier.clickable { exportLauncher.launch(Backup.suggestedName()) },
                        leadingContent = { Icon(Icons.Outlined.Save, null) },
                        headlineContent = { Text(stringResource(R.string.backup_export)) },
                        supportingContent = { Text(stringResource(R.string.backup_export_desc)) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                    ListItem(
                        modifier = Modifier.clickable { importLauncher.launch(arrayOf("*/*")) },
                        leadingContent = { Icon(Icons.Outlined.FolderOpen, null) },
                        headlineContent = { Text(stringResource(R.string.backup_import)) },
                        supportingContent = { Text(stringResource(R.string.backup_import_desc)) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }
            }
        }
        // Updates
        item {
            val (verName, verCode) = remember { Updater.installedVersion(ctx) }
            Card {
                Column(Modifier.padding(vertical = 8.dp)) {
                    SectionTitle(R.string.update_section)
                    ListItem(
                        modifier = Modifier.clickable { onUpdates() },
                        leadingContent = { Icon(painterResource(R.drawable.ic_sync), null) },
                        headlineContent = { Text(stringResource(R.string.update_check)) },
                        supportingContent = { Text(stringResource(R.string.update_installed, verName, verCode)) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                    PrefSwitch(R.string.update_auto, Prefs.UPDATE_AUTO, false)
                }
            }
        }
        // General
        item {
            Card {
                Column(Modifier.padding(vertical = 8.dp)) {
                    SectionTitle(R.string.general_section)
                    ListItem(
                        modifier = Modifier.clickable { onLang() },
                        leadingContent = { Icon(Icons.Outlined.Language, null) },
                        headlineContent = { Text(stringResource(R.string.language)) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                    ListItem(
                        modifier = Modifier.clickable { onAbout() },
                        leadingContent = { Icon(Icons.Outlined.History, null) },
                        headlineContent = { Text(stringResource(R.string.about_changes)) },
                        supportingContent = { Text(stringResource(R.string.about_desc)) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                ListItem(
                    leadingContent = { Icon(Icons.Outlined.Info, null) },
                    headlineContent = { Text(stringResource(R.string.tip_back)) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
            }
        }
        item {
            val ver = remember {
                try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (_: Exception) { "" }
            }
            Text(
                stringResource(R.string.version_label, ver),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
        // credits at the very bottom of the settings
        item { DeveloperFooter(Modifier.padding(top = 4.dp, bottom = 8.dp)) }
    }
}

@Composable
internal fun SectionTitle(@StringRes t: Int) {
    Text(
        stringResource(t),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

@Composable
private fun StatusRow(@StringRes label: Int, ok: Boolean?) {
    ListItem(
        leadingContent = {
            Icon(
                if (ok == true) Icons.Outlined.CheckCircle else Icons.Outlined.Cancel, null,
                tint = if (ok == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
            )
        },
        headlineContent = { Text(stringResource(label)) },
        supportingContent = {
            Text(
                stringResource(
                    when (ok) {
                        null -> R.string.checking
                        true -> R.string.granted
                        false -> R.string.not_granted
                    }
                )
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
private fun PrefSwitch(@StringRes label: Int, key: String, def: Boolean) {
    ListItem(
        headlineContent = { Text(stringResource(label)) },
        trailingContent = { Switch(checked = Prefs.bool(key, def), onCheckedChange = { Prefs.put(key, it) }) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
private fun PrefSlider(
    @StringRes label: Int, key: String, def: Int, range: IntRange, unit: String, preview: Boolean = false,
    onDone: (() -> Unit)? = null
) {
    val ctx = LocalContext.current
    var v by remember(key) { mutableFloatStateOf(Prefs.int(key, def).toFloat()) }
    // never leave a half-dragged preview value behind (e.g. the screen is closed or rotated mid-drag)
    DisposableEffect(key) { onDispose { Prefs.clearLive(key) } }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row {
            Text(stringResource(label), Modifier.weight(1f))
            Text("${v.roundToInt()}$unit", color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = v,
            onValueChange = {
                v = it
                if (preview) {
                    // only the preview windows follow the finger: nothing is saved while dragging
                    Prefs.setLive(key, it.roundToInt())
                    EdgePreview.show(ctx, key == Prefs.KB_HEIGHT)
                }
            },
            onValueChangeFinished = {
                Prefs.put(key, v.roundToInt()) // saved once, when the finger lifts
                Prefs.clearLive(key)
                if (preview) EdgePreview.hideLater()
                onDone?.invoke()
            },
            valueRange = range.first.toFloat()..range.last.toFloat()
        )
    }
}

@Composable
private fun ActionDialog(@StringRes title: Int, current: Action, onPick: (Action) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.choose_action) + " — " + stringResource(title)) },
        text = {
            // "None" first, then the actions in titled groups
            val rows = remember { buildList<Any> { add(Action.NONE); Actions.GROUPS.forEach { (t, l) -> add(t); addAll(l) } } }
            LazyColumn(Modifier.heightIn(max = 460.dp)) {
                items(rows, key = { if (it is Action) it.name else "h$it" }) { row ->
                    if (row is Int) {
                        Text(
                            stringResource(row),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 14.dp, bottom = 2.dp)
                        )
                    } else if (row is Action) {
                        val a = row
                        Row(
                            Modifier.fillMaxWidth().clickable { onPick(a) }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = a == current, onClick = null)
                            Spacer(Modifier.width(12.dp))
                            Icon(painterResource(a.icon), null)
                            Spacer(Modifier.width(12.dp))
                            Text(stringResource(a.label))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun LanguageDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val lm = remember { ctx.getSystemService(LocaleManager::class.java) }
    val cur = lm.applicationLocales.toLanguageTags()
    val options = listOf("" to R.string.lang_system, "en" to R.string.lang_en, "ar" to R.string.lang_ar)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.language)) },
        text = {
            Column {
                options.forEach { (tag, label) ->
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            lm.applicationLocales = LocaleList.forLanguageTags(tag)
                            onDismiss()
                        }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = cur == tag, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(label))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun ImeTestDialog(onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    // just a field to try the keyboard: it opens right away
    LaunchedEffect(Unit) { delay(250); try { focus.requestFocus() } catch (_: Exception) {} }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ime_test)) },
        text = {
            OutlinedTextField(
                value = text, onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth().focusRequester(focus)
            )
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) } }
    )
}
