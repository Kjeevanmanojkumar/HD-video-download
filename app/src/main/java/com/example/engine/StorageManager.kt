package com.example.engine

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import androidx.documentfile.provider.DocumentFile
import com.example.model.OutputFormat
import com.example.security.SecurityUtils
import java.io.File
import java.io.FileInputStream

data class StorageStatus(
    val displayLabel: String,
    val freeBytes: Long,
    val totalBytes: Long,
    val isWritable: Boolean,
    val errorReason: String? = null,
)

class StorageManager(private val context: Context) {

    fun getStagingDir(): File {
        val dir = File(context.filesDir, "staging")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getDefaultDownloadsDir(): File {
        val ext = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        val dir = ext ?: File(context.filesDir, "downloads")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getTempPartFile(taskId: Long, suffix: String = "part"): File {
        return File(getStagingDir(), "task_${taskId}.$suffix")
    }

    fun cleanupTaskTempFiles(taskId: Long) {
        getStagingDir().listFiles()?.filter { it.name.startsWith("task_${taskId}_") || it.name.startsWith("task_${taskId}.") }
            ?.forEach { runCatching { it.delete() } }
    }

    fun clearCacheBytes(): Long {
        var cleared = 0L
        context.cacheDir.walkBottomUp().forEach { f ->
            if (f.isFile) {
                val len = f.length()
                if (f.delete()) cleared += len
            }
        }
        return cleared
    }

    fun checkDestinationStatus(folderUriString: String?): StorageStatus {
        if (!folderUriString.isNullOrBlank()) {
            val uri = Uri.parse(folderUriString)
            val docDir = runCatching { DocumentFile.fromTreeUri(context, uri) }.getOrNull()
            if (docDir == null || !docDir.exists() || !docDir.isDirectory) {
                return StorageStatus(
                    displayLabel = "Unavailable Folder",
                    freeBytes = 0L,
                    totalBytes = 0L,
                    isWritable = false,
                    errorReason = "Selected destination folder is unavailable or disconnected.",
                )
            }
            if (!docDir.canWrite()) {
                return StorageStatus(
                    displayLabel = docDir.name ?: "Protected Folder",
                    freeBytes = 0L,
                    totalBytes = 0L,
                    isWritable = false,
                    errorReason = "Write permission denied on selected destination folder.",
                )
            }
            val internalStat = runCatching { StatFs(getDefaultDownloadsDir().absolutePath) }.getOrNull()
            return StorageStatus(
                displayLabel = docDir.name ?: "Custom Folder",
                freeBytes = internalStat?.availableBytes ?: 0L,
                totalBytes = internalStat?.totalBytes ?: 0L,
                isWritable = true,
            )
        }

        val defaultDir = getDefaultDownloadsDir()
        val stat = runCatching { StatFs(defaultDir.absolutePath) }.getOrNull()
        val writable = defaultDir.exists() && defaultDir.canWrite()
        return StorageStatus(
            displayLabel = "App Downloads",
            freeBytes = stat?.availableBytes ?: 0L,
            totalBytes = stat?.totalBytes ?: 0L,
            isWritable = writable,
            errorReason = if (writable) null else "App download directory is not writable.",
        )
    }

    fun hasEnoughSpace(folderUriString: String?, requiredBytes: Long): Boolean {
        if (requiredBytes <= 0L) return true
        val status = checkDestinationStatus(folderUriString)
        if (!status.isWritable) return false
        if (status.freeBytes <= 0L) return true
        // Keep a 25 MB safety margin
        return status.freeBytes >= (requiredBytes + 25L * 1024L * 1024L)
    }

    fun commitFinalFile(
        stagedFile: File,
        desiredTitle: String,
        format: OutputFormat,
        folderUriString: String?,
    ): Result<String> = runCatching {
        val cleanBase = SecurityUtils.sanitizeFilename(desiredTitle, format.ext)
            .substringBeforeLast('.')
        val targetName = "$cleanBase.${format.ext}"

        if (!folderUriString.isNullOrBlank()) {
            val treeUri = Uri.parse(folderUriString)
            val treeDir = DocumentFile.fromTreeUri(context, treeUri)
                ?: error("Destination folder is unavailable.")
            if (!treeDir.canWrite()) error("Permission denied for selected folder.")

            val uniqueName = generateUniqueDocName(treeDir, cleanBase, format.ext)
            val docFile = treeDir.createFile(format.mimeType, uniqueName)
                ?: error("Failed creating file in selected destination folder.")
            context.contentResolver.openOutputStream(docFile.uri)?.use { out ->
                FileInputStream(stagedFile).use { input ->
                    input.copyTo(out, bufferSize = 64 * 1024)
                }
            } ?: error("Unable to open destination output stream.")
            stagedFile.delete()
            return@runCatching docFile.uri.toString()
        }

        val destDir = getDefaultDownloadsDir()
        val destFile = generateUniqueLocalFile(destDir, cleanBase, format.ext)
        FileInputStream(stagedFile).use { input ->
            destFile.outputStream().use { out ->
                input.copyTo(out, bufferSize = 64 * 1024)
            }
        }
        stagedFile.delete()
        destFile.absolutePath
    }

    private fun generateUniqueLocalFile(dir: File, baseName: String, ext: String): File {
        var candidate = SecurityUtils.resolveSafeChildFile(dir, "$baseName.$ext")
        var idx = 1
        while (candidate.exists()) {
            candidate = SecurityUtils.resolveSafeChildFile(dir, "$baseName ($idx).$ext")
            idx++
        }
        return candidate
    }

    private fun generateUniqueDocName(dir: DocumentFile, baseName: String, ext: String): String {
        var candidate = "$baseName.$ext"
        var idx = 1
        while (dir.findFile(candidate) != null) {
            candidate = "$baseName ($idx).$ext"
            idx++
        }
        return candidate
    }
}
