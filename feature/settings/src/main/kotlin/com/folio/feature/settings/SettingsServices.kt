package com.folio.feature.settings

import com.folio.core.backup.RoomBackupStore
import com.folio.core.backup.WebDavBackupSync
import com.folio.core.domain.repository.ExtensionRepoRepository
import com.folio.core.domain.repository.ReadingStatisticsRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface SettingsServices {
    fun extensionRepos(): ExtensionRepoRepository
    fun readingStatisticsRepository(): ReadingStatisticsRepository
    fun roomBackupStore(): RoomBackupStore
    fun webDavBackupSync(): WebDavBackupSync
}
