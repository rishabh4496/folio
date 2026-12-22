package com.folio.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import com.folio.core.domain.model.ExtensionRepo
import com.folio.core.domain.repository.ExtensionRepoRepository
import com.folio.core.designsystem.theme.FolioTheme
import com.folio.core.designsystem.theme.FolioThemePreset
import com.folio.source.bridge.ExtensionRepoLinkParser
import com.folio.source.bridge.PendingRepoLink
import dagger.hilt.android.AndroidEntryPoint
import java.security.MessageDigest
import javax.inject.Inject
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var repositories: ExtensionRepoRepository

    private var pendingRepo by mutableStateOf<PendingRepoLink?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingRepo = ExtensionRepoLinkParser.parse(intent?.data)
        enableEdgeToEdge()
        setContent {
            FolioTheme(preset = FolioThemePreset.OBSIDIAN_OLED) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    FolioNavigation(activity = this@MainActivity)
                }
                pendingRepo?.let { repo ->
                    AlertDialog(
                        onDismissRequest = { pendingRepo = null },
                        title = { Text("Add extension repository?") },
                        text = { Text("Add ${repo.url.toUri().host ?: repo.url} to Folio?") },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    lifecycleScope.launch { repositories.save(repo.toExtensionRepo()) }
                                    pendingRepo = null
                                },
                            ) {
                                Text("Add")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { pendingRepo = null }) { Text("Cancel") }
                        },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingRepo = ExtensionRepoLinkParser.parse(intent.data)
    }

    private fun PendingRepoLink.toExtensionRepo(): ExtensionRepo = ExtensionRepo(
        id = MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).take(8)
            .fold(0L) { result, byte -> (result shl 8) or (byte.toLong() and 0xff) },
        url = url,
        name = url.toUri().host ?: url,
        type = type,
    )
}
