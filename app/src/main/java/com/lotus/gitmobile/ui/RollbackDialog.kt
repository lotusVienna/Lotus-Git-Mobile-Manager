package com.lotus.gitmobile.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lotus.gitmobile.AppModel
import com.lotus.gitmobile.data.Project
import com.lotus.gitmobile.ops.RollbackSession

@Composable
fun RollbackDialog(model: AppModel, project: Project, onClose: () -> Unit) {
    val session = remember { RollbackSession(model, project) }

    AlertDialog(
        onDismissRequest = { if (!session.working) onClose() },
        title = { Text("回滚版本：${project.name}") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (session.step) {
                    RollbackSession.Step.LOADING -> {
                        Text("正在读取线上版本…")
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    RollbackSession.Step.PICK -> {
                        Text("选择要回滚到的版本。比它更高的版本会被清理（Release 和 Tag），分支也会回退到它。", style = MaterialTheme.typography.bodyMedium)
                        if (session.error.isNotBlank()) NoteText(session.error, isError = true)
                        session.versions.take(30).forEach { v ->
                            Card(Modifier.fillMaxWidth().clickable { session.pick(v) }) {
                                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(v.tag.name, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                    Text("选择", color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                    RollbackSession.Step.CONFIRM -> {
                        val target = session.target
                        Text("将回滚到：${target?.tag?.name ?: ""}", fontWeight = FontWeight.Bold)
                        NoteText(
                            "将永久删除 ${session.higher.size} 个更高版本的 Release 和 Tag：" +
                                session.higher.joinToString("、") { it.tag.name },
                            isError = true
                        )
                        NoteText("远程分支 ${project.branch} 会被强制回退到该版本，之后的提交将从分支上移除。分支回退可能触发该分支上的构建。此操作不可撤销。", isError = true)
                        OutlinedTextField(
                            value = session.confirmText, onValueChange = { session.confirmText = it },
                            modifier = Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text("输入 ${session.expectedWord} 确认") }
                        )
                        if (session.error.isNotBlank()) NoteText(session.error, isError = true)
                    }
                    RollbackSession.Step.RUN, RollbackSession.Step.DONE -> {
                        LogBox(session.log)
                        if (session.working) LinearProgressIndicator(Modifier.fillMaxWidth())
                        if (session.error.isNotBlank()) NoteText(session.error, isError = true)
                        if (session.success) Text("回滚完成", fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        confirmButton = {
            when (session.step) {
                RollbackSession.Step.CONFIRM -> TextButton(
                    enabled = !session.working && session.confirmText == session.expectedWord,
                    onClick = { session.run() }
                ) { Text("确认回滚") }
                RollbackSession.Step.RUN -> TextButton(enabled = false, onClick = { }) { Text("处理中…") }
                else -> TextButton(enabled = !session.working, onClick = onClose) { Text("关闭") }
            }
        },
        dismissButton = {
            if (session.step == RollbackSession.Step.CONFIRM) {
                TextButton(enabled = !session.working, onClick = { session.back() }) { Text("重新选择") }
            }
        }
    )
}
