package com.folio.core.backup

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.folio.core.storage.FolioStorageManager
import com.hippo.unifile.UniFile
import dagger.hilt.android.EntryPointAccessors
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

/** Creates one validated archive from the saved SAF tree without copying it to a File path. */
class BackupCreateWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val target = runCatching {
            inputData.getString(KEY_TARGET_PROFILE)
                ?.let(ExportTargetProfile::valueOf)
                ?: ExportTargetProfile.FOLIO_UNIVERSAL
        }.getOrNull() ?: return Result.failure()
        if (target == ExportTargetProfile.KOTATSU_ZIP) return Result.failure()
        val retentionCount = inputData.getInt(KEY_RETENTION_COUNT, DEFAULT_RETENTION_COUNT)
            .coerceAtLeast(MIN_RETENTION_COUNT)

        return try {
            val root = FolioStorageManager(applicationContext).currentLayout()?.root
                ?: return Result.failure()
            val destination = root.childDirectory(FOLIO_DIRECTORY_NAME).childDirectory(AUTO_BACKUP_DIRECTORY_NAME)
            val backupServices = EntryPointAccessors.fromApplication(
                applicationContext,
                BackupWorkerEntryPoint::class.java,
            )
            val creator = FolioBackupCreator(BackupProtoMapperImpl())
            val file = creator.create(
                backup = backupServices.roomBackupStore().snapshot(backupServices.backupSourceCatalog()),
                target = target,
                directory = destination,
                onProgress = { progress ->
                    setProgress(
                        Data.Builder()
                            .putInt(KEY_WRITTEN_MESSAGES, progress.writtenMessages)
                            .putInt(KEY_ESTIMATED_MESSAGES, progress.estimatedMessages)
                            .build(),
                    )
                },
            )
            val validation = BackupFileValidator.validate(file)
            if (!validation.valid) throw IOException(validation.error)
            BackupRetention.prune(destination, retentionCount)
            Result.success(
                Data.Builder()
                    .putString(KEY_OUTPUT_URI, file.uri.toString())
                    .putInt(KEY_WRITTEN_MESSAGES, validation.rootMessageCount)
                    .build(),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: SecurityException) {
            Result.failure()
        } catch (_: IOException) {
            Result.retry()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private fun UniFile.childDirectory(name: String): UniFile {
        val current = findFile(name)
        if (current != null) {
            require(current.isDirectory) { "Backup destination entry is not a directory" }
            return current
        }
        return requireNotNull(createDirectory(name)) { "Unable to create backup directory" }
    }

    companion object {
        const val KEY_TARGET_PROFILE = "target_profile"
        const val KEY_RETENTION_COUNT = "retention_count"
        const val KEY_WRITTEN_MESSAGES = "written_messages"
        const val KEY_ESTIMATED_MESSAGES = "estimated_messages"
        const val KEY_OUTPUT_URI = "output_uri"

        private const val DEFAULT_RETENTION_COUNT = 10
        private const val MIN_RETENTION_COUNT = 1
        private const val FOLIO_DIRECTORY_NAME = "Folio"
        private const val AUTO_BACKUP_DIRECTORY_NAME = "autobackup"
        private const val BACKUP_FILE_PREFIX = "app.folio_"
        private const val BACKUP_FILE_SUFFIX = ".tachibk"
    }
}

internal object BackupRetention {
    fun prune(directory: UniFile, retentionCount: Int) {
        require(retentionCount >= 1) { "Backup retention must keep at least one archive" }
        val archives = directory.listFiles().orEmpty()
            .filter { file ->
                val name = file.name.orEmpty()
                file.isFile && name.startsWith(BACKUP_FILE_PREFIX) && name.endsWith(BACKUP_FILE_SUFFIX)
            }
            .sortedWith(compareByDescending<UniFile> { it.lastModified() }.thenBy { it.name.orEmpty() })
        archives.drop(retentionCount).forEach { oldBackup ->
            check(oldBackup.delete()) { "Unable to remove an expired backup" }
        }
    }

    private const val BACKUP_FILE_PREFIX = "app.folio_"
    private const val BACKUP_FILE_SUFFIX = ".tachibk"
}

/** Enqueues a unique offline periodic backup after the user has granted SAF tree access. */
object AutoBackupScheduler {
    const val UNIQUE_WORK_NAME = "folio_periodic_backup"

    fun schedule(
        context: Context,
        target: ExportTargetProfile = ExportTargetProfile.FOLIO_UNIVERSAL,
        intervalHours: Long = DEFAULT_INTERVAL_HOURS,
        retentionCount: Int = DEFAULT_RETENTION_COUNT,
    ) {
        require(intervalHours >= MIN_INTERVAL_HOURS) { "Backup interval must be at least one hour" }
        require(retentionCount >= 1) { "Backup retention must keep at least one archive" }
        require(target != ExportTargetProfile.KOTATSU_ZIP) { "Kotatsu backups use the Kotatsu ZIP codec" }
        val request = PeriodicWorkRequestBuilder<BackupCreateWorker>(intervalHours, TimeUnit.HOURS)
            .setInputData(
                Data.Builder()
                    .putString(BackupCreateWorker.KEY_TARGET_PROFILE, target.name)
                    .putInt(BackupCreateWorker.KEY_RETENTION_COUNT, retentionCount)
                    .build(),
            )
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniquePeriodicWork(UNIQUE_WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
    }

    private const val MIN_INTERVAL_HOURS = 1L
    private const val DEFAULT_INTERVAL_HOURS = 24L
    private const val DEFAULT_RETENTION_COUNT = 10
}
