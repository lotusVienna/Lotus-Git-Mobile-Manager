package com.lotus.gitmobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lotus.gitmobile.AppModel
import com.lotus.gitmobile.data.Project
import com.lotus.gitmobile.git.GitEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** 删除仓库：只删记录，或者连本地文件夹一起清除。两种方式都不会动 GitHub 上的在线仓库。 */
@Composable
fun DeleteDialog(model: AppModel, project: Project, onClose: () -> Unit, onDeleted: () -> Unit) {
    var option by remember { mutableIntStateOf(0) }   // 0 = 选择方式，1 = 只删记录，2 = 清除本地
    var typed by remember { mutableStateOf("") }
    var dirtyCount by remember { mutableIntStateOf(-1) }
    var aheadCount by remember { mutableIntStateOf(-1) }
    var checkError by remember { mutableStateOf("") }
    val exists = File(project.path, ".git").exists()

    LaunchedEffect(option) {
        if (option == 2 && exists) {
            try {
                dirtyCount = GitEngine.changes(project.dir).size
                aheadCount = GitEngine.syncState(project.dir)?.ahead ?: 0
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                checkError = e.message ?: "无法检查本地状态"
            }
        }
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("删除仓库：${project.name}") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NoteText("本地路径：${project.path}")
                NoteText("两种方式都不会动 GitHub 上的在线仓库。")
                when (option) {
                    0 -> {
                        OutlinedButton(onClick = { option = 1 }, modifier = Modifier.fillMaxWidth()) { Text("只删除记录（保留本地文件夹）") }
                        OutlinedButton(onClick = { option = 2 }, modifier = Modifier.fillMaxWidth()) { Text("删除记录并清除本地文件夹（干干净净）") }
                    }
                    1 -> Text("只从列表中移除「${project.name}」，手机上的文件夹原样保留，之后可以重新登记。")
                    else -> {
                        if (!exists) {
                            Text("本地文件夹不存在，将只删除记录。")
                        } else {
                            if (checkError.isNotBlank()) NoteText(checkError, isError = true)
                            if (dirtyCount > 0) NoteText("有 $dirtyCount 个文件的修改还没有提交，删除后无法找回。", isError = true)
                            if (aheadCount > 0) NoteText("有 $aheadCount 个提交还没有推送到 GitHub，删除后无法找回。", isError = true)
                            if (dirtyCount == 0 && aheadCount == 0) NoteText("本地没有未提交或未推送的内容。")
                            Text("将永久删除整个文件夹。输入仓库名 ${project.repo} 确认：", fontWeight = FontWeight.SemiBold)
                            OutlinedTextField(
                                value = typed, onValueChange = { typed = it },
                                modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("仓库名") }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (option) {
                1 -> Button(onClick = {
                    model.removeProjectRecord(project)
                    model.say("已删除记录，本地文件夹保留")
                    onDeleted()
                }) { Text("删除记录") }
                2 -> Button(
                    enabled = !model.busy && (!exists || typed == project.repo),
                    onClick = {
                        val dir = project.dir
                        onClose()
                        model.launchBusy("正在清除本地仓库…") {
                            if (exists) {
                                val target = dir.canonicalFile
                                if (target.parentFile == null || target.path.length < 12) {
                                    throw IllegalStateException("路径过短，拒绝清除：${target.path}")
                                }
                                if (!File(target, ".git").exists()) {
                                    throw IllegalStateException("这个文件夹里没有 .git，为避免误删，拒绝清除。")
                                }
                                val protectedRoots = listOf(
                                    model.registry.storageRoot(), model.registry.privateRoot(),
                                    model.registry.externalRoot(), model.context.filesDir
                                ).map { it.canonicalFile }
                                if (protectedRoots.any { it == target }) {
                                    throw IllegalStateException("这是存放仓库的根文件夹，拒绝清除。")
                                }
                                withContext(Dispatchers.IO) { target.deleteRecursively() }
                                if (target.exists()) {
                                    throw IllegalStateException("文件夹没有删干净（可能有文件被占用），记录已保留。")
                                }
                                // 账号文件夹空了就一并清理
                                val parent = target.parentFile
                                if (parent != null && parent.list()?.isEmpty() == true && protectedRoots.none { it == parent.canonicalFile }) {
                                    parent.delete()
                                }
                            }
                            model.removeProjectRecord(project)
                            model.say("已清除本地文件夹并删除记录")
                            onDeleted()
                        }
                    }
                ) { Text("永久删除") }
                else -> TextButton(onClick = onClose) { Text("取消") }
            }
        },
        dismissButton = {
            if (option != 0) TextButton(onClick = { option = 0; typed = "" }) { Text("上一步") }
        }
    )
}
