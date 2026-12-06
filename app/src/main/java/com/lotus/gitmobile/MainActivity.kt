package com.lotus.gitmobile

import android.os.Bundle
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.lotus.gitmobile.plugin.PluginManager
import com.lotus.gitmobile.github.GitHubApi
import com.lotus.gitmobile.github.GitHubAccount
import com.lotus.gitmobile.github.GitHubRepository
import com.lotus.gitmobile.github.LocalRepositoryStore
import com.lotus.gitmobile.github.GitOperations
import com.lotus.gitmobile.security.TokenVault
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
    val tokenVault = remember { TokenVault(context) }
    var githubAccount by remember { mutableStateOf<GitHubAccount?>(null) }
    var githubRepos by remember { mutableStateOf<List<GitHubRepository>>(emptyList()) }
    var githubBusy by remember { mutableStateOf(false) }
    var githubMessage by remember { mutableStateOf("") }
    var showTokenDialog by remember { mutableStateOf(false) }
    var tokenInput by remember { mutableStateOf("") }
    var repoSearch by remember { mutableStateOf("") }
    val localRepositoryStore = remember(context) { LocalRepositoryStore(context) }
    var browsingDirectory by remember { mutableStateOf<File?>(null) }
    var browsingFiles by remember { mutableStateOf<List<File>>(emptyList()) }
    var exportDirectory by remember { mutableStateOf<File?>(null) }
    val gitOperations = remember { GitOperations() }
    var gitStatusDirectory by remember { mutableStateOf<File?>(null) }
    var gitStatusReport by remember { mutableStateOf<GitOperations.StatusReport?>(null) }
    var showGitStatusDialog by remember { mutableStateOf(false) }
    var commitDirectory by remember { mutableStateOf<File?>(null) }
    var showCommitDialog by remember { mutableStateOf(false) }
    var pushDirectory by remember { mutableStateOf<File?>(null) }
    var showPushDialog by remember { mutableStateOf(false) }
    var commitMessage by remember { mutableStateOf("") }
    var commitAuthorName by remember { mutableStateOf("") }
    var commitAuthorEmail by remember { mutableStateOf("") }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val directory = exportDirectory
        if (uri != null && directory != null) {
            scope.launch {
                githubBusy = true
                githubMessage = "正在导出 ${directory.name}…"
                try {
                    localRepositoryStore.exportZip(directory, uri)
                    githubMessage = "仓库已导出为 ZIP"
                } catch (e: Exception) {
                    githubMessage = e.message ?: "导出失败"
                } finally {
                    githubBusy = false
                    exportDirectory = null
                }
            }
        } else {
            exportDirectory = null
        }
    }
    val githubPluginReady = pluginManager.all().firstOrNull { it.id == "com.lotus.plugin.github" }?.let { plugin ->
        plugin.state == PluginState.ENABLED &&
            plugin.grantedPermissions.contains("network.access") &&
            plugin.grantedPermissions.contains("github.access")
    } == true

    LaunchedEffect(Unit) {
        val savedToken = tokenVault.read()
        if (savedToken != null && githubPluginReady) {
            githubBusy = true
            try {
                val api = GitHubApi(savedToken)
                githubAccount = api.getAccount()
                githubRepos = api.getRepositories()
                githubMessage = "已恢复 GitHub 连接"
            } catch (e: Exception) {
                githubMessage = e.message ?: "恢复 GitHub 连接失败"
            } finally { githubBusy = false }
        }
    }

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
                        Text("GitHub 仓库浏览与管理入口。当前阶段支持账号连接、仓库读取和搜索。")
                        if (githubAccount == null) {
                            InfoCard("尚未连接 GitHub", "先在设置中添加 Personal Access Token，验证成功后即可读取你有权限访问的仓库。")
                            Button(onClick = { showTokenDialog = true }, modifier = Modifier.fillMaxWidth()) {
                                Text("连接 GitHub")
                            }
                        } else {
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(githubAccount!!.name, fontWeight = FontWeight.SemiBold)
                                    Text("@${githubAccount!!.login}", style = MaterialTheme.typography.bodySmall)
                                    Text("公开仓库 ${githubAccount!!.publicRepos} · 私有仓库 ${githubAccount!!.privateRepos}",
                                        style = MaterialTheme.typography.bodySmall)
                                    Text(githubAccount!!.htmlUrl, style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            OutlinedTextField(
                                value = repoSearch, onValueChange = { repoSearch = it },
                                modifier = Modifier.fillMaxWidth(), singleLine = true,
                                label = { Text("搜索仓库名称") }
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(enabled = !githubBusy && githubPluginReady, onClick = {
                                    val savedToken = tokenVault.read()
                                    if (savedToken == null) {
                                        githubAccount = null
                                        githubMessage = "没有找到已保存的 Token，请重新连接。"
                                    } else scope.launch {
                                        githubBusy = true
                                        githubMessage = "正在刷新仓库…"
                                        try {
                                            githubRepos = GitHubApi(savedToken).getRepositories()
                                            githubMessage = "已加载 ${githubRepos.size} 个仓库"
                                        } catch (e: Exception) { githubMessage = e.message ?: "刷新失败" }
                                        finally { githubBusy = false }
                                    }
                                }) { Text(if (githubBusy) "加载中…" else "刷新仓库") }
                                OutlinedButton(onClick = { tokenInput = ""; showTokenDialog = true }) { Text("更换 Token") }
                                OutlinedButton(onClick = {
                                    tokenVault.delete(); githubAccount = null; githubRepos = emptyList()
                                    githubMessage = "已断开 GitHub 账号"
                                }) { Text("断开") }
                            }
                            if (!githubPluginReady) Text("请先在插件中心启用 GitHub Integration，并授权网络访问和 GitHub 访问权限。",
                                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            if (githubMessage.isNotBlank()) Text(githubMessage, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary)
                            val filteredRepos = githubRepos.filter {
                                it.fullName.contains(repoSearch, ignoreCase = true) || it.description.contains(repoSearch, ignoreCase = true)
                            }
                            if (filteredRepos.isEmpty()) {
                                InfoCard(if (githubBusy) "正在加载" else "没有仓库", if (githubRepos.isEmpty()) "点击刷新仓库，获取 GitHub 仓库列表。" else "没有符合搜索条件的仓库。")
                            }
                            filteredRepos.forEach { repo ->
                                Card(Modifier.fillMaxWidth()) {
                                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(repo.fullName, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                                            Text(if (repo.isPrivate) "PRIVATE" else "PUBLIC",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary)
                                        }
                                        if (repo.description.isNotBlank()) Text(repo.description, style = MaterialTheme.typography.bodySmall)
                                        Text("默认分支：${repo.defaultBranch} · ★ ${repo.stars} · Fork ${repo.forks}",
                                            style = MaterialTheme.typography.labelSmall)
                                        OutlinedButton(onClick = {
                                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(repo.htmlUrl))) }
                                                .onFailure { githubMessage = "无法打开仓库链接" }
                                        }) { Text("在 GitHub 查看") }
                                        val localDirectory = localRepositoryStore.directoryFor(repo)
                                        val isCloned = localRepositoryStore.isCloned(repo)
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Button(
                                                enabled = !githubBusy && !isCloned && githubPluginReady,
                                                onClick = {
                                                    val savedToken = tokenVault.read()
                                                    if (savedToken.isNullOrBlank()) {
                                                        githubMessage = "Token 不存在，请重新连接 GitHub。"
                                                    } else scope.launch {
                                                        githubBusy = true
                                                        githubMessage = "正在克隆 ${repo.fullName}…"
                                                        try {
                                                            val cloned = localRepositoryStore.clone(repo, savedToken)
                                                            githubMessage = "克隆成功：${cloned.absolutePath}"
                                                        } catch (e: Exception) {
                                                            githubMessage = e.message ?: "克隆失败"
                                                        } finally { githubBusy = false }
                                                    }
                                                }
                                            ) { Text(if (isCloned) "已克隆" else "克隆到手机") }
                                            if (isCloned) {
                                                OutlinedButton(onClick = {
                                                    browsingDirectory = localDirectory
                                                    browsingFiles = localRepositoryStore.listFiles(localDirectory)
                                                }) { Text("查看文件") }
                                                OutlinedButton(onClick = {
                                                    exportDirectory = localDirectory
                                                    exportLauncher.launch("${repo.name}-source.zip")
                                                }) { Text("导出 ZIP") }
                                            }
                                        }
                                        if (isCloned) {
                                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                                    OutlinedButton(enabled = !githubBusy, onClick = {
                                                        scope.launch {
                                                            githubBusy = true
                                                            try {
                                                                gitStatusDirectory = localDirectory
                                                                gitStatusReport = gitOperations.status(localDirectory)
                                                                showGitStatusDialog = true
                                                            } catch (e: Exception) {
                                                                githubMessage = e.message ?: "读取 Git 状态失败"
                                                            } finally { githubBusy = false }
                                                        }
                                                    }) { Text("Git 状态 / Diff") }
                                                    Button(enabled = !githubBusy, onClick = {
                                                        commitDirectory = localDirectory
                                                        commitMessage = ""
                                                        commitAuthorName = githubAccount?.name.orEmpty()
                                                        commitAuthorEmail = githubAccount?.login?.let { "$it@users.noreply.github.com" }.orEmpty()
                                                        showCommitDialog = true
                                                    }) { Text("Commit") }
                                                }
                                                OutlinedButton(enabled = !githubBusy && githubPluginReady, onClick = {
                                                    pushDirectory = localDirectory
                                                    showPushDialog = true
                                                }) { Text("Push 到 GitHub") }
                                            }
                                        }
                                        if (isCloned) {
                                            Text("本地路径：${localDirectory.absolutePath}", style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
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
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            pluginRows.forEach { item ->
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
                        InfoCard("GitHub 账号", if (githubAccount == null) "未连接" else "已连接：@${githubAccount!!.login}")
                        Button(onClick = { tokenInput = ""; showTokenDialog = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (githubAccount == null) "连接 GitHub" else "管理 GitHub Token")
                        }
                        InfoCard("Token 安全", "使用 Android Keystore 的 AES-GCM 加密，密钥不离开系统安全存储。")
                        InfoCard("更新源", "GitHub Releases")
                        InfoCard("仓库", "${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}")
                        InfoCard("安全", "自动发布附带 SHA-256；校验失败或缺少摘要时拒绝安装")
                    }
                }
            }
        }

        if (showGitStatusDialog && gitStatusReport != null) {
            val report = gitStatusReport!!
            AlertDialog(
                onDismissRequest = { showGitStatusDialog = false },
                title = { Text("Git 状态 · ${report.branch}") },
                text = {
                    Column(
                        modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("已暂存 ${report.staged} · 未暂存 ${report.unstaged} · 未跟踪 ${report.untracked}",
                            style = MaterialTheme.typography.bodySmall)
                        if (report.isClean) {
                            Text("工作区干净，没有未提交的更改。")
                        } else {
                            report.changes.forEach { change ->
                                Column {
                                    Text(change.path, style = MaterialTheme.typography.bodyMedium)
                                    Text(change.state, style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary)
                                }
                                HorizontalDivider()
                            }
                            if (report.diffPreview.isNotBlank()) {
                                Text("Diff 预览", fontWeight = FontWeight.SemiBold)
                                Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.small) {
                                    Text(report.diffPreview, modifier = Modifier.fillMaxWidth().padding(8.dp),
                                        style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showGitStatusDialog = false }) { Text("关闭") } },
                dismissButton = {
                    TextButton(onClick = {
                        val directory = gitStatusDirectory
                        showGitStatusDialog = false
                        if (directory != null) {
                            commitDirectory = directory
                            commitMessage = ""
                            commitAuthorName = githubAccount?.name.orEmpty()
                            commitAuthorEmail = githubAccount?.login?.let { "$it@users.noreply.github.com" }.orEmpty()
                            showCommitDialog = true
                        }
                    }, enabled = !report.isClean) { Text("提交更改") }
                }
            )
        }

        if (showCommitDialog && commitDirectory != null) {
            AlertDialog(
                onDismissRequest = { showCommitDialog = false },
                title = { Text("创建本地 Commit") },
                text = {
                    Column(
                        modifier = Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("将当前仓库中的新增、修改和删除文件全部暂存并提交。此操作只创建本地提交，不会推送到 GitHub。")
                        OutlinedTextField(
                            value = commitMessage, onValueChange = { commitMessage = it },
                            modifier = Modifier.fillMaxWidth(), label = { Text("提交信息") },
                            placeholder = { Text("例如：Update README") }
                        )
                        OutlinedTextField(
                            value = commitAuthorName, onValueChange = { commitAuthorName = it },
                            modifier = Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text("提交者名称") }
                        )
                        OutlinedTextField(
                            value = commitAuthorEmail, onValueChange = { commitAuthorEmail = it },
                            modifier = Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text("提交者邮箱") }
                        )
                    }
                },
                confirmButton = {
                    TextButton(enabled = !githubBusy && commitMessage.isNotBlank() && commitAuthorName.isNotBlank() && commitAuthorEmail.contains('@'), onClick = {
                        val directory = commitDirectory ?: return@TextButton
                        scope.launch {
                            githubBusy = true
                            githubMessage = "正在创建本地 Commit…"
                            try {
                                val hash = gitOperations.commit(directory, commitMessage, commitAuthorName, commitAuthorEmail)
                                githubMessage = "Commit 成功：$hash"
                                showCommitDialog = false
                                gitStatusReport = gitOperations.status(directory)
                            } catch (e: Exception) {
                                githubMessage = e.message ?: "Commit 失败"
                            } finally { githubBusy = false }
                        }
                    }) { Text(if (githubBusy) "提交中…" else "创建 Commit") }
                },
                dismissButton = { TextButton(onClick = { showCommitDialog = false }) { Text("取消") } }
            )
        }

        if (showPushDialog && pushDirectory != null) {
            val directory = pushDirectory!!
            AlertDialog(
                onDismissRequest = { if (!githubBusy) showPushDialog = false },
                title = { Text("推送到 GitHub") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val branch = runCatching { org.eclipse.jgit.api.Git.open(directory).use { it.repository.branch } }.getOrDefault("未知")
                        Text("仓库：${directory.name}")
                        Text("当前分支：$branch")
                        Text("目标：origin/$branch")
                        Text("将当前分支的本地提交推送到 GitHub。不会强制推送，也不会自动覆盖远程提交。")
                        Text("如果 GitHub 上有本地尚未包含的提交，推送会被拒绝；请等待后续 Fetch/Pull 功能，或先使用其他 Git 客户端同步。",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                        Text("需要 GitHub Token 具有该仓库 Contents: Read and write 权限。",
                            style = MaterialTheme.typography.bodySmall)
                    }
                },
                confirmButton = {
                    TextButton(enabled = !githubBusy, onClick = {
                        val savedToken = tokenVault.read()
                        if (savedToken.isNullOrBlank()) {
                            githubMessage = "没有找到已保存的 GitHub Token，请重新连接。"
                            showPushDialog = false
                        } else {
                            scope.launch {
                                githubBusy = true
                                githubMessage = "正在推送到 GitHub…"
                                try {
                                    val result = gitOperations.push(directory, savedToken)
                                    githubMessage = "Push 成功：${result.branch} → origin/${result.branch}\n${result.updates.joinToString("\n")}"
                                    showPushDialog = false
                                } catch (e: Exception) {
                                    githubMessage = e.message ?: "Push 失败"
                                } finally { githubBusy = false }
                            }
                        }
                    }) { Text(if (githubBusy) "推送中…" else "确认 Push") }
                },
                dismissButton = {
                    TextButton(enabled = !githubBusy, onClick = { showPushDialog = false }) { Text("取消") }
                }
            )
        }

        if (showTokenDialog) {
            AlertDialog(
                onDismissRequest = { showTokenDialog = false },
                title = { Text("连接 GitHub") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("输入 GitHub Personal Access Token。请先启用 GitHub Integration 并授权网络访问、GitHub 访问。建议使用 Fine-grained token，并授予所需仓库 Metadata: Read-only 和 Contents: Read and write 权限（Read 用于克隆，Write 用于 Push）。")
                        OutlinedTextField(
                            value = tokenInput, onValueChange = { tokenInput = it },
                            modifier = Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text("GitHub Token") }, placeholder = { Text("github_pat_…") },
                            visualTransformation = PasswordVisualTransformation()
                        )
                        if (githubMessage.isNotBlank()) Text(githubMessage, color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall)
                    }
                },
                confirmButton = {
                    TextButton(enabled = !githubBusy && tokenInput.isNotBlank() && githubPluginReady, onClick = {
                        val candidate = tokenInput.trim()
                        scope.launch {
                            githubBusy = true
                            githubMessage = "正在验证 GitHub Token…"
                            try {
                                val api = GitHubApi(candidate)
                                val verifiedAccount = api.getAccount()
                                val loadedRepositories = api.getRepositories()
                                tokenVault.save(candidate)
                                githubAccount = verifiedAccount
                                githubRepos = loadedRepositories
                                githubMessage = "连接成功：@${verifiedAccount.login}，已读取 ${githubRepos.size} 个仓库"
                                tokenInput = ""
                                showTokenDialog = false
                            } catch (e: Exception) {
                                githubMessage = e.message ?: "连接 GitHub 失败"
                            } finally { githubBusy = false }
                        }
                    }) { Text(if (githubBusy) "验证中…" else "验证并连接") }
                },
                dismissButton = { TextButton(onClick = { showTokenDialog = false }) { Text("取消") } }
            )
        }

        browsingDirectory?.let { directory ->
            AlertDialog(
                onDismissRequest = { browsingDirectory = null },
                title = { Text("本地仓库文件") },
                text = {
                    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(directory.absolutePath, style = MaterialTheme.typography.labelSmall)
                        Text("共 ${browsingFiles.size} 个文件（最多显示 500 个）", style = MaterialTheme.typography.labelSmall)
                        browsingFiles.forEach { file ->
                            Text(file.relativeTo(directory).invariantSeparatorsPath,
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { browsingDirectory = null }) { Text("关闭") } }
            )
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
