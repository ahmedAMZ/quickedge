package com.quickedge

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Favorite-apps grid shown inside the same overlay window as the quick panel
 * (the window itself animates exactly like the quick panel; the icons do not animate). Rows and columns are user settings;
 * if there are more apps than cells the grid scrolls vertically.
 */
@Composable
fun LauncherContent(side: Int, panelWidthDp: Float, close: () -> Unit) {
    val ctx = LocalContext.current
    val cols = Prefs.int(Prefs.LAUNCHER_COLS, 4).coerceIn(2, 6)
    val rows = Prefs.int(Prefs.LAUNCHER_ROWS, 3).coerceIn(1, 6)
    val items = remember {
        Prefs.launcherItems().filter { Apps.label(ctx, it.removePrefix("app:")) != null }
    }
    val tile = minOf(64f, (panelWidthDp - 40f) / cols)
    val gap = 12f
    val maxH = (rows * tile + (rows - 1) * gap).dp

    if (items.isEmpty()) {
        Text(
            stringResource(R.string.launcher_empty),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(24.dp)
        )
        return
    }

    Column(
        Modifier
            .padding(20.dp)
            .heightIn(max = maxH)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(gap.dp)
    ) {
        items.chunked(cols).forEachIndexed { r, row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                row.forEachIndexed { c, id ->
                    LauncherTile(id, tile.dp) {
                        onItemClick(ctx, id, side, close) {}
                    }
                }
                repeat(cols - row.size) { Spacer(Modifier.width(tile.dp)) }
            }
        }
    }
}

@Composable
private fun LauncherTile(id: String, size: Dp, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val label = itemLabel(id)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(percent = 30),
        color = cs.surfaceContainerHighest,
        modifier = Modifier.size(size).semantics { contentDescription = label }
    ) {
        Box(contentAlignment = Alignment.Center) {
            ItemIcon(id, Modifier.size(size * 0.66f), tint = cs.onSurfaceVariant)
        }
    }
}
