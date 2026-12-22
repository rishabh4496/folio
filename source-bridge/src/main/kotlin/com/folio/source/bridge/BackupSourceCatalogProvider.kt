package com.folio.source.bridge

import com.folio.core.backup.BackupSource
import com.folio.core.backup.BackupSourceCatalog
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UnifiedManagerBackupSourceCatalog @Inject constructor(
    private val sourceManager: UnifiedSourceManager,
) : BackupSourceCatalog {
    override fun mangaSources(): List<BackupSource> = sourceManager.mangaSources(includeAdult = true)
        .map { source -> BackupSource(source.descriptor.id, source.descriptor.name, source.descriptor.language) }
        .distinctBy(BackupSource::id)

    override fun animeSources(): List<BackupSource> = sourceManager.animeSources()
        .map { source -> BackupSource(source.descriptor.id, source.descriptor.name, source.descriptor.language) }
        .distinctBy(BackupSource::id)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class BackupSourceCatalogModule {
    @Binds abstract fun bindBackupSourceCatalog(impl: UnifiedManagerBackupSourceCatalog): BackupSourceCatalog
}
