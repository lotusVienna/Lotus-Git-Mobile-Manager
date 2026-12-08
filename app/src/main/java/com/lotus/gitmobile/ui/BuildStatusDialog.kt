package com.lotus.gitmobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lotus.gitmobile.AppModel
import com.lotus.gitmobile.data.Project
import com.lotus.gitmobile.github.GitHubRun
import com.lotus.gitmobile.ops.formatTime
import com.lotus.gitmobile.ops.runStateText
import kotlinx.coroutines.CancellationException

@Composable
fun BuildStatusDialog(model: AppModel, project: Project, onClose: () -> Unit) {
    val context = LocalContext.current
    var runs by remember { mutableStateOf<List<GitHubRun>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var reload by remember { mutableIntStateOf(0) }

    LaunchedEffect(reload) {
        loading = true
        error = ""
        try {
            runs = model.api(project.account).runs(project.owner, project.repo, 10)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "读取构建记录失败"
        } finally {
            loading = false
        }
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("构建状态：${project.name}") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (error.isNotBlank()) NoteText(error, isError = true)
                if (!loading && error.isBlank() && runs.isEmpty()) NoteText("没有找到构建记录（这个仓库可能没有配置工作流）。")
                runs.forEach { run ->
                    val color = when {
                        run.isSuccess -> Color(0xFF2E7D32)
                        run.isDone -> MaterialTheme.colorScheme.error
                        else -> Color(0xFFEF6C00)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(runStateText(run), color = color, fontWeight = FontWeight.Bold)
                            Text("  ${run.branch}  ${formatTime(run.createdAtMillis)}", style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.weight(1f))
                            TextButton(onClick = { openUrl(context, run.htmlUrl) }) { Text("打开") }
                        }
                        Text(run.title.take(60), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("关闭") } },
        dismissButton = { TextButton(enabled = !loading, onClick = { reload++ }) { Text("刷新") } }
    )
}
