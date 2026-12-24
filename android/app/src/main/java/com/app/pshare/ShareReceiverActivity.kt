package com.app.pshare

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.app.pshare.data.AppSettings
import com.app.pshare.data.IncomingPayload
import com.app.pshare.data.SettingsState
import com.app.pshare.data.ShareApiClient
import com.app.pshare.ui.theme.ShareAppTheme
import com.app.pshare.util.ShareUtils
import kotlinx.coroutines.launch

class ShareReceiverActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val settingsStore = AppSettings(this)
        val settings = settingsStore.load()
        val apiClient = ShareApiClient()
        val payload = parseIncomingIntent(intent)

        if (payload == null) {
            Toast.makeText(this, "未检测到可分享的内容", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        setContent {
            ShareAppTheme(themeMode = settings.themeMode) {
                ShareOverlaySheet(
                    settings = settings,
                    apiClient = apiClient,
                    payload = payload,
                    onOpenSettings = {
                        startActivity(
                            Intent(this, MainActivity::class.java).apply {
                                putExtra(MainActivity.EXTRA_OPEN_SETTINGS, true)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                        )
                        finish()
                    },
                    onDismiss = { finish() }
                )
            }
        }
    }

    private fun parseIncomingIntent(intent: Intent?): IncomingPayload? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_PROCESS_TEXT -> {
                val selected = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
                selected?.takeIf { it.isNotBlank() }?.let { IncomingPayload.Text(it) }
            }

            Intent.ACTION_SEND -> {
                val streamUri = getParcelableExtraCompat<Uri>(intent, Intent.EXTRA_STREAM)
                if (streamUri != null) {
                    val file = ShareUtils.resolvePickedFile(this, streamUri, intent.type)
                    IncomingPayload.Files(listOf(file))
                } else {
                    val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
                        ?: intent.getStringExtra(Intent.EXTRA_HTML_TEXT)
                    val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
                    text?.takeIf { it.isNotBlank() }?.let {
                        IncomingPayload.Text(text = it, subject = subject)
                    }
                }
            }

            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = getParcelableArrayListExtraCompat<Uri>(intent, Intent.EXTRA_STREAM)
                if (!uris.isNullOrEmpty()) {
                    val files = uris.map { ShareUtils.resolvePickedFile(this, it, intent.type) }
                    IncomingPayload.Files(files)
                } else {
                    val texts = intent.getCharSequenceArrayListExtra(Intent.EXTRA_TEXT)
                        ?.mapNotNull { it?.toString()?.takeIf { s -> s.isNotBlank() } }
                    if (!texts.isNullOrEmpty()) {
                        IncomingPayload.Text(texts.joinToString("\n"))
                    } else null
                }
            }

            else -> null
        }
    }

    @Suppress("DEPRECATION")
    private inline fun <reified T : android.os.Parcelable> getParcelableExtraCompat(intent: Intent, key: String): T? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(key, T::class.java)
        } else {
            intent.getParcelableExtra(key) as? T
        }
    }

    @Suppress("DEPRECATION")
    private inline fun <reified T : android.os.Parcelable> getParcelableArrayListExtraCompat(intent: Intent, key: String): ArrayList<T>? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(key, T::class.java)
        } else {
            intent.getParcelableArrayListExtra(key)
        }
    }
}

@Composable
private fun ShareOverlaySheet(
    settings: SettingsState,
    apiClient: ShareApiClient,
    payload: IncomingPayload,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var editableText by remember {
        mutableStateOf(if (payload is IncomingPayload.Text) payload.text else "")
    }
    var showAdvanced by remember { mutableStateOf(false) }
    var customKey by remember { mutableStateOf("") }
    var customFileName by remember { mutableStateOf("") }
    var ttlInput by remember { mutableStateOf(settings.defaultTtlSecs.toString()) }
    var isPrivate by remember { mutableStateOf(false) }

    var isUploading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var statusText by remember { mutableStateOf("") }
    var uploadedKeys by remember { mutableStateOf<List<String>>(emptyList()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun startUpload() {
        if (!settings.isConfigured) {
            errorMessage = "请先配置服务器地址和 API Key"
            return
        }
        val trimmedFileName = customFileName.trim()
        val fileNameErr = ShareUtils.validateCustomFileName(trimmedFileName)
        if (fileNameErr != null) {
            errorMessage = fileNameErr
            return
        }
        isUploading = true
        errorMessage = null
        progress = 0f
        statusText = "正在上传..."

        scope.launch {
            val ttl = ttlInput.toLongOrNull() ?: settings.defaultTtlSecs
            val result = runCatching {
                when (payload) {
                    is IncomingPayload.Text -> {
                        val content = editableText.trim()
                        if (content.isBlank()) error("文本内容为空")
                        val key = apiClient.putText(
                            settings = settings,
                            text = content,
                            fileName = trimmedFileName.takeIf { it.isNotEmpty() },
                            customKey = customKey.takeIf { it.isNotBlank() },
                            ttlSecs = ttl,
                            isPublic = !isPrivate,
                            onProgress = { sent, total ->
                                progress = if (total > 0) (sent.toFloat() / total).coerceIn(0f, 1f) else 0f
                                statusText = "${ShareUtils.formatBytes(sent)} / ${ShareUtils.formatBytes(total)}"
                            }
                        )
                        listOf(key)
                    }

                    is IncomingPayload.Files -> {
                        val keys = mutableListOf<String>()
                        val totalCount = payload.files.size
                        payload.files.forEachIndexed { idx, file ->
                            val keyForFile = if (totalCount == 1) customKey.takeIf { it.isNotBlank() } else null
                            val nameForFile = if (totalCount == 1) trimmedFileName.ifEmpty { file.name } else file.name
                            val key = apiClient.putFile(
                                context = context,
                                settings = settings,
                                uri = file.uri,
                                fileName = nameForFile,
                                sizeBytes = file.sizeBytes,
                                mimeType = file.mimeType,
                                customKey = keyForFile,
                                ttlSecs = ttl,
                                isPublic = !isPrivate,
                                onProgress = { sent, total ->
                                    val fileFrac = if (total > 0) (sent.toFloat() / total).coerceIn(0f, 1f) else 0.5f
                                    progress = ((idx + fileFrac) / totalCount).coerceIn(0f, 1f)
                                    statusText = if (totalCount > 1) {
                                        "(${idx + 1}/$totalCount) $nameForFile"
                                    } else if (total > 0) {
                                        "${ShareUtils.formatBytes(sent)} / ${ShareUtils.formatBytes(total)}"
                                    } else {
                                        "已上传 ${ShareUtils.formatBytes(sent)}"
                                    }
                                }
                            )
                            keys += key
                        }
                        keys
                    }
                }
            }
            isUploading = false
            result.onSuccess { keys ->
                uploadedKeys = keys
                if (settings.autoCopyShareKey && keys.isNotEmpty()) {
                    val joined = keys.joinToString("\n")
                    ShareUtils.copyToClipboard(context, "Share Key", joined)
                    Toast.makeText(context, "已复制 Share Key: ${keys.joinToString(", ")}", Toast.LENGTH_SHORT).show()
                }
            }.onFailure { err ->
                errorMessage = err.message ?: "上传失败"
            }
        }
    }

    LaunchedEffect(Unit) {
        if (settings.isConfigured && settings.autoUploadOnShare) {
            startUpload()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.01f))
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = { if (!isUploading) onDismiss() }
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = {}
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (uploadedKeys.isNotEmpty()) "已上传" else "快速分享",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    IconButton(
                        onClick = { if (!isUploading) onDismiss() },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "关闭")
                    }
                }

                if (!settings.isConfigured) {
                    Text(
                        "尚未配置服务器地址或 API Key，请先完成设置。",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(
                        onClick = onOpenSettings,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("打开设置")
                    }
                } else if (uploadedKeys.isNotEmpty()) {
                    // Success view
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "Share Key",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            uploadedKeys.forEach { key ->
                                Text(
                                    text = key,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }

                    val primaryKey = uploadedKeys.first()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                ShareUtils.copyToClipboard(context, "Share Key", uploadedKeys.joinToString("\n"))
                                Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("复制 Key")
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    runCatching { apiClient.createLink(settings, primaryKey) }
                                        .onSuccess {
                                            ShareUtils.copyToClipboard(context, "Link", it.fullUrl)
                                            Toast.makeText(context, "临时直链已复制", Toast.LENGTH_SHORT).show()
                                        }
                                        .onFailure {
                                            Toast.makeText(context, "生成直链失败: ${it.message}", Toast.LENGTH_SHORT).show()
                                        }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("复制直链")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { ShareUtils.shareTextToAnyApp(context, uploadedKeys.joinToString("\n"), "发送 Share Key") },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("转发 Key")
                        }
                        Button(
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("完成")
                        }
                    }
                } else {
                    // Preview payload
                    when (payload) {
                        is IncomingPayload.Text -> {
                            OutlinedTextField(
                                value = editableText,
                                onValueChange = { editableText = it },
                                label = { Text("接收到的文本") },
                                minLines = 3,
                                maxLines = 6,
                                enabled = !isUploading,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        is IncomingPayload.Files -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 180.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                payload.files.forEach { file ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Default.Description,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                file.name,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                "${ShareUtils.formatBytes(file.sizeBytes)} · ${file.mimeType}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Advanced options
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = !isUploading) { showAdvanced = !showAdvanced }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "高级选项",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Icon(
                            if (showAdvanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    AnimatedVisibility(visible = showAdvanced) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (payload !is IncomingPayload.Files || payload.files.size == 1) {
                                OutlinedTextField(
                                    value = customKey,
                                    onValueChange = { customKey = it },
                                    label = { Text("自定义 Share Key (可选)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = customFileName,
                                    onValueChange = { customFileName = it },
                                    label = { Text("自定义文件名 (可选，文本填写后按文件上传)") },
                                    placeholder = { Text("例如: report.pdf 或 notes.txt") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            OutlinedTextField(
                                value = ttlInput,
                                onValueChange = { ttlInput = it.filter { c -> c.isDigit() } },
                                label = { Text("有效期 (秒)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("不公开分享")
                                Switch(checked = isPrivate, onCheckedChange = { isPrivate = it })
                            }
                        }
                    }

                    if (errorMessage != null) {
                        Text(
                            errorMessage!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }

                    if (isUploading) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                statusText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Button(
                        onClick = { startUpload() },
                        enabled = !isUploading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Upload, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (isUploading) "上传中..." else "立即上传分享", fontSize = 16.sp)
                    }
                }
            }
        }
    }
}
