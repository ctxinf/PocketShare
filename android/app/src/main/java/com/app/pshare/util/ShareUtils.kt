package com.app.pshare.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.app.pshare.ShareReceiverActivity
import com.app.pshare.data.PickedFile
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.ln
import kotlin.math.pow

object ShareUtils {

    fun copyToClipboard(context: Context, label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    fun readFromClipboard(context: Context): String? {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        return clip.getItemAt(0).coerceToText(context)?.toString()
    }

    private fun excludedSelfComponents(context: Context): Array<ComponentName> =
        arrayOf(ComponentName(context, ShareReceiverActivity::class.java))

    fun shareTextToAnyApp(context: Context, text: String, chooserTitle: String = "分享文本") {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
            putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, excludedSelfComponents(context))
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun shareFileToAnyApp(
        context: Context,
        file: File,
        mimeType: String,
        chooserTitle: String = "分享文件"
    ) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val resolvedMime = mimeType.ifBlank { "*/*" }
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = resolvedMime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, file.name)
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
            putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, excludedSelfComponents(context))
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun openFileWithApp(context: Context, file: File, mimeType: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val resolvedMime = mimeType.ifBlank { "*/*" }
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, resolvedMime)
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(viewIntent, "打开方式").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }

    fun saveFileToDownloads(
        context: Context,
        sourceFile: File,
        fileName: String,
        mimeType: String
    ): String {
        val resolvedMime = mimeType.ifBlank { "application/octet-stream" }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, resolvedMime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("无法创建下载文件")
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(out)
                }
            }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            "Downloads/$fileName"
        } else {
            @Suppress("DEPRECATION")
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            dir.mkdirs()
            val target = File(dir, fileName)
            FileInputStream(sourceFile).use { input ->
                FileOutputStream(target).use { out ->
                    input.copyTo(out)
                }
            }
            target.absolutePath
        }
    }

    fun resolvePickedFile(context: Context, uri: Uri, fallbackMime: String? = null): PickedFile {
        var name = "shared_file"
        var size = -1L

        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0) {
                        val n = cursor.getString(nameIdx)
                        if (!n.isNullOrBlank()) name = n
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        size = cursor.getLong(sizeIdx)
                    }
                }
            }
        }

        if (name == "shared_file") {
            uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }?.let {
                name = it
            }
        }

        val mime = context.contentResolver.getType(uri)
            ?: fallbackMime
            ?: guessMimeFromName(name)

        if (!name.contains('.') && mime != "application/octet-stream" && mime != "*/*") {
            val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
            if (!ext.isNullOrBlank()) {
                name = "$name.$ext"
            }
        }

        return PickedFile(uri = uri, name = name, sizeBytes = size, mimeType = mime)
    }

    private fun guessMimeFromName(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext.isBlank()) return "application/octet-stream"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 0) return "未知大小"
        if (bytes < 1024) return "$bytes B"
        val exp = (ln(bytes.toDouble()) / ln(1024.0)).toInt().coerceAtMost(4)
        val pre = "KMGT"[exp - 1]
        return String.format("%.1f %sB", bytes / 1024.0.pow(exp.toDouble()), pre)
    }

    fun formatRemaining(expiresAtEpochSec: Long): String {
        val nowSec = System.currentTimeMillis() / 1000L
        val diff = expiresAtEpochSec - nowSec
        if (diff <= 0) return "已过期"
        val hours = diff / 3600
        val mins = (diff % 3600) / 60
        return when {
            hours >= 24 -> "${hours / 24}天 ${hours % 24}小时后过期"
            hours > 0 -> "${hours}小时 ${mins}分钟后过期"
            mins > 0 -> "${mins}分钟后过期"
            else -> "${diff}秒后过期"
        }
    }

    fun formatTimestamp(epochSec: Long): String {
        if (epochSec <= 0L) return "-"
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault())
        return sdf.format(java.util.Date(epochSec * 1000L))
    }

    fun validateCustomFileName(name: String): String? {
        if (name.isEmpty()) return null
        if (name == "." || name == ".." || name.contains('/') || name.contains('\\') || name.contains('\u0000')) {
            return "文件名不能包含路径分隔符"
        }
        if (name.any { it == '\r' || it == '\n' || it == '"' }) {
            return "文件名不能包含引号或换行符"
        }
        return null
    }
}
