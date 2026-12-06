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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.lotus.gitmobile.plugin.PluginManager
import com.lotus.gitmobile.github.GitHubApi
import com.lotus.gitmobile.github.GitHubAccount
import com.lotus.gitmobile.github.GitHubRepository
import com.lotus.gitmobile.security.TokenVault
import com.lotus.gitmobile.git.GitRepositoryManager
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
    val pluginManager = remember { PluginManager(context, "1.3.0") }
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
    val gitManager = remember { GitRepositoryManager(context) }
    var localGitRepos by remember { mutableStateOf<List<GitRepositoryManager.LocalRepository>>(emptyList()) }
    var selectedLocalRepo by remember { mutableStateOf<GitRepositoryManager.LocalRepository?>(null) }
    var localGitMessage by remember { mutableStateOf("") }
    var localGitBusy by remember { mutableStateOf(false) }
    var localGitStatus by remember { mutableStateOf<GitRepositoryManager.RepositoryStatus?>(null) }
    var commitMessageInput by remember { mutableStateOf("") }
    var branchNameInput by remember { mutableStateOf("") }
    var showCommitDialog by remember { mutableStateOf(false) }
    var showBranchDialog by remember { mutableStateOf(false) }
    val githubPluginReady = pluginManager.all().firstOrNull { it.id == "com.lotus.plugin.github" }?.let { plugin ->
        plugin.state == PluginState.ENABLED &&
            plugin.grantedPermissions.contains("network.access") &&
            plugin.grantedPermissions.contains("github.access")
    } == true

    LaunchedEffect(Unit) {
        localGitRepos = gitManager.listLocal()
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
                                        OutlinedButton(
                                            enabled = !localGitBusy && githubPluginReady && localGitRepos.none { it.fullName.equals(repo.fullName, true) },
                                            onClick = {
                                                val token = tokenVault.read()
                                                if (token.isNullOrBlank()) {
                                                    githubMessage = "请先连接 GitHub。"
                                                } else scope.launch {
                                                    localGitBusy = true
                                                    localGitMessage = "正在克隆 ${repo.fullName}…"
                                                    try {
                                                        gitManager.clone(repo.fullName, repo.cloneUrl, token)
                                                        localGitRepos = gitManager.listLocal()
                                                        localGitMessage = "克隆完成：${repo.fullName}"
                                                    } catch (e: Exception) {
                                                        localGitMessage = e.message ?: "克隆失败"
                                                    } finally { localGitBusy = false }
                                                }
                                            }
                                        ) { Text(if (localGitBusy) "处理中…" else if (localGitRepos.any { it.fullName.equals(repo.fullName, true) }) "已克隆" else "克隆到手机") }
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text("本地 Git 仓库", style = MaterialTheme.typography.titleLarge)
                            Text("仓库存储在 LGM 应用私有目录中；卸载应用会删除这些本地仓库。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (localGitMessage.isNotBlank()) Text(localGitMessage, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                            if (localGitRepos.isEmpty()) InfoCard("尚无本地仓库", "从上方 GitHub 仓库点击“克隆到手机”开始。")
                            localGitRepos.forEach { localRepo ->
                                Card(Modifier.fillMaxWidth()) {
                                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                        Text(localRepo.fullName, fontWeight = FontWeight.SemiBold)
                                        Text("当前分支：${localRepo.currentBranch}", style = MaterialTheme.typography.bodySmall)
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                            OutlinedButton(enabled = !localGitBusy, onClick = {
                                                selectedLocalRepo = localRepo
                                                scope.launch {
                                                    localGitBusy = true
                                                    try { localGitStatus = gitManager.status(localRepo.directory); localGitMessage = "工作区状态已刷新" }
                                                    catch (e: Exception) { localGitMessage = e.message ?: "读取状态失败" }
                                                    finally { localGitBusy = false }
                                                }
                                            }) { Text("状态") }
                                            OutlinedButton(enabled = !localGitBusy, onClick = {
                                                val token = tokenVault.read()
                                                if (token.isNullOrBlank()) localGitMessage = "GitHub Token 不存在，请重新连接。"
                                                else scope.launch { localGitBusy = true; try { localGitMessage = gitManager.fetch(localRepo.directory, token); localGitRepos = gitManager.listLocal() } catch (e: Exception) { localGitMessage = e.message ?: "Fetch 失败" } finally { localGitBusy = false } }
                                            }) { Text("Fetch") }
                                            OutlinedButton(enabled = !localGitBusy, onClick = {
                                                val token = tokenVault.read()
                                                if (token.isNullOrBlank()) localGitMessage = "GitHub Token 不存在，请重新连接。"
                                                else scope.launch { localGitBusy = true; try { localGitMessage = gitManager.pull(localRepo.directory, token); localGitRepos = gitManager.listLocal() } catch (e: Exception) { localGitMessage = e.message ?: "Pull 失败" } finally { localGitBusy = false } }
                                            }) { Text("Pull") }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            OutlinedButton(enabled = !localGitBusy, onClick = { selectedLocalRepo = localRepo; commitMessageInput = ""; showCommitDialog = true }) { Text("Commit") }
                                            OutlinedButton(enabled = !localGitBusy, onClick = {
                                                val token = tokenVault.read()
                                                if (token.isNullOrBlank()) localGitMessage = "GitHub Token 不存在，请重新连接。"
                                                else scope.launch { localGitBusy = true; try { localGitMessage = gitManager.push(localRepo.directory, token) } catch (e: Exception) { localGitMessage = e.message ?: "Push 失败" } finally { localGitBusy = false } }
                                            }) { Text("Push") }
                                            OutlinedButton(enabled = !localGitBusy, onClick = {
                                                selectedLocalRepo = localRepo
                                                branchNameInput = ""
                                                scope.launch {
                                                    localGitBusy = true
                                                    try { localGitStatus = gitManager.status(localRepo.directory); showBranchDialog = true }
                                                    catch (e: Exception) { localGitMessage = e.message ?: "读取分支失败" }
                                                    finally { localGitBusy = false }
                                                }
                                            }) { Text("分支") }
                                        }
                                        if (selectedLocalRepo?.directory == localRepo.directory && localGitStatus != null) {
                                            val st = localGitStatus!!
                                            Text(if (st.clean) "工作区干净" else "存在未提交修改", color = if (st.clean) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary)
                                            Text("已暂存：${st.staged.size} · 已修改：${st.changed.size} · 未跟踪：${st.untracked.size}", style = MaterialTheme.typography.bodySmall)
                                            Text("本地分支：${st.branches.joinToString()}", style = MaterialTheme.typography.bodySmall)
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

        if (showTokenDialog) {
            AlertDialog(
                onDismissRequest = { showTokenDialog = false },
                title = { Text("连接 GitHub") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("输入 GitHub Personal Access Token。请先启用 GitHub Integration 并授权网络访问、GitHub 访问。建议使用 Fine-grained token，并授予所需仓库 Metadata: Read 权限。")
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

        if (showCommitDialog && selectedLocalRepo != null) {
            AlertDialog(
                onDismissRequest = { showCommitDialog = false },
                title = { Text("Commit · ${selectedLocalRepo!!.fullName}") },
                text = {
                    OutlinedTextField(value = commitMessageInput, onValueChange = { commitMessageInput = it },
                        modifier = Modifier.fillMaxWidth(), label = { Text("提交说明") }, placeholder = { Text("例如：Update README") })
                },
                confirmButton = {
                    TextButton(enabled = !localGitBusy && commitMessageInput.isNotBlank(), onClick = {
                        val repo = selectedLocalRepo!!
                        val account = githubAccount
                        scope.launch {
                            localGitBusy = true
                            try {
                                localGitMessage = gitManager.commit(repo.directory, commitMessageInput,
                                    account?.name.orEmpty(), account?.let { "${it.login}@users.noreply.github.com" }.orEmpty())
                                localGitStatus = gitManager.status(repo.directory)
                                localGitRepos = gitManager.listLocal()
                                showCommitDialog = false
                            } catch (e: Exception) { localGitMessage = e.message ?: "Commit 失败" }
                            finally { localGitBusy = false }
                        }
                    }) { Text(if (localGitBusy) "提交中…" else "提交") }
                },
                dismissButton = { TextButton(onClick = { showCommitDialog = false }) { Text("取消") } }
            )
        }
        if (showBranchDialog && selectedLocalRepo != null) {
            AlertDialog(
                onDismissRequest = { showBranchDialog = false },
                title = { Text("分支管理 · ${selectedLocalRepo!!.fullName}") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("当前分支：${selectedLocalRepo!!.currentBranch}")
                        localGitStatus?.branches?.forEach { branch ->
                            OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = !localGitBusy, onClick = {
                                val repo = selectedLocalRepo!!
                                scope.launch {
                                    localGitBusy = true
                                    try { localGitMessage = gitManager.checkout(repo.directory, branch); localGitRepos = gitManager.listLocal(); localGitStatus = gitManager.status(repo.directory); showBranchDialog = false }
                                    catch (e: Exception) { localGitMessage = e.message ?: "切换分支失败" }
                                    finally { localGitBusy = false }
                                }
                            }) { Text("切换到 $branch") }
                        }
                        OutlinedTextField(value = branchNameInput, onValueChange = { branchNameInput = it },
                            modifier = Modifier.fillMaxWidth(), label = { Text("新分支名称") }, singleLine = true)
                    }
                },
                confirmButton = {
                    TextButton(enabled = !localGitBusy && branchNameInput.isNotBlank(), onClick = {
                        val repo = selectedLocalRepo!!
                        scope.launch {
                            localGitBusy = true
                            try { localGitMessage = gitManager.createBranch(repo.directory, branchNameInput); localGitRepos = gitManager.listLocal(); localGitStatus = gitManager.status(repo.directory); showBranchDialog = false }
                            catch (e: Exception) { localGitMessage = e.message ?: "创建分支失败" }
                            finally { localGitBusy = false }
                        }
                    }) { Text("创建并切换") }
                },
                dismissButton = { TextButton(onClick = { showBranchDialog = false }) { Text("关闭") } }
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
