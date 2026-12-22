package com.folio.app

import android.app.Application
import com.folio.source.bridge.FolioExtensionRuntime
import com.folio.source.bridge.ExtensionRepoRefreshCoordinator
import com.folio.core.backup.AutoBackupScheduler
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import okhttp3.OkHttpClient

@HiltAndroidApp
class FolioApplication : Application() {
    @Inject lateinit var okHttpClient: OkHttpClient
    @Inject lateinit var extensionRepoRefreshCoordinator: ExtensionRepoRefreshCoordinator

    override fun onCreate() {
        super.onCreate()
        FolioExtensionRuntime.initialize(okHttpClient)
        extensionRepoRefreshCoordinator.start()
        AutoBackupScheduler.schedule(this)
    }
}
