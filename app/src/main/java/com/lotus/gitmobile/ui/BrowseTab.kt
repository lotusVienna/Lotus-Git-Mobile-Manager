package com.lotus.gitmobile.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lotus.gitmobile.AppModel
import com.lotus.gitmobile.data.Project
import com.lotus.gitmobile.git.GitEngine
import com.lotus.gitmobile.github.GitHubRepository
import kotlinx.coroutines.CancellationException
import java.io.File

@Composable
fun BrowseTab(model: AppModel, onOpenProject: (Project) -> Unit) {
    val context = LocalContext.current
    var cloneTarget by remember { mutableStateOf<GitHubRepository?>(null) }
    val accounts = model.accounts

    if (accounts.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("在线仓库", style = MaterialTheme.typography.headlineSmall)
            InfoCard("还没有 GitHub 账号", "先到“账号”页添加账号，才能浏览和克隆你的仓库。")
        }
        return
    }

    // 第一次进入时自动读取第一个账号的仓库
    LaunchedEffect(accounts.size) {
        if (model.browseLogin.isBlank() && !model.browseLoading) model.loadBrowse(accounts.first())
    }

    val search = model.browseSearch
    val filtered = model.browseRepos.filter {
        search.isBlank() || it.fullName.contains(search, ignoreCase = true) || it.description.contains(search, ignoreCase = true)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("在线仓库", style = MaterialTheme.typography.headlineSmall)
                if (accounts.size > 1) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        accounts.forEach { a ->
                            if (a.login.equals(model.browseLogin, true)) {
                                Button(onClick = { }) { Text(a.login) }
                            } else {
                                OutlinedButton(enabled = !model.browseLoading, onClick = { model.loadBrowse(a) }) { Text(a.login) }
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = model.browseSearch, onValueChange = { model.browseSearch = it },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("搜索仓库") }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(enabled = !model.browseLoading, onClick = {
                        val current = model.findAccount(model.browseLogin) ?: accounts.first()
                        model.loadBrowse(current)
                    }) { Text(if (model.browseLoading) "读取中…" else "刷新") }
                    NoteText("共 ${model.browseRepos.size} 个，显示 ${filtered.size} 个")
                }
            }
        }
        items(filtered, key = { it.fullName }) { repo ->
            RepoCard(model, repo, onClone = { cloneTarget = repo }, onOpenProject = onOpenProject, context = context)
        }
    }

    cloneTarget?.let { repo ->
        CloneDialog(model, repo, onDismiss = { cloneTarget = null }, onOpenProject = onOpenProject)
    }
}

@Composable
private fun RepoCard(
    model: AppModel,
    repo: GitHubRepository,
    onClone: () -> Unit,
    onOpenProject: (Project) -> Unit,
    context: android.content.Context
) {
    val registered = model.findProject(repo.owner, repo.name)
    val local = model.browseLocal[(repo.owner + "/" + repo.name).lowercase()]
    val status = when {
        registered != null && File(registered.path).exists() -> "本地存在/已登记"
        registered != null -> "已登记/本地缺失"
        local != null -> "本地存在"
        else -> "仅在线"
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(repo.fullName, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Text(
                    if (repo.isPrivate) "PRIVATE" else "PUBLIC",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary
                )
            }
            if (repo.description.isNotBlank()) Text(repo.description, style = MaterialTheme.typography.bodySmall)
            Text("默认分支：${repo.defaultBranch}  ·  ($status)", style = MaterialTheme.typography.labelMedium,
                color = if (status == "仅在线") MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    registered != null && File(registered.path).exists() ->
                        Button(onClick = { onOpenProject(registered) }) { Text("打开项目") }
                    registered != null ->
                        Button(enabled = !model.busy, onClick = onClone) { Text("重新克隆") }
                    local != null ->
                        Button(enabled = !model.busy, onClick = {
                            model.launchBusy("正在登记…") {
                                val acct = model.findAccount(repo.owner) ?: model.findAccount(model.browseLogin)
                                    ?: throw IllegalStateException("请先添加账号")
                                val project = model.registerLocal(acct, repo.owner, repo.name, local, repo.defaultBranch)
                                model.say("已登记：${project.name}")
                            }
                        }) { Text("登记本地仓库") }
                    else ->
                        Button(enabled = !model.busy, onClick = onClone) { Text("克隆到手机") }
                }
                OutlinedButton(onClick = { openUrl(context, repo.htmlUrl) }) { Text("在 GitHub 查看") }
            }
        }
    }
}

@Composable
private fun CloneDialog(
    model: AppModel,
    repo: GitHubRepository,
    onDismiss: () -> Unit,
    onOpenProject: (Project) -> Unit
) {
    val existing = model.findProject(repo.owner, repo.name)
    var path by remember { mutableStateOf(existing?.path ?: model.defaultPath(repo.owner, repo.name).absolutePath) }
    var branch by remember { mutableStateOf(existing?.branch ?: repo.defaultBranch) }
    var branches by remember { mutableStateOf<List<String>>(emptyList()) }
    var branchLoading by remember { mutableStateOf(true) }

    LaunchedEffect(repo.fullName) {
        try {
            val all = model.api(model.browseLogin).branches(repo.owner, repo.name)
            branches = listOf(repo.defaultBranch) + all.filter { it != repo.defaultBranch }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        } finally {
            branchLoading = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("克隆 ${repo.fullName}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("克隆到手机上的这个文件夹（可以改成别的位置；应用目录之外需要先在“设置”授权“所有文件访问”）：")
                OutlinedTextField(
                    value = path, onValueChange = { path = it },
                    modifier = Modifier.fillMaxWidth(), label = { Text("本地路径") }
                )
                FolderPickButton(model, "选择存放位置（在里面创建 ${repo.name}）") { path = it.trimEnd('/') + "/" + repo.name }
                Text("克隆哪个分支", fontWeight = FontWeight.SemiBold)
                if (branchLoading) NoteText("正在读取分支列表…")
                if (branches.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        branches.take(30).forEach { name ->
                            if (name == branch) Button(onClick = { branch = name }) { Text(name) }
                            else OutlinedButton(onClick = { branch = name }) { Text(name) }
                        }
                    }
                }
                OutlinedTextField(
                    value = branch, onValueChange = { branch = it },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("分支名（默认分支是 ${repo.defaultBranch}，也可以直接输入）") }
                )
                NoteText("所有分支的内容都会下载，克隆后停在你选的分支上；之后可以在项目页“切换分支”。克隆后会读取构建工作流，自动判断发布方式（可在项目设置里改）。")
            }
        },
        confirmButton = {
            TextButton(enabled = path.isNotBlank() && !model.busy, onClick = {
                val dir = File(path.trim().trim('"'))
                val login = model.browseLogin
                val chosen = branch.trim().ifBlank { repo.defaultBranch }
                onDismiss()
                model.launchBusy("正在克隆 ${repo.fullName}…") {
                    model.checkPathAllowed(dir)
                    val acct = model.findAccount(login) ?: throw IllegalStateException("请先选择账号")
                    val project = if (existing != null) {
                        GitEngine.clone(repo.cloneUrl, dir, model.requireToken(acct.login), chosen)
                        existing
                    } else {
                        model.cloneAndRegister(acct, repo, dir, chosen)
                    }
                    model.browseLocal = model.scanLocal()
                    model.say("克隆完成：${project.name}（发布方式：${project.modeText}）")
                    onOpenProject(project)
                }
            }) { Text("开始克隆") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
