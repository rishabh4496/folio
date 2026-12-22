package com.folio.core.backup

import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext

/** Summary and transaction progress for a Kotatsu archive restore. */
data class KotatsuRestoreSession(
    val summary: KotatsuImportSummary,
    val progress: Flow<RestoreProgress>,
)

/** Parses an archive and delegates persistence to the atomic Room-backed store. */
class FolioBackupRestorer(
    private val mapper: BackupProtoMapper,
    private val store: RoomBackupStore,
    private val kotatsuCodec: KotatsuBackupCodec = KotatsuBackupCodec(),
) {
    /** The returned flow is cold; it consumes and closes [input] when collected. */
    fun restoreTachibk(input: InputStream, kind: BackupWireKind): Flow<RestoreProgress> = flow {
        val backup = withContext(Dispatchers.IO) {
            input.use { mapper.read(it, kind) }
        }
        emitAll(store.restore(backup))
    }

    /** Parses Kotatsu ZIP/JSON, exposes its import summary, then returns the Room progress flow. */
    suspend fun restoreKotatsu(
        input: InputStream,
        sourceIdResolver: (String) -> Long? = { null },
    ): KotatsuRestoreSession {
        val imported = withContext(Dispatchers.IO) {
            input.use { kotatsuCodec.read(it, sourceIdResolver) }
        }
        return KotatsuRestoreSession(imported.summary, store.restore(imported.backup))
    }
}
