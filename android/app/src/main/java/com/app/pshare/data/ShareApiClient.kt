package com.app.pshare.data

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import okio.source
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class ApiException(message: String, val code: Int? = null) : IOException(message)

class ShareApiClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    private fun requireBaseUrl(settings: SettingsState): String {
        val url = settings.normalizedServerUrl
        if (url.isBlank()) throw ApiException("请先在设置中填写服务器地址")
        if (url.toHttpUrlOrNull() == null) throw ApiException("服务器地址格式无效: $url")
        return url
    }

    private fun requireApiKey(settings: SettingsState): String {
        val key = settings.apiKey.trim()
        if (key.isBlank()) throw ApiException("请先在设置中填写 API Key")
        return key
    }

    private fun encodeSegment(segment: String): String =
        URLEncoder.encode(segment, "UTF-8").replace("+", "%20")

    private fun buildPutUrl(
        baseUrl: String,
        customKey: String?,
        ttlSecs: Long?,
        isPublic: Boolean
    ): String {
        val path = if (!customKey.isNullOrBlank()) {
            "$baseUrl/put/${encodeSegment(customKey.trim())}"
        } else {
            "$baseUrl/put"
        }
        val params = mutableListOf<String>()
        if (ttlSecs != null && ttlSecs > 0) {
            params += "ttl_secs=$ttlSecs"
        }
        if (!isPublic) {
            params += "public=false"
        }
        return if (params.isEmpty()) path else "$path?${params.joinToString("&")}"
    }

    suspend fun testConnection(settings: SettingsState): String = withContext(Dispatchers.IO) {
        val baseUrl = requireBaseUrl(settings)
        val apiKey = requireApiKey(settings)

        val healthReq = Request.Builder()
            .url("$baseUrl/health")
            .get()
            .build()
        client.newCall(healthReq).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw ApiException("健康检查失败 (HTTP ${resp.code})", resp.code)
            }
        }

        val listReq = Request.Builder()
            .url("$baseUrl/list")
            .header("X-API-Key", apiKey)
            .get()
            .build()
        client.newCall(listReq).execute().use { resp ->
            if (resp.code == 401) {
                throw ApiException("API Key 无效 (HTTP 401)", 401)
            }
            if (!resp.isSuccessful) {
                throw ApiException("鉴权检查失败 (HTTP ${resp.code})", resp.code)
            }
        }
        "连接成功"
    }

    suspend fun putText(
        settings: SettingsState,
        text: String,
        fileName: String? = null,
        customKey: String? = null,
        ttlSecs: Long? = null,
        isPublic: Boolean = true,
        onProgress: (Long, Long) -> Unit = { _, _ -> }
    ): String = withContext(Dispatchers.IO) {
        val baseUrl = requireBaseUrl(settings)
        val apiKey = requireApiKey(settings)
        val url = buildPutUrl(baseUrl, customKey, ttlSecs, isPublic)

        val bytes = text.toByteArray(Charsets.UTF_8)
        onProgress(0L, bytes.size.toLong())

        val textBody = object : RequestBody() {
            override fun contentType(): MediaType = "text/plain; charset=utf-8".toMediaType()
            override fun contentLength(): Long = bytes.size.toLong()
            override fun writeTo(sink: BufferedSink) {
                sink.write(bytes)
                onProgress(bytes.size.toLong(), bytes.size.toLong())
            }
        }

        val uploadName = fileName?.trim()?.takeIf { it.isNotEmpty() }
        val requestBody: RequestBody = if (uploadName != null) {
            MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", uploadName, textBody)
                .build()
        } else {
            textBody
        }

        val req = Request.Builder()
            .url(url)
            .header("X-API-Key", apiKey)
            .post(requestBody)
            .build()

        client.newCall(req).execute().use { resp ->
            val respBody = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw parseError(resp.code, respBody)
            }
            JSONObject(respBody).getString("share_key")
        }
    }

    suspend fun putFile(
        context: Context,
        settings: SettingsState,
        uri: Uri,
        fileName: String,
        sizeBytes: Long,
        mimeType: String,
        customKey: String? = null,
        ttlSecs: Long? = null,
        isPublic: Boolean = true,
        onProgress: (Long, Long) -> Unit = { _, _ -> }
    ): String = withContext(Dispatchers.IO) {
        val baseUrl = requireBaseUrl(settings)
        val apiKey = requireApiKey(settings)
        val url = buildPutUrl(baseUrl, customKey, ttlSecs, isPublic)

        val mediaType = (mimeType.ifBlank { "application/octet-stream" }).toMediaType()
        val streamingPartBody = object : RequestBody() {
            override fun contentType(): MediaType = mediaType
            override fun contentLength(): Long = if (sizeBytes > 0) sizeBytes else -1L
            override fun writeTo(sink: BufferedSink) {
                val input = context.contentResolver.openInputStream(uri)
                    ?: throw ApiException("无法读取文件: $fileName")
                input.use { stream ->
                    val source = stream.source()
                    val buffer = okio.Buffer()
                    var totalWritten = 0L
                    while (true) {
                        val read = source.read(buffer, 16 * 1024L)
                        if (read == -1L) break
                        sink.write(buffer, read)
                        totalWritten += read
                        onProgress(totalWritten, sizeBytes)
                    }
                    sink.flush()
                }
            }
        }

        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", fileName.ifBlank { "file" }, streamingPartBody)
            .build()

        val req = Request.Builder()
            .url(url)
            .header("X-API-Key", apiKey)
            .post(multipart)
            .build()

        client.newCall(req).execute().use { resp ->
            val respBody = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw parseError(resp.code, respBody)
            }
            JSONObject(respBody).getString("share_key")
        }
    }

    suspend fun getShare(
        context: Context,
        settings: SettingsState,
        shareKey: String,
        onProgress: (Long, Long) -> Unit = { _, _ -> }
    ): FetchedShare = withContext(Dispatchers.IO) {
        val baseUrl = requireBaseUrl(settings)
        val apiKey = requireApiKey(settings)
        val key = shareKey.trim()
        if (key.isBlank()) throw ApiException("请输入 Share Key")

        val req = Request.Builder()
            .url("$baseUrl/get/${encodeSegment(key)}")
            .header("X-API-Key", apiKey)
            .get()
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                val errBody = resp.body?.string().orEmpty()
                throw parseError(resp.code, errBody)
            }

            val contentType = resp.header("Content-Type").orEmpty()
            val body = resp.body ?: throw ApiException("服务器返回空内容")

            if (contentType.startsWith("text/plain", ignoreCase = true)) {
                FetchedShare.Text(shareKey = key, text = body.string())
            } else {
                val disposition = resp.header("Content-Disposition")
                val rawName = parseFilenameFromDisposition(disposition) ?: "download_$key"
                val safeName = sanitizeFileName(rawName)
                val cacheDir = File(context.cacheDir, "shared_files").apply { mkdirs() }
                val targetFile = File(cacheDir, safeName)

                val totalLength = body.contentLength()
                var downloaded = 0L
                body.byteStream().use { input ->
                    targetFile.outputStream().use { output ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n == -1) break
                            output.write(buf, 0, n)
                            downloaded += n
                            onProgress(downloaded, totalLength)
                        }
                    }
                }

                val guessedMime = guessMimeType(safeName)
                FetchedShare.FileContent(
                    shareKey = key,
                    fileName = safeName,
                    file = targetFile,
                    sizeBytes = targetFile.length(),
                    mimeType = guessedMime
                )
            }
        }
    }

    suspend fun listShares(settings: SettingsState): List<ShareItem> = withContext(Dispatchers.IO) {
        val baseUrl = requireBaseUrl(settings)
        val apiKey = requireApiKey(settings)

        val req = Request.Builder()
            .url("$baseUrl/list")
            .header("X-API-Key", apiKey)
            .get()
            .build()

        client.newCall(req).execute().use { resp ->
            val respBody = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw parseError(resp.code, respBody)
            }
            val arr = JSONArray(respBody)
            val result = mutableListOf<ShareItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val rawName = if (obj.isNull("raw_file_name")) null else obj.optString("raw_file_name", "")
                result += ShareItem(
                    shareKey = obj.getString("share_key"),
                    kind = obj.getString("kind"),
                    rawFileName = rawName?.takeIf { it.isNotBlank() },
                    createdAt = obj.optLong("created_at", 0L),
                    expiresAt = obj.optLong("expires_at", 0L)
                )
            }
            result
        }
    }

    suspend fun deleteShare(settings: SettingsState, shareKey: String) = withContext(Dispatchers.IO) {
        val baseUrl = requireBaseUrl(settings)
        val apiKey = requireApiKey(settings)

        val req = Request.Builder()
            .url("$baseUrl/delete/${encodeSegment(shareKey.trim())}")
            .header("X-API-Key", apiKey)
            .delete()
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                val errBody = resp.body?.string().orEmpty()
                throw parseError(resp.code, errBody)
            }
        }
    }

    suspend fun createLink(settings: SettingsState, shareKey: String): TempLink = withContext(Dispatchers.IO) {
        val baseUrl = requireBaseUrl(settings)
        val apiKey = requireApiKey(settings)
        val key = shareKey.trim()

        val req = Request.Builder()
            .url("$baseUrl/link/${encodeSegment(key)}")
            .header("X-API-Key", apiKey)
            .post(object : RequestBody() {
                override fun contentType(): MediaType? = null
                override fun contentLength(): Long = 0L
                override fun writeTo(sink: BufferedSink) {}
            })
            .build()

        client.newCall(req).execute().use { resp ->
            val respBody = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw parseError(resp.code, respBody)
            }
            val obj = JSONObject(respBody)
            val token = obj.getString("token")
            val expiresAt = obj.optLong("expires_at", 0L)
            val fullUrl = "$baseUrl/dl/${encodeSegment(key)}?token=${encodeSegment(token)}"
            TempLink(token = token, expiresAt = expiresAt, fullUrl = fullUrl)
        }
    }

    private fun parseError(code: Int, body: String): ApiException {
        val msg = when (code) {
            401 -> "认证失败，请检查 API Key (HTTP 401)"
            404 -> "未找到对应的分享或已过期 (HTTP 404)"
            413 -> "文件超过服务器大小限制 (HTTP 413)"
            else -> {
                val detail = try {
                    JSONObject(body).optString("error", "").ifBlank { body.take(160) }
                } catch (_: Exception) {
                    body.take(160)
                }
                if (detail.isNotBlank()) "HTTP $code: $detail" else "请求失败 (HTTP $code)"
            }
        }
        return ApiException(msg, code)
    }

    private fun parseFilenameFromDisposition(disposition: String?): String? {
        if (disposition.isNullOrBlank()) return null
        val starRegex = Regex("""filename\*\s*=\s*(?:UTF-8'')?"?([^";]+)"?""", RegexOption.IGNORE_CASE)
        starRegex.find(disposition)?.groupValues?.getOrNull(1)?.trim()?.let { raw ->
            return try {
                URLDecoder.decode(raw, "UTF-8")
            } catch (_: Exception) {
                raw
            }
        }
        val plainRegex = Regex("""filename\s*=\s*"?([^";]+)"?""", RegexOption.IGNORE_CASE)
        val raw = plainRegex.find(disposition)?.groupValues?.getOrNull(1)?.trim() ?: return null
        return try {
            URLDecoder.decode(raw, "UTF-8")
        } catch (_: Exception) {
            raw
        }
    }

    private fun sanitizeFileName(name: String): String {
        val cleaned = name.replace(Regex("""[/\\:*?"<>|]"""), "_").trim()
        return cleaned.ifBlank { "shared_file" }
    }

    private fun guessMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext.isBlank()) return "application/octet-stream"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }
}
