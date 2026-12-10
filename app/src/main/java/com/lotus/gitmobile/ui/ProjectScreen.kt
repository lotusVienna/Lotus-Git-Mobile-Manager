package com.lotus.gitmobile.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.lotus.gitmobile.data.PublishMode
import com.lotus.gitmobile.git.GitEngine
import java.io.File

private enum class ProjectDialog { PUBLISH, BUILD, DOWNLOAD, BRANCH, SYNC, ROLLBACK, SETTINGS, DELETE }

@Composable
fun ProjectScreen(model: AppModel, project: Project, onClose: () -> Unit) {
    var dialog by remember { mutableStateOf<ProjectDialog?>(null) }
    var showFiles by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }

    BackHandler(enabled = showFiles) { showFiles = false }

    if (showFiles) {
        FilesScreen(model, project, onBack = { showFiles = false; tick++ })
        return
    }

    val current = remember(tick, project) { GitEngine.quickBranch(project.dir) }
    val closeDialog: () -> Unit = { dialog = null; tick++ }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = onClose) { Text("← 返回") }
            Text(
                project.name,
                modifier = Modifier.weight(1f).padding(start = 12.dp),
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold
            )
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${project.owner}/${project.repo} · @${project.account}")
                NoteText("路径：${project.path}")
                if (current == null) {
                    NoteText("本地路径缺失或不是 Git 仓库。点“同步远程”可以从 GitHub 重新克隆，或到“项目设置”修改路径。", isError = true)
                } else {
                    NoteText("当前分支：$current    登记分支：${project.branch}", isError = current != project.branch)
                }
                NoteText("发布方式：" + if (project.isPush) "自动构建（推送即构建，不打 Tag、不选版本号）" else "打 Tag 发布（发布时选择版本号）")
            }
        }

        Button(onClick = { dialog = ProjectDialog.PUBLISH }, modifier = Modifier.fillMaxWidth(), enabled = current != null) {
            Text("发布新版本（提交并推送）")
        }
        OutlinedButton(onClick = { dialog = ProjectDialog.BUILD }, modifier = Modifier.fillMaxWidth()) { Text("查看构建状态") }
        OutlinedButton(onClick = { dialog = ProjectDialog.DOWNLOAD }, modifier = Modifier.fillMaxWidth()) { Text("打开 GitHub 下载页面") }
        OutlinedButton(onClick = { dialog = ProjectDialog.BRANCH }, modifier = Modifier.fillMaxWidth(), enabled = current != null) { Text("切换分支") }
        OutlinedButton(onClick = { dialog = ProjectDialog.SYNC }, modifier = Modifier.fillMaxWidth()) { Text("同步远程（拉取更新 / 重新克隆）") }
        OutlinedButton(onClick = { showFiles = true }, modifier = Modifier.fillMaxWidth(), enabled = current != null) { Text("文件（浏览 / 编辑 / 导入）") }
        OutlinedButton(onClick = { dialog = ProjectDialog.ROLLBACK }, modifier = Modifier.fillMaxWidth(), enabled = current != null) { Text("回滚版本并清理所有更高版本") }
        OutlinedButton(onClick = { dialog = ProjectDialog.SETTINGS }, modifier = Modifier.fillMaxWidth()) { Text("项目设置") }
        OutlinedButton(
            onClick = { dialog = ProjectDialog.DELETE },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
        ) { Text("删除仓库（只删记录 / 清除本地）") }
    }

    when (dialog) {
        ProjectDialog.PUBLISH -> PublishDialog(model, project, onClose = closeDialog)
        ProjectDialog.BUILD -> BuildStatusDialog(model, project, onClose = closeDialog)
        ProjectDialog.DOWNLOAD -> DownloadDialog(project, onClose = closeDialog)
        ProjectDialog.BRANCH -> BranchDialog(model, project, onClose = closeDialog)
        ProjectDialog.SYNC -> SyncDialog(model, project, onClose = closeDialog)
        ProjectDialog.ROLLBACK -> RollbackDialog(model, project, onClose = closeDialog)
        ProjectDialog.SETTINGS -> ProjectSettingsDialog(model, project, onClose = closeDialog)
        ProjectDialog.DELETE -> DeleteDialog(model, project, onClose = closeDialog, onDeleted = { dialog = null; onClose() })
        null -> Unit
    }
}

@Composable
private fun DownloadDialog(project: Project, onClose: () -> Unit) {
    val context = LocalContext.current
    val base = "https://github.com/${project.owner}/${project.repo}"
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("打开 GitHub 页面") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { openUrl(context, "$base/releases/latest") }, modifier = Modifier.fillMaxWidth()) { Text("最新发布（下载安装包）") }
                OutlinedButton(onClick = { openUrl(context, "$base/releases") }, modifier = Modifier.fillMaxWidth()) { Text("全部发布版本") }
                OutlinedButton(onClick = { openUrl(context, "$base/actions") }, modifier = Modifier.fillMaxWidth()) { Text("构建记录（Actions）") }
                OutlinedButton(onClick = { openUrl(context, base) }, modifier = Modifier.fillMaxWidth()) { Text("仓库主页") }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("关闭") } }
    )
}

@Composable
private fun ProjectSettingsDialog(model: AppModel, project: Project, onClose: () -> Unit) {
    var mode by remember { mutableStateOf(project.mode) }
    var watch by remember { mutableStateOf(project.watch) }
    var branch by remember { mutableStateOf(project.branch) }
    var path by remember { mutableStateOf(project.path) }
    var message by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("项目设置") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("发布方式", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (mode == PublishMode.PUSH) Button(onClick = { mode = PublishMode.PUSH }) { Text("自动构建") }
                    else OutlinedButton(onClick = { mode = PublishMode.PUSH }) { Text("自动构建") }
                    if (mode == PublishMode.TAG) Button(onClick = { mode = PublishMode.TAG }) { Text("打 Tag") }
                    else OutlinedButton(onClick = { mode = PublishMode.TAG }) { Text("打 Tag") }
                }
                NoteText("自动构建：推送即构建，不打 Tag、不选版本号。打 Tag：发布时先选版本号，推送后打 Tag 触发构建。")
                OutlinedButton(enabled = !model.busy, onClick = {
                    model.launchBusy("正在识别发布方式…") {
                        val detected = model.api(project.account).detectMode(project.owner, project.repo)
                        when (detected) {
                            "Push" -> { mode = PublishMode.PUSH; message = "检测到：推送分支即构建，已选“自动构建”。" }
                            "Tag" -> { mode = PublishMode.TAG; message = "检测到：由 Tag 触发构建，已选“打 Tag”。" }
                            "None" -> message = "没有发现构建工作流，请自行选择。"
                            else -> message = "无法读取工作流，请自行选择。"
                        }
                        Unit
                    }
                }) { Text("根据工作流自动识别") }
                if (message.isNotBlank()) NoteText(message)

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("推送后自动跟踪构建", modifier = Modifier.weight(1f))
                    Switch(checked = watch, onCheckedChange = { watch = it })
                }
                OutlinedTextField(
                    value = branch, onValueChange = { branch = it },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("登记分支（通常是 main）") }
                )
                OutlinedTextField(
                    value = path, onValueChange = { path = it },
                    modifier = Modifier.fillMaxWidth(), label = { Text("本地路径") }
                )
                FolderPickButton(model, "选择仓库文件夹") { path = it }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val dir = File(path.trim().trim('"'))
                try {
                    if (!File(dir, ".git").exists()) throw IllegalStateException("这个路径下没有 .git，未保存。")
                    model.checkPathAllowed(dir)
                    model.updateProject(
                        project,
                        project.copy(mode = mode, watch = watch, branch = branch.trim().ifBlank { "main" }, path = dir.absolutePath)
                    )
                    model.say("项目设置已保存")
                    onClose()
                } catch (e: Exception) {
                    message = e.message ?: "保存失败"
                }
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("取消") } }
    )
}
