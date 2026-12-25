package com.quickedge

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Change log shown in "About & changes". To add a release: put its notes in res/values/changelog.xml
 * and res/values-ar/changelog.xml as a string-array, then add one line at the TOP of this list.
 */
object Changelog {
    val versions: List<Pair<String, Int>> = listOf(
        "1.37" to R.array.cl_1_37,
        "1.36" to R.array.cl_1_36,
        "1.35" to R.array.cl_1_35,
        "1.34" to R.array.cl_1_34,
        "1.33" to R.array.cl_1_33,
        "1.32" to R.array.cl_1_32,
        "1.31" to R.array.cl_1_31,
        "1.30" to R.array.cl_1_30,
        "1.29" to R.array.cl_1_29,
        "1.28" to R.array.cl_1_28,
        "1.27" to R.array.cl_1_27,
        "1.24" to R.array.cl_1_24,
        "1.23" to R.array.cl_1_23,
        "1.20" to R.array.cl_1_20,
        "1.19" to R.array.cl_1_19,
        "1.18" to R.array.cl_1_18,
        "1.17" to R.array.cl_1_17,
        "1.16" to R.array.cl_1_16,
        "1.15" to R.array.cl_1_15,
        "1.14" to R.array.cl_1_14,
        "1.13" to R.array.cl_1_13
    )
}

/** Credit lines: who made the app. Used under the Settings page and in the About screen. */
@Composable
fun DeveloperFooter(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            stringResource(R.string.designed_by),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Text(
            stringResource(R.string.developer_name),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center
        )
        Text(
            stringResource(R.string.made_in_egypt),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

@Composable
fun AboutDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val ver = remember {
        try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (_: Exception) { "" }
    }
    val (barTop, barBottom) = rememberBarInsets()
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(Modifier.fillMaxSize(), color = cs.surface) {
            Column(Modifier.padding(top = barTop, bottom = barBottom)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.about_changes),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) }
                }
                LazyColumn(
                    modifier = Modifier.weight(1f).padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)
                ) {
                    item {
                        Card(
                            shape = RoundedCornerShape(28.dp),
                            colors = CardDefaults.cardColors(containerColor = cs.secondaryContainer)
                        ) {
                            Column(
                                Modifier.fillMaxWidth().padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
                                Text(
                                    stringResource(R.string.version_label, ver),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = cs.onSecondaryContainer
                                )
                                DeveloperFooter(Modifier.padding(top = 12.dp))
                            }
                        }
                    }
                    item {
                        Text(
                            stringResource(R.string.changes_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = cs.primary,
                            modifier = Modifier.padding(start = 4.dp, top = 8.dp)
                        )
                    }
                    items(Changelog.versions, key = { it.first }) { (v, arr) ->
                        Card {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    stringResource(R.string.version_short, v),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                stringArrayResource(arr).forEach { line ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("•", color = cs.primary)
                                        Text(line, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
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
