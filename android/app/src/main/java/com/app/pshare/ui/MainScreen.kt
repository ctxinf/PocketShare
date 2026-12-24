package com.app.pshare.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.app.pshare.data.AppSettings
import com.app.pshare.data.DownloadedFileEntry
import com.app.pshare.data.FetchedShare
import com.app.pshare.data.LocalDownloadStore
import com.app.pshare.data.PickedFile
import com.app.pshare.data.SettingsState
import com.app.pshare.data.ShareApiClient
import com.app.pshare.data.ShareItem
import com.app.pshare.util.ShareUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private object EmptyTextToolbar : TextToolbar {
    override val status: TextToolbarStatus = TextToolbarStatus.Hidden
    override fun hide() {}
    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?
    ) {}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    settingsStore: AppSettings,
    downloadStore: LocalDownloadStore,
    apiClient: ShareApiClient,
    settings: SettingsState,
    onSettingsChanged: (SettingsState) -> Unit,
    openSettingsInitially: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedTab by remember { mutableIntStateOf(0) } // 0=Send, 1=Receive (with list)
    var showSettingsDialog by remember { mutableStateOf(openSettingsInitially || !settings.isConfigured) }

    // Shared receive trigger when jumping from Send or List
    var receiveKeyInput by remember { mutableStateOf("") }
    var receiveAutoFetchTrigger by remember { mutableIntStateOf(0) }

    fun notify(msg: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("PocketShare", fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (settings.isConfigured) MaterialTheme.colorScheme.secondary
                                    else MaterialTheme.colorScheme.error
                                )
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showSettingsDialog = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "设置")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Upload, contentDescription = null) },
                    label = { Text("分享") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Download, contentDescription = null) },
                    label = { Text("接收") }
                )
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (selectedTab) {
                0 -> SendTab(
                    settings = settings,
                    apiClient = apiClient,
                    onNotify = ::notify,
                    onJumpToReceive = { key ->
                        receiveKeyInput = key
                        receiveAutoFetchTrigger++
                        selectedTab = 1
                    },
                    onOpenSettings = { showSettingsDialog = true }
                )

                else -> ReceiveTab(
                    settings = settings,
                    downloadStore = downloadStore,
                    apiClient = apiClient,
                    keyInput = receiveKeyInput,
                    onKeyInputChange = { receiveKeyInput = it },
                    autoFetchTrigger = receiveAutoFetchTrigger,
                    onNotify = ::notify
                )
            }
        }
    }

    if (showSettingsDialog) {
        SettingsDialog(
            initial = settings,
            apiClient = apiClient,
            onDismiss = { showSettingsDialog = false },
            onSave = { updated ->
                settingsStore.save(updated)
                onSettingsChanged(updated)
                showSettingsDialog = false
                Toast.makeText(context, "设置已保存", Toast.LENGTH_SHORT).show()
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SendTab(
    settings: SettingsState,
    apiClient: ShareApiClient,
    onNotify: (String) -> Unit,
    onJumpToReceive: (String) -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var mode by remember { mutableIntStateOf(0) } // 0=Text, 1=File
    var textContent by remember { mutableStateOf("") }
    var pickedFile by remember { mutableStateOf<PickedFile?>(null) }

    var showAdvanced by remember { mutableStateOf(false) }
    var customKey by remember { mutableStateOf("") }
    var customFileName by remember { mutableStateOf("") }
    var ttlInput by remember { mutableStateOf(settings.defaultTtlSecs.toString()) }
    var isPrivate by remember { mutableStateOf(false) }

    var isUploading by remember { mutableStateOf(false) }
    var uploadProgress by remember { mutableFloatStateOf(0f) }
    var uploadDetail by remember { mutableStateOf("") }
    var lastShareKey by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            pickedFile = ShareUtils.resolvePickedFile(context, uri)
            errorMessage = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!settings.isConfigured) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "尚未配置服务器地址或 API Key",
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onOpenSettings) {
                        Text("去设置")
                    }
                }
            }
        }

        // Success banner
        if (lastShareKey != null) {
            val key = lastShareKey!!
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "分享成功",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        IconButton(
                            onClick = { lastShareKey = null },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "关闭")
                        }
                    }
                    Text(
                        text = key,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                ShareUtils.copyToClipboard(context, "Share Key", key)
                                onNotify("已复制 Share Key: $key")
                            },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("复制")
                        }
                        OutlinedButton(
                            onClick = { ShareUtils.shareTextToAnyApp(context, key, "分享 Share Key") },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("发送")
                        }
                        OutlinedButton(
                            onClick = { onJumpToReceive(key) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Text("接收")
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                runCatching { apiClient.createLink(settings, key) }
                                    .onSuccess { link ->
                                        ShareUtils.copyToClipboard(context, "Download Link", link.fullUrl)
                                        onNotify("临时下载链接已复制")
                                    }
                                    .onFailure { onNotify("生成链接失败: ${it.message}") }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("生成并复制临时直链")
                    }
                }
            }
        }

        if (errorMessage != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = errorMessage!!,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(14.dp),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        // Main card
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = mode == 0,
                        onClick = { mode = 0 },
                        shape = SegmentedButtonDefaults.itemShape(0, 2)
                    ) {
                        Text("文本分享")
                    }
                    SegmentedButton(
                        selected = mode == 1,
                        onClick = { mode = 1 },
                        shape = SegmentedButtonDefaults.itemShape(1, 2)
                    ) {
                        Text("文件分享")
                    }
                }

                if (mode == 0) {
                    OutlinedTextField(
                        value = textContent,
                        onValueChange = { textContent = it },
                        label = { Text("文本内容") },
                        placeholder = { Text("输入或粘贴要分享的文本...") },
                        minLines = 5,
                        maxLines = 10,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val pasted = ShareUtils.readFromClipboard(context)
                                if (!pasted.isNullOrEmpty()) {
                                    textContent = pasted
                                    onNotify("已粘贴剪贴板内容")
                                } else {
                                    onNotify("剪贴板为空")
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("粘贴")
                        }
                        OutlinedButton(
                            onClick = { textContent = "" },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("清空")
                        }
                    }
                } else {
                    if (pickedFile == null) {
                        Card(
                            onClick = { filePicker.launch(arrayOf("*/*")) },
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 32.dp, horizontal = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Default.AttachFile,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(34.dp)
                                )
                                Text("点击选择任意文件", fontWeight = FontWeight.Medium)
                                Text(
                                    "也可在任意 App 中点击「分享」直接发送到本应用",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        val file = pickedFile!!
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Description,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        file.name,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        ShareUtils.formatBytes(file.sizeBytes),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { pickedFile = null }) {
                                    Icon(Icons.Default.Close, contentDescription = "移除文件")
                                }
                            }
                        }
                    }
                }

                // Advanced options toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showAdvanced = !showAdvanced }
                        .padding(vertical = 6.dp, horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "高级选项 (自定义 Key / 文件名 / 有效期 / 隐私)",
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
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = customKey,
                            onValueChange = { customKey = it },
                            label = { Text("自定义 Share Key (留空自动生成)") },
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
                        OutlinedTextField(
                            value = ttlInput,
                            onValueChange = { ttlInput = it.filter { ch -> ch.isDigit() } },
                            label = { Text("有效期 (秒)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("1小时" to "3600", "24小时" to "86400", "7天" to "604800").forEach { (label, secs) ->
                                FilterChip(
                                    selected = ttlInput == secs,
                                    onClick = { ttlInput = secs },
                                    label = { Text(label) }
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("不公开分享", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "不会出现在公共列表中，仅凭 Share Key 获取",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(checked = isPrivate, onCheckedChange = { isPrivate = it })
                        }
                    }
                }

                if (isUploading) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        LinearProgressIndicator(
                            progress = { uploadProgress },
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (uploadDetail.isNotBlank()) {
                            Text(
                                uploadDetail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Button(
                    onClick = {
                        errorMessage = null
                        if (mode == 0 && textContent.isBlank()) {
                            errorMessage = "请输入要分享的文本内容"
                            return@Button
                        }
                        if (mode == 1 && pickedFile == null) {
                            errorMessage = "请选择要分享的文件"
                            return@Button
                        }
                        val trimmedFileName = customFileName.trim()
                        val fileNameErr = ShareUtils.validateCustomFileName(trimmedFileName)
                        if (fileNameErr != null) {
                            errorMessage = fileNameErr
                            return@Button
                        }

                        isUploading = true
                        uploadProgress = 0f
                        uploadDetail = "准备上传..."
                        scope.launch {
                            val ttl = ttlInput.toLongOrNull() ?: settings.defaultTtlSecs
                            val result = runCatching {
                                if (mode == 0) {
                                    apiClient.putText(
                                        settings = settings,
                                        text = textContent,
                                        fileName = trimmedFileName.takeIf { it.isNotEmpty() },
                                        customKey = customKey.takeIf { it.isNotBlank() },
                                        ttlSecs = ttl,
                                        isPublic = !isPrivate,
                                        onProgress = { sent, total ->
                                            uploadProgress = if (total > 0) (sent.toFloat() / total).coerceIn(0f, 1f) else 0f
                                            uploadDetail = "${ShareUtils.formatBytes(sent)} / ${ShareUtils.formatBytes(total)}"
                                        }
                                    )
                                } else {
                                    val f = pickedFile!!
                                    apiClient.putFile(
                                        context = context,
                                        settings = settings,
                                        uri = f.uri,
                                        fileName = trimmedFileName.ifEmpty { f.name },
                                        sizeBytes = f.sizeBytes,
                                        mimeType = f.mimeType,
                                        customKey = customKey.takeIf { it.isNotBlank() },
                                        ttlSecs = ttl,
                                        isPublic = !isPrivate,
                                        onProgress = { sent, total ->
                                            uploadProgress = if (total > 0) (sent.toFloat() / total).coerceIn(0f, 1f) else 0f
                                            uploadDetail = if (total > 0) {
                                                "${ShareUtils.formatBytes(sent)} / ${ShareUtils.formatBytes(total)}"
                                            } else {
                                                "已上传 ${ShareUtils.formatBytes(sent)}"
                                            }
                                        }
                                    )
                                }
                            }
                            isUploading = false
                            result.onSuccess { key ->
                                lastShareKey = key
                                textContent = ""
                                pickedFile = null
                                customKey = ""
                                customFileName = ""
                                if (settings.autoCopyShareKey) {
                                    ShareUtils.copyToClipboard(context, "Share Key", key)
                                    onNotify("分享成功，Key 已自动复制: $key")
                                } else {
                                    onNotify("分享成功: $key")
                                }
                            }.onFailure { err ->
                                errorMessage = err.message ?: "上传失败"
                            }
                        }
                    },
                    enabled = !isUploading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Upload, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (isUploading) "上传中..." else "立即分享", fontSize = 16.sp)
                }
            }
        }
    }
}

@Composable
private fun ReceiveTab(
    settings: SettingsState,
    downloadStore: LocalDownloadStore,
    apiClient: ShareApiClient,
    keyInput: String,
    onKeyInputChange: (String) -> Unit,
    autoFetchTrigger: Int,
    onNotify: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    // Manual fetch state
    var isFetching by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var downloadDetail by remember { mutableStateOf("") }
    var fetchedText by remember { mutableStateOf<FetchedShare.Text?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Public list state
    var items by remember { mutableStateOf<List<ShareItem>>(emptyList()) }
    var isListLoading by remember { mutableStateOf(false) }
    var listLatencyMs by remember { mutableStateOf<Long?>(null) }
    var listError by remember { mutableStateOf<String?>(null) }
    var inspectingItem by remember { mutableStateOf<ShareItem?>(null) }
    var pendingDeleteServerKey by remember { mutableStateOf<String?>(null) }

    // Local downloads state (collapsible)
    var localDownloads by remember { mutableStateOf<List<DownloadedFileEntry>>(downloadStore.listActive()) }
    var downloadsExpanded by remember { mutableStateOf(true) }
    var inspectingDownload by remember { mutableStateOf<DownloadedFileEntry?>(null) }

    fun refreshLocalDownloads() {
        localDownloads = downloadStore.listActive()
        inspectingDownload?.let { cur ->
            inspectingDownload = localDownloads.firstOrNull { it.id == cur.id }
        }
    }

    fun refreshList() {
        refreshLocalDownloads()
        if (!settings.isConfigured) {
            listError = "请先在设置中配置服务器和 API Key"
            return
        }
        isListLoading = true
        listError = null
        scope.launch {
            val startNs = System.nanoTime()
            runCatching { apiClient.listShares(settings) }
                .onSuccess {
                    items = it
                    listLatencyMs = (System.nanoTime() - startNs) / 1_000_000L
                }
                .onFailure {
                    listLatencyMs = null
                    listError = it.message ?: "加载失败"
                }
            isListLoading = false
        }
    }

    fun fetchOrDownload(key: String, expiresAtHint: Long? = null) {
        val trimmed = key.trim()
        if (trimmed.isBlank()) {
            errorMessage = "请输入 Share Key"
            return
        }
        onKeyInputChange(trimmed)
        errorMessage = null
        isFetching = true
        downloadProgress = 0f
        downloadDetail = "正在获取..."

        scope.launch {
            listState.animateScrollToItem(0)
            val res = runCatching {
                apiClient.getShare(context, settings, trimmed) { done, total ->
                    downloadProgress = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
                    downloadDetail = if (total > 0) {
                        "${ShareUtils.formatBytes(done)} / ${ShareUtils.formatBytes(total)}"
                    } else {
                        "已下载 ${ShareUtils.formatBytes(done)}"
                    }
                }
            }

            isFetching = false

            res.onSuccess { result ->
                when (result) {
                    is FetchedShare.Text -> {
                        fetchedText = result
                    }

                    is FetchedShare.FileContent -> {
                        val fallbackExpiry = System.currentTimeMillis() / 1000L + settings.defaultTtlSecs
                        val targetExpiry = expiresAtHint
                            ?: items.firstOrNull { it.shareKey == trimmed }?.expiresAt
                            ?: fallbackExpiry
                        downloadStore.saveFromTempFile(
                            sourceFile = result.file,
                            shareKey = result.shareKey,
                            fileName = result.fileName,
                            mimeType = result.mimeType,
                            expiresAt = targetExpiry
                        )
                        refreshLocalDownloads()
                        downloadsExpanded = true
                        onNotify("已下载: ${result.fileName}")
                    }
                }
            }.onFailure { err ->
                errorMessage = err.message ?: "获取失败"
            }
        }
    }

    LaunchedEffect(settings.serverUrl, settings.apiKey) {
        refreshList()
    }

    // Periodically purge expired local downloads (every 60s)
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            refreshLocalDownloads()
        }
    }

    LaunchedEffect(autoFetchTrigger) {
        if (autoFetchTrigger > 0 && keyInput.isNotBlank()) {
            fetchOrDownload(keyInput)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. Key input & fetch card
        item(key = "fetch_card") {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = onKeyInputChange,
                        label = { Text("Share Key") },
                        placeholder = { Text("输入分享码") },
                        singleLine = true,
                        trailingIcon = {
                            IconButton(onClick = {
                                val clip = ShareUtils.readFromClipboard(context)?.trim()
                                if (!clip.isNullOrEmpty()) {
                                    onKeyInputChange(clip)
                                } else {
                                    onNotify("剪贴板为空")
                                }
                            }) {
                                Icon(Icons.Default.ContentPaste, contentDescription = "粘贴")
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (isFetching) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LinearProgressIndicator(
                                progress = { if (downloadProgress > 0f) downloadProgress else 0.5f },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                downloadDetail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Button(
                        onClick = { fetchOrDownload(keyInput) },
                        enabled = !isFetching,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (isFetching) "获取中..." else "获取内容", fontSize = 16.sp)
                    }
                }
            }
        }

        if (errorMessage != null) {
            item(key = "fetch_error") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        errorMessage!!,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }

        // 2. Fetched text preview card (shown only after fetching text)
        if (fetchedText != null) {
            val item = fetchedText!!
            item(key = "fetched_text_${item.shareKey}") {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "文本内容 · ${item.shareKey}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            IconButton(
                                onClick = { fetchedText = null },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "关闭")
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 60.dp, max = 240.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp)
                        ) {
                            Text(
                                text = item.text,
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }

                        Button(
                            onClick = { ShareUtils.shareTextToAnyApp(context, item.text, "分享到其他应用") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("分享到其他应用", fontSize = 15.sp)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    ShareUtils.copyToClipboard(context, "Shared Text", item.text)
                                    onNotify("已复制到剪贴板")
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("复制文本")
                            }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        runCatching { apiClient.createLink(settings, item.shareKey) }
                                            .onSuccess {
                                                ShareUtils.copyToClipboard(context, "Link", it.fullUrl)
                                                onNotify("直链已复制")
                                            }
                                            .onFailure { onNotify("生成直链失败: ${it.message}") }
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("复制直链")
                            }
                        }
                    }
                }
            }
        }

        // 3. Downloaded files section (已下载, collapsible & compact)
        item(key = "downloads_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { downloadsExpanded = !downloadsExpanded }
                    .padding(vertical = 6.dp, horizontal = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "已下载 (${localDownloads.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Icon(
                    if (downloadsExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (downloadsExpanded) "收起" else "展开",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (downloadsExpanded) {
            if (localDownloads.isEmpty()) {
                item(key = "downloads_empty") {
                    Text(
                        "暂无已下载文件",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                    )
                }
            } else {
                items(localDownloads, key = { "dl_${it.id}" }) { entry ->
                    Card(
                        onClick = { inspectingDownload = entry },
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.fileName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${entry.shareKey} · ${ShareUtils.formatBytes(entry.sizeBytes)} · ${if (entry.isPermanent) "永久" else ShareUtils.formatRemaining(entry.expiresAt)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            IconButton(
                                onClick = {
                                    runCatching {
                                        ShareUtils.shareFileToAnyApp(context, entry.file, entry.mimeType, "分享文件")
                                    }.onFailure { onNotify("分享失败: ${it.message}") }
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    Icons.Default.Share,
                                    contentDescription = "分享",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    runCatching {
                                        ShareUtils.saveFileToDownloads(context, entry.file, entry.fileName, entry.mimeType)
                                    }.onSuccess { path ->
                                        onNotify("已保存到 $path")
                                    }.onFailure {
                                        onNotify("保存失败: ${it.message}")
                                    }
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    Icons.Default.SaveAlt,
                                    contentDescription = "保存到下载",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    downloadStore.delete(entry.id)
                                    refreshLocalDownloads()
                                    onNotify("已删除 ${entry.fileName}")
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "删除",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Share list header (分享列表)
        item(key = "list_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "分享列表 (${items.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (listLatencyMs != null) {
                        Text(
                            text = "${listLatencyMs}ms",
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                OutlinedButton(
                    onClick = { refreshList() },
                    enabled = !isListLoading,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("刷新")
                }
            }
        }

        // 5. Compact share list body (tap row -> inspect modal; default button -> download via fetch card)
        if (isListLoading && items.isEmpty()) {
            item(key = "list_loading") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
        } else if (listError != null) {
            item(key = "list_error") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        listError!!,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else if (items.isEmpty()) {
            item(key = "list_empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("暂无分享", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            items(items, key = { it.shareKey }) { item ->
                Card(
                    onClick = { inspectingItem = item },
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = item.shareKey,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                                Text(
                                    text = buildString {
                                        append(if (item.isFile) "文件" else "文本")
                                        if (!item.rawFileName.isNullOrBlank()) {
                                            append(" · ")
                                            append(item.rawFileName)
                                        }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = ShareUtils.formatRemaining(item.expiresAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        IconButton(
                            onClick = {
                                fetchOrDownload(
                                    key = item.shareKey,
                                    expiresAtHint = item.expiresAt
                                )
                            },
                            enabled = !isFetching,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.Default.Download,
                                contentDescription = "下载",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    // Inspect modal when tapping a downloaded file
    if (inspectingDownload != null) {
        val entry = inspectingDownload!!
        AlertDialog(
            onDismissRequest = { inspectingDownload = null },
            title = {
                Text(
                    text = entry.fileName,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    InspectRow("Share Key", entry.shareKey)
                    InspectRow("大小", ShareUtils.formatBytes(entry.sizeBytes))
                    InspectRow("类型", entry.mimeType)
                    InspectRow("下载时间", ShareUtils.formatTimestamp(entry.downloadedAt))
                    InspectRow(
                        "有效期",
                        if (entry.isPermanent) "永久"
                        else "${ShareUtils.formatTimestamp(entry.expiresAt)} (${ShareUtils.formatRemaining(entry.expiresAt)})"
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                    Text(
                        "续期",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val renewOptions = listOf(
                            "+1h" to 3600L,
                            "+24h" to 86400L,
                            "+7d" to 604800L,
                            "永久" to 0L
                        )
                        renewOptions.forEach { (label, delta) ->
                            FilterChip(
                                selected = delta == 0L && entry.isPermanent,
                                onClick = {
                                    val newExpiry = if (delta == 0L) {
                                        0L
                                    } else {
                                        val nowSec = System.currentTimeMillis() / 1000L
                                        val base = if (entry.isPermanent || entry.expiresAt < nowSec) nowSec else entry.expiresAt
                                        base + delta
                                    }
                                    downloadStore.renew(entry.id, newExpiry)
                                    refreshLocalDownloads()
                                    onNotify(if (delta == 0L) "已设为永久保留" else "已续期 $label")
                                },
                                label = { Text(label, fontSize = 12.sp) }
                            )
                        }
                    }

                    Spacer(Modifier.height(2.dp))

                    Button(
                        onClick = {
                            inspectingDownload = null
                            runCatching {
                                ShareUtils.shareFileToAnyApp(context, entry.file, entry.mimeType, "分享文件")
                            }.onFailure { onNotify("分享失败: ${it.message}") }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("分享到其他应用")
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                inspectingDownload = null
                                runCatching {
                                    ShareUtils.openFileWithApp(context, entry.file, entry.mimeType)
                                }.onFailure { onNotify("没有可打开此文件的应用") }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("打开")
                        }
                        OutlinedButton(
                            onClick = {
                                inspectingDownload = null
                                runCatching {
                                    ShareUtils.saveFileToDownloads(context, entry.file, entry.fileName, entry.mimeType)
                                }.onSuccess { path ->
                                    onNotify("已保存到 $path")
                                }.onFailure {
                                    onNotify("保存失败: ${it.message}")
                                }
                            },
                            modifier = Modifier.weight(1.2f)
                        ) {
                            Icon(Icons.Default.SaveAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("保存到下载")
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            val id = entry.id
                            val name = entry.fileName
                            inspectingDownload = null
                            downloadStore.delete(id)
                            refreshLocalDownloads()
                            onNotify("已删除 $name")
                        },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("删除")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { inspectingDownload = null }) {
                    Text("关闭")
                }
            }
        )
    }

    // Inspect modal when tapping a share list item
    if (inspectingItem != null) {
        val item = inspectingItem!!
        AlertDialog(
            onDismissRequest = { inspectingItem = null },
            title = {
                Text(
                    text = item.shareKey,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    InspectRow("类型", if (item.isFile) "文件" else "文本")
                    if (!item.rawFileName.isNullOrBlank()) {
                        InspectRow("文件名", item.rawFileName)
                    }
                    InspectRow("创建时间", ShareUtils.formatTimestamp(item.createdAt))
                    InspectRow("过期时间", ShareUtils.formatTimestamp(item.expiresAt))
                    InspectRow("剩余有效", ShareUtils.formatRemaining(item.expiresAt))

                    Spacer(Modifier.height(4.dp))

                    Button(
                        onClick = {
                            inspectingItem = null
                            fetchOrDownload(
                                key = item.shareKey,
                                expiresAtHint = item.expiresAt
                            )
                        },
                        enabled = !isFetching,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (item.isFile) "下载" else "获取文本")
                    }

                    OutlinedButton(
                        onClick = {
                            val key = item.shareKey
                            inspectingItem = null
                            scope.launch {
                                runCatching { apiClient.createLink(settings, key) }
                                    .onSuccess {
                                        ShareUtils.copyToClipboard(context, "Download Link", it.fullUrl)
                                        onNotify("临时下载链接已复制")
                                    }
                                    .onFailure { onNotify("生成直链失败: ${it.message}") }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("生成临时下载链接")
                    }

                    OutlinedButton(
                        onClick = {
                            val key = item.shareKey
                            inspectingItem = null
                            pendingDeleteServerKey = key
                        },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("删除")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { inspectingItem = null }) {
                    Text("关闭")
                }
            }
        )
    }

    if (pendingDeleteServerKey != null) {
        val keyToDelete = pendingDeleteServerKey!!
        AlertDialog(
            onDismissRequest = { pendingDeleteServerKey = null },
            title = { Text("确认删除") },
            text = { Text("确定要删除服务端 Share Key [$keyToDelete] 吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteServerKey = null
                        scope.launch {
                            runCatching { apiClient.deleteShare(settings, keyToDelete) }
                                .onSuccess {
                                    if (fetchedText?.shareKey == keyToDelete) {
                                        fetchedText = null
                                    }
                                    onNotify("已删除 $keyToDelete")
                                    refreshList()
                                }
                                .onFailure { onNotify("删除失败: ${it.message}") }
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteServerKey = null }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun InspectRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SettingsDialog(
    initial: SettingsState,
    apiClient: ShareApiClient,
    onDismiss: () -> Unit,
    onSave: (SettingsState) -> Unit
) {
    val context = LocalContext.current
    val versionName = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }
    val scope = rememberCoroutineScope()
    var serverUrl by remember { mutableStateOf(initial.serverUrl) }
    var apiKey by remember { mutableStateOf(initial.apiKey) }
    var defaultTtl by remember { mutableStateOf(initial.defaultTtlSecs.toString()) }
    var autoUpload by remember { mutableStateOf(initial.autoUploadOnShare) }
    var autoCopy by remember { mutableStateOf(initial.autoCopyShareKey) }
    var themeMode by remember { mutableStateOf(initial.themeMode) }

    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var testOk by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("服务器与分享设置") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    label = { Text("服务器地址") },
                    placeholder = { Text("https://share.example.com") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                CompositionLocalProvider(LocalTextToolbar provides EmptyTextToolbar) {
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text("API Key") },
                        placeholder = { Text("输入服务端 api_key") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            autoCorrectEnabled = false
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            testing = true
                            testResult = null
                            val candidate = SettingsState(serverUrl = serverUrl, apiKey = apiKey)
                            scope.launch {
                                runCatching { apiClient.testConnection(candidate) }
                                    .onSuccess {
                                        testOk = true
                                        testResult = it
                                    }
                                    .onFailure {
                                        testOk = false
                                        testResult = it.message ?: "连接失败"
                                    }
                                testing = false
                            }
                        },
                        enabled = !testing
                    ) {
                        Text(if (testing) "测试中..." else "测试连接")
                    }
                    if (testResult != null) {
                        Text(
                            testResult!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (testOk) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                HorizontalDivider()

                OutlinedTextField(
                    value = defaultTtl,
                    onValueChange = { defaultTtl = it.filter { c -> c.isDigit() } },
                    label = { Text("默认有效期 (秒)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("收到外部分享自动上传", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "从其他 App 分享到此应用时无需二次确认",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = autoUpload, onCheckedChange = { autoUpload = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("上传后自动复制 Share Key", style = MaterialTheme.typography.bodyMedium)
                    }
                    Switch(checked = autoCopy, onCheckedChange = { autoCopy = it })
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色").forEach { (id, label) ->
                        FilterChip(
                            selected = themeMode == id,
                            onClick = { themeMode = id },
                            label = { Text(label) }
                        )
                    }
                }

                if (versionName.isNotBlank()) {
                    Text(
                        text = "v$versionName",
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        SettingsState(
                            serverUrl = serverUrl.trim().trimEnd('/'),
                            apiKey = apiKey.trim(),
                            defaultTtlSecs = defaultTtl.toLongOrNull()?.coerceAtLeast(1L) ?: 3600L,
                            autoUploadOnShare = autoUpload,
                            autoCopyShareKey = autoCopy,
                            themeMode = themeMode
                        )
                    )
                }
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
