package com.lotus.gitmobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lotus.gitmobile.AppModel
import com.lotus.gitmobile.data.Project
import com.lotus.gitmobile.ops.PublishSession

@Composable
fun PublishDialog(model: AppModel, project: Project, onClose: () -> Unit) {
    val session = remember { PublishSession(model, project) }
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = { if (!session.working) onClose() },
        title = { Text("发布：${project.name}") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (session.step) {
                    PublishSession.Step.INTRO -> {
                        Text("发布方式：" + if (project.isPush) "自动构建（不打 Tag，不选版本号）" else "打 Tag 发布（下一步选择版本号）")
                        if (session.branch.isNotEmpty()) {
                            Text("当前分支：${session.branch}", fontWeight = FontWeight.SemiBold)
                            Text("将推送到：origin/${session.branch}")
                        }
                        NoteText("这个仓库的所有分支共用手机上的同一个文件夹，发布的是“当前分支”的内容。要发布别的分支，请先回到项目页点“切换分支”。")
                        session.notices.forEach { NoteText("⚠ $it", isError = true) }
                        if (session.error.isNotBlank()) NoteText(session.error, isError = true)
                        if (session.working) LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    PublishSession.Step.VERSION -> {
                        Text(if (session.latestVersion.isEmpty()) "线上还没有版本 Tag。" else "线上当前最新版本：${session.latestVersion}")
                        OutlinedTextField(
                            value = session.versionInput, onValueChange = { session.versionInput = it },
                            modifier = Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text("新版本号") },
                            supportingText = { Text("默认使用推荐的 ${session.suggestedVersion}（最新版本 +1），也可以手动输入，如 1.3.0") }
                        )
                        if (session.error.isNotBlank()) NoteText(session.error, isError = true)
                        if (session.working) LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    PublishSession.Step.COMMIT -> {
                        if (session.nothingToPublish) {
                            NoteText(session.error, isError = true)
                        } else {
                            Text("检测到 ${session.changes.size} 个文件有变化：", fontWeight = FontWeight.SemiBold)
                            session.changes.take(30).forEach { Text("${it.state}  ${it.path}", style = MaterialTheme.typography.bodySmall) }
                            if (session.changes.size > 30) NoteText("…另有 ${session.changes.size - 30} 个")
                            OutlinedTextField(
                                value = session.commitMessage, onValueChange = { session.commitMessage = it },
                                modifier = Modifier.fillMaxWidth(), label = { Text("提交信息") }
                            )
                        }
                    }
                    PublishSession.Step.RUN, PublishSession.Step.DONE -> {
                        LogBox(session.log)
                        if (session.working) LinearProgressIndicator(Modifier.fillMaxWidth())
                        if (session.buildSummary.isNotBlank()) Text(session.buildSummary, fontWeight = FontWeight.SemiBold)
                        if (session.error.isNotBlank()) NoteText(session.error, isError = true)
                    }
                }
            }
        },
        confirmButton = {
            when (session.step) {
                PublishSession.Step.INTRO -> TextButton(
                    enabled = session.branch.isNotEmpty() && !session.working,
                    onClick = { session.continueFromIntro() }
                ) { Text(if (session.working) "处理中…" else "继续") }
                PublishSession.Step.VERSION -> TextButton(
                    enabled = !session.working && session.versionInput.isNotBlank(),
                    onClick = { session.confirmVersion() }
                ) { Text(if (session.working) "检查中…" else "确定版本号") }
                PublishSession.Step.COMMIT -> {
                    if (session.nothingToPublish) TextButton(onClick = onClose) { Text("关闭") }
                    else TextButton(
                        enabled = !session.working && session.commitMessage.isNotBlank(),
                        onClick = { session.run() }
                    ) { Text("提交并推送") }
                }
                PublishSession.Step.RUN -> {
                    if (session.watching) TextButton(onClick = { session.stopWatching() }) { Text("停止等待") }
                    else TextButton(enabled = false, onClick = { }) { Text("处理中…") }
                }
                PublishSession.Step.DONE -> TextButton(onClick = onClose) { Text("完成") }
            }
        },
        dismissButton = {
            when (session.step) {
                PublishSession.Step.DONE ->
                    if (session.success && session.downloadUrl.isNotEmpty()) {
                        TextButton(onClick = { openUrl(context, session.downloadUrl) }) { Text("打开下载页面") }
                    }
                PublishSession.Step.RUN -> Unit
                else -> TextButton(enabled = !session.working, onClick = onClose) { Text("取消") }
            }
        }
    )
}
