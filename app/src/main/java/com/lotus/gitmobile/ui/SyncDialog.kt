package com.lotus.gitmobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lotus.gitmobile.AppModel
import com.lotus.gitmobile.data.Project
import com.lotus.gitmobile.ops.SyncSession

@Composable
fun SyncDialog(model: AppModel, project: Project, onClose: () -> Unit) {
    val session = remember { SyncSession(model, project) }

    AlertDialog(
        onDismissRequest = { if (!session.working) onClose() },
        title = { Text("同步远程：${project.name}") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (session.step) {
                    SyncSession.Step.LOADING -> {
                        Text("正在获取远程最新状态…")
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    SyncSession.Step.CHOOSE -> {
                        if (session.repoMissing) {
                            NoteText("手机上没有这个仓库（${project.path} 不存在，或不是 Git 仓库）。可以从 GitHub 重新克隆。", isError = true)
                        } else {
                            Text("当前分支：${session.branch}", fontWeight = FontWeight.SemiBold)
                            when {
                                session.behind < 0 -> NoteText("无法比较（可能是新分支，远程还没有它）。")
                                session.behind == 0 && session.ahead == 0 -> Text("本地提交和远程一致。")
                                else -> {
                                    if (session.behind > 0) NoteText("远程比手机新 ${session.behind} 个提交（在别处推送过）。", isError = true)
                                    if (session.ahead > 0) NoteText("手机上有 ${session.ahead} 个提交还没有推送。", isError = true)
                                }
                            }
                            if (session.dirtyCount > 0) NoteText("有 ${session.dirtyCount} 个文件的修改还没有提交。", isError = true)
                            if (session.fetchNote.isNotBlank()) NoteText("获取远程信息失败，以下数据可能不是最新：${session.fetchNote}", isError = true)
                        }
                        if (session.error.isNotBlank()) NoteText(session.error, isError = true)

                        if (!session.repoMissing) {
                            Button(
                                enabled = session.behind != 0 && !session.working,
                                onClick = { session.pull() },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("拉取远程更新（保留本地提交）") }
                            if (session.dirtyCount > 0) NoteText("有未提交的修改时不能拉取，请先发布（提交），或选择下面的重新克隆。")
                        }

                        if (!session.confirming) {
                            OutlinedButton(onClick = {
                                if (session.repoMissing) session.reclone() else session.confirming = true
                            }, modifier = Modifier.fillMaxWidth()) {
                                Text(if (session.repoMissing) "从 GitHub 克隆" else "重新克隆（丢弃本地，完全以远程为准）")
                            }
                        } else {
                            NoteText("将用 GitHub 上的内容替换整个文件夹，手机上未提交的修改和未推送的提交都会丢失，无法找回。先克隆到临时文件夹，成功后才替换。", isError = true)
                            OutlinedTextField(
                                value = session.confirmText, onValueChange = { session.confirmText = it },
                                modifier = Modifier.fillMaxWidth(), singleLine = true,
                                label = { Text("输入仓库名 ${project.repo} 确认") }
                            )
                        }
                    }
                    SyncSession.Step.RUN, SyncSession.Step.DONE -> {
                        LogBox(session.log)
                        if (session.working) LinearProgressIndicator(Modifier.fillMaxWidth())
                        if (session.error.isNotBlank()) NoteText(session.error, isError = true)
                        if (session.success) Text("完成", fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        confirmButton = {
            when {
                session.step == SyncSession.Step.CHOOSE && session.confirming -> TextButton(
                    enabled = !session.working && session.confirmText == project.repo,
                    onClick = { session.reclone() }
                ) { Text("确认重新克隆") }
                session.step == SyncSession.Step.RUN -> TextButton(enabled = false, onClick = { }) { Text("处理中…") }
                else -> TextButton(enabled = !session.working, onClick = onClose) { Text("关闭") }
            }
        },
        dismissButton = {
            if (session.step == SyncSession.Step.CHOOSE && session.confirming) {
                TextButton(onClick = { session.confirming = false; session.confirmText = "" }) { Text("返回") }
            }
        }
    )
}
