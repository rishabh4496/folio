package com.folio.core.backup

/** Supplies the currently known source descriptors to backup snapshots without persisting a catalog in Room. */
interface BackupSourceCatalog {
    fun mangaSources(): List<BackupSource>
    fun animeSources(): List<BackupSource>
}
