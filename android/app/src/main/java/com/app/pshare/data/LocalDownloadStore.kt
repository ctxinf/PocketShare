package com.app.pshare.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

data class DownloadedFileEntry(
    val id: String,
    val shareKey: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val downloadedAt: Long,
    val expiresAt: Long, // 0L means permanent (never auto-expires)
    val file: File
) {
    val isPermanent: Boolean get() = expiresAt <= 0L
}

/**
 * Manages files downloaded into app-private isolated internal storage (`filesDir/isolated_downloads`).
 * Automatically purges expired entries according to each item's `expiresAt` timestamp.
 */
class LocalDownloadStore(context: Context) {
    private val rootDir = File(context.applicationContext.filesDir, "isolated_downloads").apply {
        mkdirs()
    }
    private val indexFile = File(rootDir, "index.json")

    @Synchronized
    fun listActive(): List<DownloadedFileEntry> {
        purgeExpired()
        return readEntries()
            .filter { it.file.exists() }
            .sortedByDescending { it.downloadedAt }
    }

    @Synchronized
    fun saveFromTempFile(
        sourceFile: File,
        shareKey: String,
        fileName: String,
        mimeType: String,
        expiresAt: Long
    ): DownloadedFileEntry {
        purgeExpired()
        val nowSec = System.currentTimeMillis() / 1000L
        val safeExpiresAt = if (expiresAt > nowSec) expiresAt else nowSec + 3600L

        // Replace existing entry for the same shareKey + fileName if present
        val existing = readEntries().toMutableList()
        val oldMatches = existing.filter { it.shareKey == shareKey && it.fileName == fileName }
        oldMatches.forEach { entry ->
            entry.file.parentFile?.takeIf { it != rootDir }?.deleteRecursively()
            existing.remove(entry)
        }

        val id = UUID.randomUUID().toString().replace("-", "").take(12)
        val entryDir = File(rootDir, id).apply { mkdirs() }
        val targetFile = File(entryDir, fileName)
        FileInputStream(sourceFile).use { input ->
            FileOutputStream(targetFile).use { out ->
                input.copyTo(out)
            }
        }
        // Clean up temporary cache file if it's separate
        if (sourceFile.absolutePath != targetFile.absolutePath) {
            sourceFile.delete()
        }

        val entry = DownloadedFileEntry(
            id = id,
            shareKey = shareKey,
            fileName = fileName,
            mimeType = mimeType,
            sizeBytes = targetFile.length(),
            downloadedAt = nowSec,
            expiresAt = safeExpiresAt,
            file = targetFile
        )
        existing.add(0, entry)
        writeEntries(existing)
        return entry
    }

    @Synchronized
    fun delete(id: String) {
        val entries = readEntries().toMutableList()
        val target = entries.firstOrNull { it.id == id }
        if (target != null) {
            target.file.parentFile?.takeIf { it != rootDir }?.deleteRecursively()
            entries.remove(target)
            writeEntries(entries)
        }
    }

    @Synchronized
    fun renew(id: String, newExpiresAt: Long): DownloadedFileEntry? {
        val entries = readEntries().toMutableList()
        val idx = entries.indexOfFirst { it.id == id }
        if (idx < 0) return null
        val updated = entries[idx].copy(expiresAt = newExpiresAt)
        entries[idx] = updated
        writeEntries(entries)
        return updated
    }

    @Synchronized
    fun purgeExpired(): Int {
        val nowSec = System.currentTimeMillis() / 1000L
        val entries = readEntries()
        val active = mutableListOf<DownloadedFileEntry>()
        var removed = 0
        for (entry in entries) {
            val expired = !entry.isPermanent && entry.expiresAt <= nowSec
            if (expired || !entry.file.exists()) {
                entry.file.parentFile?.takeIf { it != rootDir }?.deleteRecursively()
                removed++
            } else {
                active += entry
            }
        }
        if (removed > 0) {
            writeEntries(active)
        }
        return removed
    }

    private fun readEntries(): List<DownloadedFileEntry> {
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(indexFile.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val id = o.getString("id")
                    val fileName = o.getString("file_name")
                    val file = File(File(rootDir, id), fileName)
                    add(
                        DownloadedFileEntry(
                            id = id,
                            shareKey = o.getString("share_key"),
                            fileName = fileName,
                            mimeType = o.optString("mime_type", "application/octet-stream"),
                            sizeBytes = o.optLong("size_bytes", if (file.exists()) file.length() else 0L),
                            downloadedAt = o.optLong("downloaded_at", 0L),
                            expiresAt = o.optLong("expires_at", 0L),
                            file = file
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeEntries(entries: List<DownloadedFileEntry>) {
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("share_key", e.shareKey)
                    put("file_name", e.fileName)
                    put("mime_type", e.mimeType)
                    put("size_bytes", e.sizeBytes)
                    put("downloaded_at", e.downloadedAt)
                    put("expires_at", e.expiresAt)
                }
            )
        }
        indexFile.writeText(arr.toString())
    }
}
