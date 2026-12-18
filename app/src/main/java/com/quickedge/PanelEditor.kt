package com.quickedge

import androidx.compose.foundation.Image
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Collections

/** Panel item ids: an Action name (e.g. "WIFI") or "app:<package>". */
@Composable
fun itemLabel(id: String): String {
    val ctx = LocalContext.current
    return if (id.startsWith("app:")) {
        remember(id) { Apps.label(ctx, id.removePrefix("app:")) ?: id.removePrefix("app:") }
    } else {
        stringResource(Action.from(id).label)
    }
}

@Composable
fun ItemIcon(id: String, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current, active: Boolean = true) {
    if (id.startsWith("app:")) {
        val ctx = LocalContext.current
        val bmp = remember(id) { Apps.icon(ctx, id.removePrefix("app:")) }
        if (bmp != null) Image(bitmap = bmp, contentDescription = null, modifier = modifier)
    } else {
        val a = Action.from(id)
        Icon(painterResource(if (!active && a.iconOff != 0) a.iconOff else a.icon), null, modifier, tint)
    }
}

@Composable
fun PanelEditorDialog(
    titleRes: Int = R.string.customize_panel,
    key: String = Prefs.PANEL_ITEMS,
    default: String = Prefs.DEFAULT_PANEL,
    appsOnly: Boolean = false,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    // local copy of the list: reordering happens here and is written to the settings when a drag ends
    val list = remember { mutableStateListOf<String>().also { it.addAll(Prefs.items(key, default, appsOnly)) } }
    fun save() = Prefs.setItems(key, list.toList())
    val listState = rememberLazyListState()
    var dragKey by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var adding by remember { mutableStateOf(false) }

    val (barTop, barBottom) = rememberBarInsets()
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(Modifier.fillMaxSize(), color = cs.surface) {
            // the dialog window draws behind the status/navigation bars: pad by the real bar sizes
            Column(Modifier.padding(top = barTop, bottom = barBottom)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(titleRes),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = {
                        Prefs.put(key, default)
                        list.clear()
                        list.addAll(Prefs.items(key, default, appsOnly))
                    }) { Text(stringResource(R.string.reset_default)) }
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) }
                }
                LazyColumn(Modifier.weight(1f), state = listState) {
                    items(list, key = { it }) { id ->
                        val dragging = dragKey == id
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .then(if (dragging) Modifier else Modifier.animateItem())
                                .zIndex(if (dragging) 1f else 0f)
                                .graphicsLayer { translationY = if (dragging) dragOffset else 0f }
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                .background(
                                    if (dragging) cs.surfaceContainerHighest else Color.Transparent,
                                    RoundedCornerShape(16.dp)
                                )
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // drag handle: press and drag to move the item
                            Icon(
                                Icons.Outlined.DragHandle,
                                contentDescription = null,
                                tint = cs.onSurfaceVariant,
                                modifier = Modifier
                                    .size(44.dp)
                                    .padding(10.dp)
                                    .pointerInput(id) {
                                        detectDragGestures(
                                            onDragStart = { dragKey = id; dragOffset = 0f },
                                            onDragEnd = { dragKey = null; dragOffset = 0f; save() },
                                            onDragCancel = { dragKey = null; dragOffset = 0f; save() }
                                        ) { change, amount ->
                                            change.consume()
                                            dragOffset += amount.y
                                            val infos = listState.layoutInfo.visibleItemsInfo
                                            val cur = infos.firstOrNull { it.key == id } ?: return@detectDragGestures
                                            val center = cur.offset + cur.size / 2f + dragOffset
                                            val target = infos.firstOrNull {
                                                it.key != id && center >= it.offset && center <= it.offset + it.size
                                            }
                                            if (target != null) {
                                                val from = list.indexOf(id)
                                                val to = list.indexOf(target.key as String)
                                                if (from >= 0 && to >= 0) {
                                                    list.add(to, list.removeAt(from))
                                                    // keep the item under the finger after it changed place
                                                    dragOffset += (cur.offset - target.offset)
                                                }
                                            }
                                        }
                                    }
                            )
                            Spacer(Modifier.width(4.dp))
                            ItemIcon(id, Modifier.size(28.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(itemLabel(id), Modifier.weight(1f), maxLines = 1)
                            IconButton(onClick = { list.remove(id); save() }) {
                                Icon(Icons.Outlined.Close, stringResource(R.string.remove))
                            }
                        }
                    }
                }
                Button(
                    onClick = { adding = true },
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)
                ) {
                    Icon(Icons.Outlined.Add, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.add))
                }
            }
        }
    }
    if (adding) {
        AddItemDialog(
            existing = list.toList(), appsOnly = appsOnly,
            onAdd = { list.add(it); save() },
            onDismiss = { adding = false }
        )
    }
}

@Composable
private fun AddItemDialog(existing: List<String>, appsOnly: Boolean, onAdd: (String) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(if (appsOnly) 1 else 0) }
    var q by remember { mutableStateOf("") }
    val apps by produceState<List<AppEntry>>(emptyList()) {
        value = withContext(Dispatchers.IO) { Apps.list(ctx) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add)) },
        text = {
            Column {
                if (!appsOnly) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = tab == 0, onClick = { tab = 0 },
                        label = { Text(stringResource(R.string.tab_actions)) })
                    FilterChip(selected = tab == 1, onClick = { tab = 1 },
                        label = { Text(stringResource(R.string.tab_apps)) })
                }
                if (tab == 1) {
                    OutlinedTextField(
                        value = q, onValueChange = { q = it }, singleLine = true,
                        label = { Text(stringResource(R.string.search)) },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                }
                // rows: a Int is a group title, a String is an item id
                val rows: List<Any> = if (tab == 0) {
                    buildList {
                        val sl = Actions.PANEL_ONLY.filter { it.name !in existing }
                        if (sl.isNotEmpty()) { add(R.string.g_sliders); sl.forEach { add(it.name) } }
                        Actions.GROUPS.forEach { (title, list) ->
                            val ok = list.filter {
                                it != Action.QUICK_PANEL && it != Action.LAUNCHER && it.name !in existing
                            }
                            if (ok.isNotEmpty()) { add(title); ok.forEach { add(it.name) } }
                        }
                    }
                } else {
                    apps.filter { it.label.contains(q, ignoreCase = true) && "app:${it.pkg}" !in existing }
                        .map { "app:${it.pkg}" }
                }
                LazyColumn(Modifier.heightIn(max = 360.dp).padding(top = 8.dp)) {
                    items(rows, key = { it.toString() }) { row ->
                        if (row is Int) {
                            Text(
                                stringResource(row),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 12.dp, bottom = 2.dp)
                            )
                        } else if (row is String) {
                            Row(
                                Modifier.fillMaxWidth().clickable { onAdd(row) }.padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ItemIcon(row, Modifier.size(28.dp))
                                Spacer(Modifier.width(12.dp))
                                Text(itemLabel(row), maxLines = 1)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) } }
    )
}

/** Status-bar and navigation-bar heights of the activity (dialogs do not receive them reliably). */
@Composable
fun rememberBarInsets(): Pair<Dp, Dp> {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    var c: Context? = ctx
    while (c is ContextWrapper && c !is Activity) c = c.baseContext
    val decor = (c as? Activity)?.window?.decorView
    val bars = decor?.let { ViewCompat.getRootWindowInsets(it) }
        ?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
    return with(density) { (bars?.top ?: 0).toDp() to (bars?.bottom ?: 0).toDp() }
}
