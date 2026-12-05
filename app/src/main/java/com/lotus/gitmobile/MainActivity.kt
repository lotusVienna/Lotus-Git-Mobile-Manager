package com.lotus.gitmobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lotus.gitmobile.plugin.PluginManager
import com.lotus.gitmobile.pluginapi.PluginDescriptor
import com.lotus.gitmobile.pluginapi.PluginState
import com.lotus.gitmobile.update.ReleaseInfo
import com.lotus.gitmobile.update.UpdateManager
import kotlinx.coroutines.launch
import java.io.File

private enum class Page(val label: String) {
    HOME("首页"), REPOS("仓库"), PLUGINS("插件中心"), SETTINGS("设置")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { LotusApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LotusApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf(Page.HOME) }
    var status by remember { mutableStateOf("系统就绪") }
    var checking by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    var release by remember { mutableStateOf<ReleaseInfo?>(null) }
    var downloadedFile by remember { mutableStateOf<File?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var showInstallPermission by remember { mutableStateOf(false) }
    val updater = remember { UpdateManager(context) }
    val installSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        val file = downloadedFile
        if (file != null && updater.canRequestInstallPackages()) {
            runCatching { updater.install(file) }
                .onFailure { status = "无法启动安装器：${it.message ?: "未知错误"}" }
        } else if (file != null) {
            status = "尚未获得安装授权。请开启允许此来源安装应用，然后点击安装更新。"
        }
    }
    val pluginManager = remember { PluginManager(context, "1.1.0") }
    var pluginRows by remember { mutableStateOf(pluginManager.all()) }
    var pluginMessage by remember { mutableStateOf("") }
    var configPlugin by remember { mutableStateOf<PluginDescriptor?>(null) }
    var configKey by remember { mutableStateOf("example") }
    var configValue by remember { mutableStateOf("") }

    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("LGM", fontWeight = FontWeight.Bold)
                            Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                )
            },
            bottomBar = {
                NavigationBar {
                    Page.entries.forEach { item ->
                        NavigationBarItem(
                            selected = page == item,
                            onClick = { page = item },
                            icon = {
                                Text(
                                    when (item) {
                                        Page.HOME -> "⌂"
                                        Page.REPOS -> "⑂"
                                        Page.PLUGINS -> "▦"
                                        Page.SETTINGS -> "⚙"
                                    }
                                )
                            },
                            label = { Text(item.label) }
                        )
                    }
                }
            }
        ) { padding ->
            Column(
                modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (page) {
                    Page.HOME -> {
                        Text("开发管理平台", style = MaterialTheme.typography.headlineSmall)
                        Text("主程序框架已启动。Git 操作将在后续版本通过模块接入。")
                        InfoCard("Core Engine", "插件注册、生命周期与基础管理接口")
                        InfoCard("Plugin Runtime", "${pluginRows.size} 个内置插件已注册")
                        InfoCard("Updater", status)
                        Button(
                            enabled = !checking && !downloading,
                            onClick = {
                                scope.launch {
                                    checking = true
                                    status = "正在检查 GitHub Releases…"
                                    try {
                                        release = updater.check()
                                        status = if (release == null) {
                                            "当前已是最新版本 ${BuildConfig.VERSION_NAME}"
                                        } else {
                                            "发现新版本 ${release!!.versionName}"
                                        }
                                    } catch (e: Exception) {
                                        status = e.message ?: "检查更新失败"
                                    } finally {
                                        checking = false
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (checking) "检查中…" else "检查应用更新")
                        }
                        release?.let { latest ->
                            Card {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("发现新版本：${latest.name}", fontWeight = FontWeight.Bold)
                                    Text("版本：${latest.versionName}")
                                    val displayNotes = latest.body
                                        .lineSequence()
                                        .filterNot { it.startsWith("LGM_VERSION_NAME=") || it.startsWith("LGM_SHA256=") }
                                        .joinToString("\n")
                                        .trim()
                                    if (displayNotes.isNotBlank()) Text(displayNotes.take(240))
                                    Button(
                                        enabled = !downloading,
                                        onClick = {
                                            scope.launch {
                                                downloading = true
                                                progress = 0
                                                status = "正在下载更新…"
                                                try {
                                                    val file = updater.download(latest) { progress = it }
                                                    downloadedFile = file
                                                    status = "下载完成，SHA-256 校验通过"
                                                    if (updater.canRequestInstallPackages()) {
                                                        updater.install(file)
                                                    } else {
                                                        showInstallPermission = true
                                                    }
                                                } catch (e: Exception) {
                                                    status = e.message ?: "下载失败"
                                                } finally {
                                                    downloading = false
                                                }
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) { Text(if (downloading) "下载中 $progress%" else "下载并准备安装") }
                                    if (downloading) {
                                        LinearProgressIndicator(
                                            progress = { progress / 100f },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    downloadedFile?.let { file ->
                                        Button(
                                            onClick = {
                                                if (updater.canRequestInstallPackages()) {
                                                    runCatching { updater.install(file) }
                                                        .onFailure { status = "无法启动安装器：${it.message ?: "未知错误"}" }
                                                } else {
                                                    showInstallPermission = true
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) { Text("安装已下载的更新") }
                                    }
                                }
                            }
                        }
                    }
                    Page.REPOS -> {
                        Text("Repositories", style = MaterialTheme.typography.headlineSmall)
                        Text("仓库管理界面框架。下一阶段接入 Clone、Fetch、Commit、Push、Pull。")
                        InfoCard("尚未连接仓库", "通过后续 Git 插件添加本地仓库或 GitHub 仓库。")
                    }
                    Page.PLUGINS -> {
                        Text("Plugin Center 2.0", style = MaterialTheme.typography.headlineSmall)
                        Text("插件标准、依赖检查、权限授权、独立配置与生命周期管理。")
                        InfoCard("Plugin API", "Manifest + SemVer + Core 兼容性")
                        InfoCard("安全模型", "当前仅执行内置可信模块；外部 ZIP 仅进行 Manifest 校验，不执行未知代码。")
                        if (pluginMessage.isNotBlank()) {
                            Text(pluginMessage, color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.bodySmall)
                        }
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(pluginRows, key = { it.id }) { item ->
                                Card {
                                    Column(Modifier.fillMaxWidth().padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) {
                                                Text(item.displayName, fontWeight = FontWeight.SemiBold)
                                                Text("v${item.version} · ${item.state}",
                                                    style = MaterialTheme.typography.labelSmall)
                                                Text(item.description, style = MaterialTheme.typography.bodySmall)
                                            }
                                            Switch(
                                                checked = item.state == PluginState.ENABLED,
                                                enabled = item.state != PluginState.INCOMPATIBLE,
                                                onCheckedChange = { turnOn ->
                                                    runCatching {
                                                        if (turnOn) pluginManager.enable(item.id)
                                                        else pluginManager.disable(item.id)
                                                        pluginMessage = if (turnOn) "已启用 ${item.displayName}" else "已禁用 ${item.displayName}"
                                                    }.onFailure { pluginMessage = it.message ?: "操作失败" }
                                                    pluginRows = pluginManager.all()
                                                }
                                            )
                                        }
                                        if (item.permissions.isNotEmpty()) {
                                            Text("权限授权", fontWeight = FontWeight.Medium,
                                                style = MaterialTheme.typography.labelMedium)
                                            item.permissions.forEach { permission ->
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Column(Modifier.weight(1f)) {
                                                        Text(permission.label, style = MaterialTheme.typography.bodySmall)
                                                        Text(permission.description, style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    }
                                                    Checkbox(
                                                        checked = item.grantedPermissions.contains(permission.key),
                                                        onCheckedChange = { allowed ->
                                                            runCatching {
                                                                pluginManager.setPermission(item.id, permission.key, allowed)
                                                                pluginMessage = if (allowed) "已授权：${permission.label}" else "已撤销：${permission.label}"
                                                            }.onFailure { pluginMessage = it.message ?: "权限修改失败" }
                                                            pluginRows = pluginManager.all()
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(onClick = {
                                                configPlugin = item
                                                configValue = pluginManager.config(item.id).getString(configKey, "")
                                            }) { Text("插件配置") }
                                            Text("内置插件", style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.align(Alignment.CenterVertically),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        item.error?.let { Text("错误：$it", color = MaterialTheme.colorScheme.error) }
                                    }
                                }
                            }
                        }
                    }
                    Page.SETTINGS -> {
                        Text("Settings", style = MaterialTheme.typography.headlineSmall)
                        InfoCard("更新源", "GitHub Releases")
                        InfoCard("仓库", "${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}")
                        InfoCard("安全", "自动发布附带 SHA-256；校验失败或缺少摘要时拒绝安装")
                        Text("注意：公开仓库无需 Token；私有仓库更新源需要后续加入授权支持。")
                    }
                }
            }
        }

        configPlugin?.let { selected ->
            AlertDialog(
                onDismissRequest = { configPlugin = null },
                title = { Text("${selected.displayName} · 配置") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = configKey, onValueChange = { configKey = it },
                            label = { Text("配置键") }, singleLine = true)
                        OutlinedTextField(value = configValue, onValueChange = { configValue = it },
                            label = { Text("字符串值") }, singleLine = true)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        runCatching { pluginManager.config(selected.id).putString(configKey, configValue) }
                            .onFailure { pluginMessage = it.message ?: "保存失败" }
                        configPlugin = null
                        pluginMessage = "配置已保存"
                    }) { Text("保存") }
                },
                dismissButton = { TextButton(onClick = { configPlugin = null }) { Text("关闭") } }
            )
        }

        if (showInstallPermission) {
            AlertDialog(
                onDismissRequest = { showInstallPermission = false },
                title = { Text("需要安装授权") },
                text = { Text("Android 要求允许 LGM 安装此来源的应用。请在系统设置中开启，然后返回应用点击安装。") },
                confirmButton = {
                    TextButton(onClick = {
                        showInstallPermission = false
                        installSettingsLauncher.launch(updater.installPermissionSettingsIntent())
                    }) { Text("打开系统设置") }
                },
                dismissButton = {
                    TextButton(onClick = { showInstallPermission = false }) { Text("取消") }
                }
            )
        }
    }
}

@Composable
private fun InfoCard(title: String, description: String) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(description, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
