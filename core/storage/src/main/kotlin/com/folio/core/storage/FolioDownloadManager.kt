package com.folio.core.storage

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.hippo.unifile.UniFile
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject

enum class FolioDownloadStatus { QUEUED, DOWNLOADING, PAUSED, COMPLETED, FAILED }

data class FolioDownloadRequest(
    val id: String = UUID.randomUUID().toString(),
    val sourceId: Long,
    val sourceName: String,
    val seriesTitle: String,
    val fileName: String,
    /** A stable, non-secret source-local identifier. Credentials and full URLs are rejected. */
    val contentKey: String,
    val wifiOnly: Boolean = true,
)

/** Opaque keys understood by the source bridge; they contain only database IDs, never URLs or credentials. */
object DownloadContentKey {
    fun manga(mediaId: Long, chapterId: Long): String = "m:$mediaId:$chapterId"
    fun anime(mediaId: Long, episodeId: Long): String = "a:$mediaId:$episodeId"
}

data class FolioDownloadRecord(
    val id: String,
    val sourceId: Long,
    val sourceName: String,
    val seriesTitle: String,
    val fileName: String,
    val contentKey: String,
    val wifiOnly: Boolean,
    val status: FolioDownloadStatus,
    val bytesDownloaded: Long = 0,
    val totalBytes: Long = -1,
    val etag: String? = null,
    val error: String? = null,
) {
    companion object
}

data class DownloadPayload(
    val statusCode: Int,
    val body: InputStream,
    val etag: String? = null,
    /** Total response size, including any previously downloaded range. */
    val totalBytes: Long = -1,
)

fun interface DownloadPayloadResolver {
    /** Resolve credentials at run time; never put tokens in [FolioDownloadRequest]. */
    suspend fun open(contentKey: String, offsetBytes: Long, etag: String?): DownloadPayload
}

/** Source modules register by numeric source ID; WorkManager stores only the opaque job ID. */
object DownloadResolverRegistry {
    private val resolvers = ConcurrentHashMap<Long, DownloadPayloadResolver>()

    fun register(sourceId: Long, resolver: DownloadPayloadResolver) {
        resolvers[sourceId] = resolver
    }

    fun unregister(sourceId: Long) {
        resolvers.remove(sourceId)
    }

    internal fun resolver(sourceId: Long): DownloadPayloadResolver? = resolvers[sourceId]
}

/** User-facing queue API. SAF files are always opened through UniFile. */
class FolioDownloadManager(context: Context) {
    private val appContext = context.applicationContext
    private val store = FolioDownloadStore(appContext)

    fun enqueue(request: FolioDownloadRequest): FolioDownloadRecord {
        validate(request)
        val record = request.toRecord(FolioDownloadStatus.QUEUED)
        store.put(record)
        schedule(record, ExistingWorkPolicy.KEEP)
        return record
    }

    fun pause(id: String) {
        val record = store.get(id) ?: return
        store.put(record.copy(status = FolioDownloadStatus.PAUSED, error = null))
        WorkManager.getInstance(appContext).cancelUniqueWork(workName(id))
    }

    fun resume(id: String) {
        val record = store.get(id) ?: return
        if (record.status == FolioDownloadStatus.COMPLETED) return
        val queued = record.copy(status = FolioDownloadStatus.QUEUED, error = null)
        store.put(queued)
        schedule(queued, ExistingWorkPolicy.REPLACE)
    }

    fun remove(id: String, deleteDownloadedFile: Boolean = false): Boolean {
        WorkManager.getInstance(appContext).cancelUniqueWork(workName(id))
        val record = store.get(id) ?: return false
        if (deleteDownloadedFile) {
            val layout = FolioStorageManager(appContext).currentLayout()
                ?: throw IOException("Choose a Folio storage folder before deleting downloads.")
            layout.downloads.findDownloadDirectory(record.sourceName, record.seriesTitle)?.let { directory ->
                listOfNotNull(directory.findFile(record.fileName), directory.findFile(partName(record.fileName)))
                    .forEach { file -> if (!file.delete()) throw IOException("Unable to remove a downloaded file from SAF storage.") }
            }
        }
        store.remove(id)
        return true
    }

    fun jobs(): List<FolioDownloadRecord> = store.all().sortedBy(FolioDownloadRecord::id)

    /** Completed UniFile handles are a simple hook for LocalSourceScanner reindexing. */
    fun completedFiles(): List<UniFile> {
        val downloads = FolioStorageManager(appContext).currentLayout()?.downloads ?: return emptyList()
        return store.all().filter { it.status == FolioDownloadStatus.COMPLETED }.mapNotNull { record ->
            downloads.findDownloadDirectory(record.sourceName, record.seriesTitle)?.findFile(record.fileName)
                ?.takeIf(UniFile::isFile)
        }
    }

    private fun schedule(record: FolioDownloadRecord, policy: ExistingWorkPolicy) {
        val request = OneTimeWorkRequestBuilder<FolioDownloadWorker>()
            .setInputData(Data.Builder().putString(FolioDownloadWorker.KEY_JOB_ID, record.id).build())
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(if (record.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                    .build(),
            )
            .build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(workName(record.id), policy, request)
    }

    private fun validate(request: FolioDownloadRequest) {
        require(request.id.matches(Regex("[A-Za-z0-9_-]{1,128}"))) { "Invalid download job ID." }
        require(request.sourceId != 0L) { "A download must name its source." }
        require(request.contentKey.isNotBlank() && request.contentKey.length <= 512) {
            "A download requires an opaque source-local item ID."
        }
        require(!request.contentKey.contains("://") && !request.contentKey.contains("token=", ignoreCase = true)) {
            "Store a source-local item ID; credentials and URLs are resolved when the download runs."
        }
        safeSegment(request.sourceName)
        safeSegment(request.seriesTitle)
        safeSegment(request.fileName)
    }

    private fun workName(id: String) = "folio-download-$id"

    companion object {
        internal fun partName(fileName: String) = "$fileName.part"
    }
}

/** Fair per-source serialization with at most five source queues holding permits at once. */
internal class SourceDownloadGate(private val maxActiveSources: Int = 5) {
    private val sourceLocks = ConcurrentHashMap<Long, Mutex>()
    private val activeSourcePermits = Semaphore(maxActiveSources)

    init {
        require(maxActiveSources > 0)
    }

    suspend fun <T> run(sourceId: Long, action: suspend () -> T): T =
        sourceLocks.computeIfAbsent(sourceId) { Mutex() }.withLock {
            activeSourcePermits.withPermit { action() }
        }
}

internal object FolioDownloadGates {
    val sources = SourceDownloadGate()
}

class FolioDownloadWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    private val store = FolioDownloadStore(applicationContext)

    override suspend fun doWork(): Result {
        val id = inputData.getString(KEY_JOB_ID) ?: return Result.failure()
        val record = store.get(id) ?: return Result.failure()
        if (record.status == FolioDownloadStatus.PAUSED || record.status == FolioDownloadStatus.COMPLETED) return Result.success()

        val layout = FolioStorageManager(applicationContext).currentLayout()
            ?: return fail(record, "Choose a Folio storage folder before downloading.")
        val resolver = DownloadResolverRegistry.resolver(record.sourceId) ?: run {
            store.put(record.copy(status = FolioDownloadStatus.QUEUED, error = "Source is not ready yet."))
            return Result.retry()
        }
        if (record.wifiOnly && !isWifiConnected()) {
            store.put(record.copy(status = FolioDownloadStatus.QUEUED))
            return Result.retry()
        }

        return try {
            setForeground(foregroundInfo())
            FolioDownloadGates.sources.run(record.sourceId) {
                download(record, layout.downloads, resolver)
            }
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            val latest = store.get(id)
            if (latest != null && latest.status != FolioDownloadStatus.PAUSED) {
                if (runAttemptCount >= MAX_RETRY_ATTEMPTS) {
                    fail(latest, "Download failed after repeated retries.")
                } else {
                    store.put(latest.copy(status = FolioDownloadStatus.QUEUED, error = "Download request failed; retrying."))
                    Result.retry()
                }
            } else {
                Result.retry()
            }
        } catch (_: NonRetryableDownloadException) {
            store.get(id)?.let { fail(it, "Source rejected the download request.") } ?: Result.failure()
        } catch (_: Exception) {
            store.get(id)?.let { fail(it, "Download failed. Retry from the queue.") } ?: Result.failure()
        }
    }

    private suspend fun download(
        original: FolioDownloadRecord,
        downloadsRoot: UniFile,
        resolver: DownloadPayloadResolver,
    ) = withContext(Dispatchers.IO) {
        val record = store.get(original.id) ?: return@withContext
        if (record.status == FolioDownloadStatus.PAUSED) return@withContext
        val directory = downloadsRoot.downloadDirectory(record.sourceName, record.seriesTitle)
        val destination = directory.findFile(record.fileName)
        val part = directory.findFile(FolioDownloadManager.partName(record.fileName))
        if (destination?.isFile == true && part == null) {
            store.put(record.copy(status = FolioDownloadStatus.COMPLETED, bytesDownloaded = destination.length()))
            return@withContext
        }
        val partial = part ?: requireNotNull(directory.createFile(FolioDownloadManager.partName(record.fileName))) {
            "Unable to create a partial download file."
        }
        val offset = if (partial.isFile) partial.length().coerceAtLeast(0) else 0
        val response = resolver.open(record.contentKey, offset, record.etag)
        response.body.use { body ->
            if (response.statusCode in NON_RETRYABLE_STATUS_CODES) {
                throw NonRetryableDownloadException("Source returned HTTP ${response.statusCode}.")
            }
            if (response.statusCode !in 200..299) throw IOException("Source returned HTTP ${response.statusCode}.")
            if (response.statusCode == 206 && offset == 0L) throw IOException("Source returned a range without a resume offset.")
            val etagMismatch = offset > 0L &&
                response.statusCode == 206 &&
                record.etag != null &&
                response.etag != null &&
                record.etag != response.etag
            if (etagMismatch) throw IOException("Remote file changed while resuming download.")
            val append = shouldAppendRange(offset, response.statusCode)
            partial.openOutputStream(append).use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var copied = if (append) offset else 0L
                var lastPersistedBytes = copied
                var lastPersistedAtMs = System.currentTimeMillis()
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val now = System.currentTimeMillis()
                    if (copied - lastPersistedBytes >= PROGRESS_PERSIST_STEP_BYTES ||
                        now - lastPersistedAtMs >= PROGRESS_PERSIST_INTERVAL_MS
                    ) {
                        if (!store.updateProgress(record.id, copied, response.totalBytes, response.etag)) {
                            throw CancellationException("Download paused or removed.")
                        }
                        lastPersistedBytes = copied
                        lastPersistedAtMs = now
                    } else {
                        val current = store.get(record.id)
                        if (current == null || current.status == FolioDownloadStatus.PAUSED) {
                            throw CancellationException("Download paused or removed.")
                        }
                    }
                    val count = body.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    copied += count
                }
                if (!store.updateProgress(record.id, copied, response.totalBytes, response.etag)) {
                    throw CancellationException("Download paused or removed.")
                }
            }
        }
        val latest = store.get(record.id) ?: return@withContext
        if (latest.status == FolioDownloadStatus.PAUSED) return@withContext
        val completed = directory.findFile(record.fileName)
        if (completed != null) throw IOException("A file with this download name already exists.")
        if (!partial.renameTo(record.fileName)) throw IOException("Unable to finish the downloaded file in SAF storage.")
        val file = directory.findFile(record.fileName) ?: throw IOException("Completed download could not be reopened.")
        store.put(latest.copy(status = FolioDownloadStatus.COMPLETED, bytesDownloaded = file.length(), error = null))
    }

    private fun isWifiConnected(): Boolean {
        val manager = applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    private fun foregroundInfo(): ForegroundInfo {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        manager.createNotificationChannel(
            android.app.NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                "Folio downloads",
                android.app.NotificationManager.IMPORTANCE_LOW,
            ),
        )
        val notification = NotificationCompat.Builder(applicationContext, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Folio downloads")
            .setContentText("Downloading chapters and episodes")
            .setOngoing(true)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun fail(record: FolioDownloadRecord, message: String): Result {
        store.put(record.copy(status = FolioDownloadStatus.FAILED, error = message))
        return Result.failure()
    }

    companion object {
        const val KEY_JOB_ID = "job_id"
        private const val NOTIFICATION_CHANNEL_ID = "folio_downloads"
        private const val NOTIFICATION_ID = 0xF0110
        private const val PROGRESS_PERSIST_STEP_BYTES = 256L * 1024L
        private const val PROGRESS_PERSIST_INTERVAL_MS = 500L
        private const val MAX_RETRY_ATTEMPTS = 5
        private val NON_RETRYABLE_STATUS_CODES = setOf(400, 401, 403, 404, 405, 410, 414, 451)
    }
}

private class NonRetryableDownloadException(message: String) : Exception(message)

internal fun shouldAppendRange(offsetBytes: Long, responseCode: Int): Boolean = offsetBytes > 0 && responseCode == 206

private class FolioDownloadStore(context: Context) {
    private val preferences = context.getSharedPreferences("folio_download_queue", Context.MODE_PRIVATE)

    fun put(record: FolioDownloadRecord) = synchronized(LOCK) {
        preferences.edit().putString(PREFIX + record.id, record.toJson().toString()).apply()
    }

    fun get(id: String): FolioDownloadRecord? = synchronized(LOCK) {
        preferences.getString(PREFIX + id, null)?.let { runCatching { FolioDownloadRecord.fromJson(JSONObject(it)) }.getOrNull() }
    }

    fun remove(id: String) = synchronized(LOCK) {
        preferences.edit().remove(PREFIX + id).apply()
    }

    fun all(): List<FolioDownloadRecord> = synchronized(LOCK) {
        preferences.all.entries
            .asSequence()
            .filter { it.key.startsWith(PREFIX) }
            .mapNotNull { (it.value as? String)?.let { value -> runCatching { FolioDownloadRecord.fromJson(JSONObject(value)) }.getOrNull() } }
            .toList()
    }

    fun updateProgress(id: String, bytes: Long, totalBytes: Long, etag: String?): Boolean = synchronized(LOCK) {
        val current = get(id) ?: return@synchronized false
        if (current.status == FolioDownloadStatus.PAUSED) return@synchronized false
        put(
            current.copy(
                status = FolioDownloadStatus.DOWNLOADING,
                bytesDownloaded = bytes,
                totalBytes = totalBytes,
                etag = etag,
                error = null,
            ),
        )
        true
    }

    companion object {
        private const val PREFIX = "job."
        private val LOCK = Any()
    }
}

private fun FolioDownloadRequest.toRecord(status: FolioDownloadStatus) = FolioDownloadRecord(
    id = id,
    sourceId = sourceId,
    sourceName = safeSegment(sourceName),
    seriesTitle = safeSegment(seriesTitle),
    fileName = safeSegment(fileName),
    contentKey = contentKey,
    wifiOnly = wifiOnly,
    status = status,
)

private fun FolioDownloadRecord.toJson() = JSONObject()
    .put("id", id)
    .put("sourceId", sourceId)
    .put("sourceName", sourceName)
    .put("seriesTitle", seriesTitle)
    .put("fileName", fileName)
    .put("contentKey", contentKey)
    .put("wifiOnly", wifiOnly)
    .put("status", status.name)
    .put("bytesDownloaded", bytesDownloaded)
    .put("totalBytes", totalBytes)
    .put("etag", etag)
    .put("error", error)

private fun FolioDownloadRecord.Companion.fromJson(json: JSONObject) = FolioDownloadRecord(
    id = json.getString("id"),
    sourceId = json.getLong("sourceId"),
    sourceName = json.getString("sourceName"),
    seriesTitle = json.getString("seriesTitle"),
    fileName = json.getString("fileName"),
    contentKey = json.getString("contentKey"),
    wifiOnly = json.optBoolean("wifiOnly", true),
    status = FolioDownloadStatus.valueOf(json.getString("status")),
    bytesDownloaded = json.optLong("bytesDownloaded"),
    totalBytes = json.optLong("totalBytes", -1),
    etag = json.optString("etag").takeIf(String::isNotEmpty),
    error = json.optString("error").takeIf(String::isNotEmpty),
)

private fun safeSegment(value: String): String {
    val safe = value.trim().replace(Regex("[\\u0000-\\u001f/\\\\:*?\"<>|]"), "_").trim('.', ' ')
    require(safe.isNotBlank() && safe != "." && safe != "..") { "Invalid download path segment." }
    return safe.take(180)
}

private fun UniFile.downloadDirectory(sourceName: String, seriesTitle: String): UniFile =
    directory(safeSegment(sourceName)).directory(safeSegment(seriesTitle))

private fun UniFile.findDownloadDirectory(sourceName: String, seriesTitle: String): UniFile? =
    findFile(safeSegment(sourceName))?.takeIf(UniFile::isDirectory)
        ?.findFile(safeSegment(seriesTitle))?.takeIf(UniFile::isDirectory)
