package com.quickedge

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private sealed interface Ui {
    data object Checking : Ui
    data class Latest(val r: Updater.Release?) : Ui
    data class Newer(val r: Updater.Release) : Ui
    data class Downloading(val r: Updater.Release, val progress: Float) : Ui
    data class Ready(val r: Updater.Release, val file: File, val needsPermission: Boolean) : Ui
    data object Installing : Ui
    data class Failed(val message: Int, val detail: String?, val r: Updater.Release?) : Ui
}

private fun Updater.Check?.toUi(): Ui? = when (this) {
    null -> null
    is Updater.Check.Newer -> Ui.Newer(release)
    is Updater.Check.Latest -> Ui.Latest(release)
    is Updater.Check.Error -> Ui.Failed(
        when (reason) {
            Updater.Reason.NO_REPO -> R.string.update_no_repo
            Updater.Reason.NOT_FOUND -> R.string.update_not_found
            Updater.Reason.NETWORK -> R.string.update_error
        }, null, null
    )
}

/** Check for updates / download / install, as one dialog that moves through its states. */
@Composable
fun UpdateDialog(initial: Updater.Check? = null, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var ui by remember { mutableStateOf(initial.toUi() ?: Ui.Checking) }
    var job by remember { mutableStateOf<Job?>(null) }
    val (installedName, installedCode) = remember { Updater.installedVersion(ctx) }

    fun check() {
        ui = Ui.Checking
        job = scope.launch { ui = Updater.check(ctx).toUi() ?: Ui.Checking }
    }

    fun install(r: Updater.Release, f: File) {
        ui = Ui.Installing
        job = scope.launch {
            val res = withContext(Dispatchers.IO) { Updater.install(ctx, f) }
            ui = when {
                res.ok -> Ui.Installing
                res.needsPermission -> Ui.Ready(r, f, true)
                else -> Ui.Failed(R.string.update_install_failed, res.message, r)
            }
        }
    }

    fun download(r: Updater.Release) {
        ui = Ui.Downloading(r, 0f)
        job = scope.launch {
            try {
                val f = Updater.download(ctx, r) { p -> ui = Ui.Downloading(r, p) }
                install(r, f)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ui = Ui.Failed(R.string.update_download_failed, e.message, r)
            }
        }
    }

    LaunchedEffect(Unit) { if (ui is Ui.Checking) ui = Updater.check(ctx).toUi() ?: Ui.Checking }

    val state = ui
    AlertDialog(
        onDismissRequest = { job?.cancel(); onDismiss() },
        title = {
            Text(
                stringResource(
                    when (state) {
                        is Ui.Newer, is Ui.Downloading, is Ui.Ready, Ui.Installing -> R.string.update_available
                        else -> R.string.update_check
                    }
                )
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (state) {
                    Ui.Checking -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                        Text(stringResource(R.string.update_checking))
                    }
                    is Ui.Latest -> {
                        Text(stringResource(R.string.update_latest))
                        Text(
                            stringResource(R.string.update_installed, installedName, installedCode),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    is Ui.Newer -> ReleaseInfo(state.r, installedName, installedCode)
                    is Ui.Downloading -> {
                        ReleaseInfo(state.r, installedName, installedCode)
                        LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
                        Text(stringResource(R.string.update_downloading, (state.progress * 100).toInt()))
                    }
                    is Ui.Ready -> {
                        ReleaseInfo(state.r, installedName, installedCode)
                        Text(
                            stringResource(if (state.needsPermission) R.string.update_allow_unknown else R.string.update_ready),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Ui.Installing -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                        Text(stringResource(R.string.update_installing))
                    }
                    is Ui.Failed -> {
                        Text(stringResource(state.message))
                        if (!state.detail.isNullOrBlank()) {
                            Text(
                                state.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (state) {
                is Ui.Newer -> TextButton(
                    onClick = { if (state.r.apkUrl != null) download(state.r) else uri.openUri(state.r.pageUrl) }
                ) { Text(stringResource(R.string.update_download_install)) }
                is Ui.Ready -> TextButton(onClick = { install(state.r, state.file) }) {
                    Text(stringResource(R.string.update_install_now))
                }
                is Ui.Failed -> TextButton(onClick = {
                    val r = state.r
                    if (r != null) download(r) else check()
                }) { Text(stringResource(R.string.update_retry)) }
                is Ui.Latest -> TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) }
                else -> {}
            }
        },
        dismissButton = {
            when (state) {
                is Ui.Newer -> Row {
                    if (state.r.pageUrl.isNotBlank()) {
                        TextButton(onClick = { uri.openUri(state.r.pageUrl) }) {
                            Text(stringResource(R.string.update_release_page))
                        }
                    }
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.update_later)) }
                }
                is Ui.Downloading -> TextButton(onClick = { job?.cancel(); onDismiss() }) {
                    Text(stringResource(R.string.update_cancel))
                }
                Ui.Installing, Ui.Checking -> {}
                else -> TextButton(onClick = onDismiss) { Text(stringResource(R.string.update_later)) }
            }
        }
    )
}

@Composable
private fun ReleaseInfo(r: Updater.Release, installedName: String, installedCode: Long) {
    val sizeMb = if (r.apkSize > 0) String.format(Locale.US, "%.1f MB", r.apkSize / 1048576.0) else null
    Text(r.title, style = MaterialTheme.typography.titleMedium)
    val details = buildList {
        r.code?.let { add(stringResource(R.string.update_build, it)) }
        sizeMb?.let { add(it) }
    }.joinToString("  ·  ")
    if (details.isNotEmpty()) {
        Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Text(
        stringResource(R.string.update_installed, installedName, installedCode),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    if (r.notes.isNotBlank()) {
        Column(Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState())) {
            Text(r.notes.take(1200), style = MaterialTheme.typography.bodySmall)
        }
    }
}
