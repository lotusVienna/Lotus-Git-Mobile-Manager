package com.lotus.gitmobile.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lotus.gitmobile.AppModel
import com.lotus.gitmobile.data.Project
import com.lotus.gitmobile.git.GitEngine
import java.io.File

@Composable
fun HomeTab(model: AppModel, onOpen: (Project) -> Unit, onGoBrowse: () -> Unit) {
    var showRegister by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("我的仓库", style = MaterialTheme.typography.headlineSmall)
        if (model.accounts.isEmpty()) {
            InfoCard("还没有 GitHub 账号", "先到“账号”页添加账号（Personal Access Token），再到“在线”页克隆仓库。")
        } else if (model.projects.isEmpty()) {
            InfoCard("还没有仓库", "到“在线”页浏览你的 GitHub 仓库并克隆到手机，或登记手机上已有的仓库文件夹。")
        }
        model.projects.forEach { project -> ProjectCard(project, onClick = { onOpen(project) }) }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onGoBrowse) { Text("浏览在线仓库") }
            OutlinedButton(onClick = { showRegister = true }) { Text("登记本地文件夹") }
        }
    }

    if (showRegister) RegisterLocalDialog(model, onDismiss = { showRegister = false })
}

@Composable
private fun ProjectCard(project: Project, onClick: () -> Unit) {
    val branch = GitEngine.quickBranch(project.dir)
    Card(Modifier.fillMaxWidth().clickable { onClick() }) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(project.name, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Text(project.modeText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
            Text("${project.owner}/${project.repo} · @${project.account}", style = MaterialTheme.typography.bodySmall)
            when {
                branch == null -> NoteText("路径缺失或不是 Git 仓库：${project.path}", isError = true)
                branch != project.branch -> NoteText("当前分支：$branch（非登记分支 ${project.branch}）", isError = true)
                else -> NoteText("分支：$branch")
            }
        }
    }
}

@Composable
fun RegisterLocalDialog(model: AppModel, onDismiss: () -> Unit) {
    var path by remember { mutableStateOf("") }
    var account by remember { mutableStateOf(model.accounts.firstOrNull()?.login ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("登记本地仓库") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("填写手机上已有的 Git 仓库文件夹路径。路径在应用目录之外时，需要先在“设置”里授权“所有文件访问”。")
                OutlinedTextField(
                    value = path, onValueChange = { path = it },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("文件夹路径") },
                    placeholder = { Text("/storage/emulated/0/Lotus/repo") }
                )
                FolderPickButton(model, "选择仓库文件夹") { path = it }
                if (model.accounts.size > 1) {
                    Text("仓库所属账号不在列表里时，使用这个账号的授权：", style = MaterialTheme.typography.bodySmall)
                    model.accounts.forEach { a ->
                        if (a.login == account) Button(onClick = { account = a.login }) { Text(a.login) }
                        else OutlinedButton(onClick = { account = a.login }) { Text(a.login) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = path.isNotBlank() && !model.busy, onClick = {
                val dir = File(path.trim().trim('"'))
                onDismiss()
                model.launchBusy("正在登记…") {
                    model.checkPathAllowed(dir)
                    val origin = GitEngine.quickOrigin(dir)
                        ?: throw IllegalStateException("没有找到 Git 仓库或 origin 地址：${dir.absolutePath}")
                    val parsed = GitEngine.parseGitHubUrl(origin)
                        ?: throw IllegalStateException("origin 不是 GitHub 仓库地址：$origin")
                    if (model.findProject(parsed.first, parsed.second) != null) {
                        throw IllegalStateException("这个仓库已经登记过了")
                    }
                    val acct = model.findAccount(parsed.first) ?: model.findAccount(account)
                        ?: throw IllegalStateException("请先在“账号”页添加账号")
                    val info = runCatching { model.api(acct.login).repository(parsed.first, parsed.second) }.getOrNull()
                    val project = model.registerLocal(acct, parsed.first, parsed.second, dir, info?.defaultBranch ?: "")
                    model.say("已登记：${project.name}")
                }
            }) { Text("登记") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
