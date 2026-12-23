package com.folio.feature.settings

import com.folio.core.domain.model.TrackingRecord

/** Merges tracker snapshots without allowing a stale remote snapshot to reduce local progress. */
object TrackingProgressReconciler {
    fun merge(local: TrackingRecord, remote: TrackingRecord): TrackingRecord {
        require(local.syncId == remote.syncId && local.libraryId == remote.libraryId && local.mediaId == remote.mediaId) {
            "Tracker records must refer to the same library item and service."
        }

        val localProgress = local.lastProgress.takeIf(Float::isFinite)?.coerceAtLeast(0f) ?: 0f
        val remoteProgress = remote.lastProgress.takeIf(Float::isFinite)?.coerceAtLeast(0f) ?: 0f
        val localScore = local.score.takeIf { it.isFinite() && it > 0f }
        val remoteScore = remote.score.takeIf { it.isFinite() && it > 0f }
        val totalUnits = maxOf(local.totalUnits.coerceAtLeast(0), remote.totalUnits.coerceAtLeast(0))

        return local.copy(
            trackingUrl = local.trackingUrl.ifBlank { remote.trackingUrl },
            title = local.title.ifBlank { remote.title },
            lastProgress = maxOf(localProgress, remoteProgress),
            totalUnits = totalUnits,
            score = localScore ?: remoteScore ?: 0f,
            status = local.status.takeIf { it > 0 } ?: remote.status.coerceAtLeast(0),
            startedDate = local.startedDate.takeIf { it > 0 } ?: remote.startedDate.coerceAtLeast(0),
            finishedDate = local.finishedDate.takeIf { it > 0 } ?: remote.finishedDate.coerceAtLeast(0),
        )
    }
}
