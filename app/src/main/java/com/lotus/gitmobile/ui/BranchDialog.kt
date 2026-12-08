package com.lotus.gitmobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lotus.gitmobile.AppModel
import com.lotus.gitmobile.data.Project
import com.lotus.gitmobile.git.GitEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun BranchDialog(model: AppModel, project: Project, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var branches by remember { mutableStateOf<List<GitEngine.BranchInfo>>(emptyList()) }
    var current by remember { mutableStateOf(GitEngine.quickBranch(project.dir) ?: "") }
    var loading by remember { mutableStateOf(true) }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var info by remember { mutableStateOf("") }
    var newName by remember { mutableStateOf("") }
    var reload by remember { mutableIntStateOf(0) }

    LaunchedEffect(reload) {
        loading = true
        try {
            // 先尽量获取远程分支信息，失败也继续显示本地已有的分支
            try {
                GitEngine.fetch(project.dir, model.requireToken(project.account))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                info = "获取远程分支失败，只显示本地已有的分支：${e.message}"
            }
            branches = GitEngine.branches(project.dir)
            current = GitEngine.quickBranch(project.dir) ?: ""
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "读取分支失败"
        } finally {
            loading = false
        }
    }

    fun act(block: suspend () -> Unit) {
        working = true
        error = ""
        scope.launch {
            try {
                block()
                reload++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "操作失败"
            } finally {
                working = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!working) onClose() },
        title = { Text("切换分支：${project.name}") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NoteText("这个仓库的所有分支共用手机上的同一个文件夹。切换分支会把文件夹里的文件换成该分支的内容；有未提交的修改时会拒绝切换。")
                Text("当前分支：$current    登记分支：${project.branch}", fontWeight = FontWeight.SemiBold)
                if (loading || working) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (info.isNotBlank()) NoteText(info)
                if (error.isNotBlank()) NoteText(error, isError = true)

                branches.forEach { b ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(b.name)
                            val tags = mutableListOf<String>()
                            if (b.name == current) tags += "当前"
                            if (b.name == project.branch) tags += "登记分支"
                            if (!b.isLocal) tags += "仅远程"
                            if (tags.isNotEmpty()) Text(tags.joinToString(" / "), style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary)
                        }
                        if (b.name != current) {
                            OutlinedButton(enabled = !working && !loading, onClick = {
                                act {
                                    GitEngine.checkout(project.dir, b.name, remoteOnly = !b.isLocal)
                                    model.say("已切换到 ${b.name}")
                                }
                            }) { Text("切换") }
                        }
                    }
                }

                OutlinedTextField(
                    value = newName, onValueChange = { newName = it },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("新分支名称（基于当前分支创建）") }
                )
                Button(enabled = !working && !loading && newName.isNotBlank(), onClick = {
                    act {
                        GitEngine.createBranch(project.dir, newName)
                        model.say("已创建并切换到 ${newName.trim()}")
                        newName = ""
                    }
                }) { Text("新建并切换") }
            }
        },
        confirmButton = { TextButton(enabled = !working, onClick = onClose) { Text("关闭") } },
        dismissButton = { TextButton(enabled = !working && !loading, onClick = { reload++ }) { Text("刷新") } }
    )
}
