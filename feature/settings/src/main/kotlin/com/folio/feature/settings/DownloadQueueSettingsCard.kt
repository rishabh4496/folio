package com.folio.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.folio.core.storage.FolioDownloadManager
import com.folio.core.storage.FolioDownloadRecord
import com.folio.core.storage.FolioDownloadStatus
import kotlinx.coroutines.delay

@Composable
internal fun DownloadQueueSettingsCard() {
    val context = LocalContext.current
    val manager = remember(context) { FolioDownloadManager(context) }
    var jobs by remember { mutableStateOf(manager.jobs()) }
    var pendingRemoval by remember { mutableStateOf<FolioDownloadRecord?>(null) }
    var deleteDownloadedFile by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    LaunchedEffect(manager) {
        while (true) {
            jobs = manager.jobs()
            delay(2_000)
        }
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Downloads", style = MaterialTheme.typography.titleLarge)
            if (jobs.isEmpty()) {
                Text("The download queue is empty.")
            } else {
                jobs.forEach { job ->
                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("${job.seriesTitle} · ${job.fileName}", style = MaterialTheme.typography.titleSmall)
                        Text("${job.sourceName} · ${job.status.label()} · ${job.bytesDownloaded.humanBytes()}")
                        if (job.totalBytes > 0) Text("of ${job.totalBytes.humanBytes()}")
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            if (job.status == FolioDownloadStatus.PAUSED || job.status == FolioDownloadStatus.FAILED) {
                                TextButton(onClick = { manager.resume(job.id); jobs = manager.jobs() }) { Text("Resume") }
                            } else if (job.status == FolioDownloadStatus.QUEUED || job.status == FolioDownloadStatus.DOWNLOADING) {
                                TextButton(onClick = { manager.pause(job.id); jobs = manager.jobs() }) { Text("Pause") }
                            }
                            TextButton(onClick = {
                                deleteDownloadedFile = false
                                pendingRemoval = job
                            }) { Text("Remove") }
                        }
                    }
                }
            }
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        }
    }

    pendingRemoval?.let { job ->
        AlertDialog(
            onDismissRequest = { pendingRemoval = null },
            title = { Text("Remove download?") },
            text = {
                Column {
                    Text("Remove ${job.fileName} from the download queue?")
                    if (job.status == FolioDownloadStatus.COMPLETED) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = deleteDownloadedFile, onCheckedChange = { deleteDownloadedFile = it })
                            Text("Also delete the downloaded file")
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    runCatching { manager.remove(job.id, deleteDownloadedFile) }
                        .onSuccess { error = "" }
                        .onFailure { error = it.message ?: "Unable to remove this download." }
                    jobs = manager.jobs()
                    pendingRemoval = null
                }) { Text(if (deleteDownloadedFile) "Delete file and remove" else "Remove from queue") }
            },
            dismissButton = { OutlinedButton(onClick = { pendingRemoval = null }) { Text("Cancel") } },
        )
    }
}

private fun FolioDownloadStatus.label(): String = name.lowercase().replaceFirstChar(Char::uppercase)

private fun Long.humanBytes(): String = when {
    this < 1_000 -> "$this B"
    this < 1_000_000 -> "${this / 1_000} kB"
    this < 1_000_000_000 -> "${this / 1_000_000} MB"
    else -> "${this / 1_000_000_000} GB"
}
