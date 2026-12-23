package com.folio.app

import android.app.Application
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.folio.source.bridge.FolioExtensionRuntime
import com.folio.source.bridge.ExtensionRepoRefreshCoordinator
import com.folio.source.bridge.UnifiedSourceManager
import com.folio.core.backup.AutoBackupScheduler
import androidx.media3.cast.Cast
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import okhttp3.OkHttpClient

@HiltAndroidApp
@OptIn(UnstableApi::class)
class FolioApplication : Application() {
    @Inject lateinit var okHttpClient: OkHttpClient
    @Inject lateinit var extensionRepoRefreshCoordinator: ExtensionRepoRefreshCoordinator
    @Inject lateinit var unifiedSourceManager: UnifiedSourceManager

    override fun onCreate() {
        super.onCreate()
        runCatching { Cast.getSingletonInstance(this).initialize() }
        FolioExtensionRuntime.initialize(okHttpClient)
        unifiedSourceManager.initializeDownloadResolvers()
        extensionRepoRefreshCoordinator.start()
        AutoBackupScheduler.schedule(this)
    }
}
