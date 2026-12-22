package com.folio.core.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import com.hippo.unifile.UniFile

data class StorageLayout(
    val root: UniFile,
    val local: UniFile,
    val downloads: UniFile,
    val autoBackup: UniFile,
)

class FolioStorageManager(private val context: Context) {
    private val preferences = context.getSharedPreferences("folio_storage", Context.MODE_PRIVATE)

    fun createTreePickerIntent(): Intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
        Intent.FLAG_GRANT_READ_URI_PERMISSION or
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION,
    )

    fun selectionWarning(uri: Uri): String? {
        val documentId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull().orEmpty()
        val path = documentId.substringAfter(':', documentId).trim('/')
        val restricted = path.isBlank() || path.equals("Documents", ignoreCase = true) ||
            path.equals("Download", ignoreCase = true) || path.equals("Downloads", ignoreCase = true)
        return if (restricted) {
            "Choose a folder you control. Android restricts app access to system Documents and Downloads roots."
        } else {
            null
        }
    }

    fun acceptTree(uri: Uri, resultFlags: Int): StorageLayout {
        val permissionFlags = resultFlags and
            (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        require(permissionFlags == (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)) {
            "The selected folder did not grant both read and write access."
        }
        context.contentResolver.takePersistableUriPermission(uri, permissionFlags)

        val root = requireNotNull(UniFile.fromUri(context, uri)) { "Unable to open the selected storage folder." }
        require(root.isDirectory) { "The selected storage location is not a folder." }
        val local = root.directory("local")
        val downloads = root.directory("downloads")
        val autoBackup = root.directory("autobackup")
        local.emptyFile(".nomedia")
        downloads.emptyFile(".nomedia")
        preferences.edit().putString(KEY_TREE_URI, uri.toString()).apply()
        return StorageLayout(root, local, downloads, autoBackup)
    }

    fun currentLayout(): StorageLayout? {
        val uri = preferences.getString(KEY_TREE_URI, null)?.let(Uri::parse) ?: return null
        return runCatching {
            val root = UniFile.fromUri(context, uri)?.takeIf(UniFile::isDirectory) ?: return null
            StorageLayout(root, root.directory("local"), root.directory("downloads"), root.directory("autobackup"))
        }.getOrNull()
    }

    private companion object {
        const val KEY_TREE_URI = "tree_uri"
    }
}

internal fun UniFile.directory(name: String): UniFile {
    val directory = findFile(name) ?: createDirectory(name)
    require(directory != null && directory.isDirectory) { "Unable to create directory: $name" }
    return directory
}

internal fun UniFile.emptyFile(name: String) {
    val file = findFile(name) ?: createFile(name)
    require(file != null && file.isFile) { "Unable to create file: $name" }
    file.openOutputStream().use { }
}
