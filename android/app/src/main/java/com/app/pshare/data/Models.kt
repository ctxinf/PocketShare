package com.app.pshare.data

import android.net.Uri
import java.io.File

data class ShareItem(
    val shareKey: String,
    val kind: String, // "text" or "file"
    val rawFileName: String?,
    val createdAt: Long,
    val expiresAt: Long
) {
    val isFile: Boolean get() = kind == "file"
}

sealed class FetchedShare {
    abstract val shareKey: String

    data class Text(
        override val shareKey: String,
        val text: String
    ) : FetchedShare()

    data class FileContent(
        override val shareKey: String,
        val fileName: String,
        val file: File,
        val sizeBytes: Long,
        val mimeType: String
    ) : FetchedShare()
}

data class TempLink(
    val token: String,
    val expiresAt: Long,
    val fullUrl: String
)

data class PickedFile(
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val mimeType: String
)

sealed class IncomingPayload {
    data class Text(val text: String, val subject: String? = null) : IncomingPayload()
    data class Files(val files: List<PickedFile>) : IncomingPayload()
}
