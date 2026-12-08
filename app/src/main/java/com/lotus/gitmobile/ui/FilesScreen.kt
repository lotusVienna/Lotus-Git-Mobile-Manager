package com.lotus.gitmobile.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lotus.gitmobile.AppModel
import com.lotus.gitmobile.data.FileOps
import com.lotus.gitmobile.data.Project
import com.lotus.gitmobile.git.GitEngine
import kotlinx.coroutines.CancellationException
import java.io.File

/** 仓库工作区的文件管理：浏览、改文本、新建、导入文件、导入 ZIP，以及查看变化。 */
@Composable
fun FilesScreen(model: AppModel, project: Project, onBack: () -> Unit) {
    val context = LocalContext.current
    val root = project.dir
    var dir by remember { mutableStateOf(root) }
    var tick by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<File?>(null) }
    var newFile by remember { mutableStateOf(false) }
    var newFolder by remember { mutableStateOf(false) }
    var showChanges by remember { mutableStateOf(false) }

    val entries = remember(dir, tick) { FileOps.list(dir) }
    val atRoot = dir.canonicalPath == root.canonicalPath

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            val target = dir
            model.launchBusy("正在导入文件…") {
                val count = FileOps.importFiles(context, uris, target)
                tick++
                model.say("已导入 $count 个文件到 ${target.name}")
            }
        }
    }
    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val target = dir
            model.launchBusy("正在解压 ZIP…") {
                val count = FileOps.importZip(context, uri, target)
                tick++
                model.say("已解压 $count 个文件（同名文件已覆盖）")
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { if (atRoot) onBack() else dir = dir.parentFile ?: root }) {
                    Text(if (atRoot) "← 返回项目" else "← 上一级")
                }
                Text(
                    project.name + (if (atRoot) "" else "/" + dir.relativeTo(root).invariantSeparatorsPath),
                    modifier = Modifier.weight(1f).padding(start = 12.dp),
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold
                )
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { newFile = true }) { Text("新建文件") }
                OutlinedButton(onClick = { newFolder = true }) { Text("新建文件夹") }
                OutlinedButton(onClick = { filePicker.launch(arrayOf("*/*")) }) { Text("导入文件") }
                OutlinedButton(onClick = {
                    zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
                }) { Text("导入 ZIP") }
                OutlinedButton(onClick = { showChanges = true }) { Text("查看变化") }
            }
            NoteText("导入 ZIP 会解压覆盖同名文件（不会删除没有的文件），如果压缩包外面套了一层文件夹会自动去掉。导入后到“发布”提交并推送。")
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (entries.isEmpty()) item { NoteText("这个文件夹是空的。") }
            items(entries, key = { it.file.absolutePath }) { entry ->
                Card(
                    Modifier.fillMaxWidth().clickable {
                        if (entry.isDir) dir = entry.file
                        else if (FileOps.isEditable(entry.file)) editing = entry.file
                        else model.say("这个文件不是文本文件，或者超过 512KB，无法在这里编辑")
                    }
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (entry.isDir) "▸ " + entry.file.name else entry.file.name, modifier = Modifier.weight(1f))
                        if (!entry.isDir) Text(sizeText(entry.file.length()), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }

    editing?.let { file ->
        EditorDialog(model, file, onClose = { editing = null; tick++ })
    }

    if (newFile) {
        NameDialog("新建文件", "文件名（如 notes.txt）", onDismiss = { newFile = false }) { name ->
            if (!FileOps.validName(name)) {
                model.say("文件名不合法")
            } else {
                val f = File(dir, name.trim())
                if (f.exists()) model.say("已存在同名文件") else {
                    runCatching { FileOps.writeText(f, "") }
                    tick++
                    editing = f
                }
            }
        }
    }
    if (newFolder) {
        NameDialog("新建文件夹", "文件夹名", onDismiss = { newFolder = false }) { name ->
            if (!FileOps.validName(name)) model.say("文件夹名不合法")
            else { File(dir, name.trim()).mkdirs(); tick++ }
        }
    }
    if (showChanges) ChangesDialog(project, onClose = { showChanges = false })
}

private fun sizeText(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> "${bytes / (1024 * 1024)} MB"
}

@Composable
private fun NameDialog(title: String, label: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name, onValueChange = { name = it },
                modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text(label) }
            )
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onConfirm(name); onDismiss() }) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun EditorDialog(model: AppModel, file: File, onClose: () -> Unit) {
    val original = remember(file) { runCatching { FileOps.readText(file) }.getOrDefault("") }
    var text by remember(file) { mutableStateOf(original) }
    var confirmDelete by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(file.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp, max = 380.dp),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                )
                if (confirmDelete) {
                    NoteText("确定要删除这个文件吗？", isError = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            file.delete()
                            model.say("已删除 ${file.name}")
                            onClose()
                        }) { Text("确认删除") }
                        OutlinedButton(onClick = { confirmDelete = false }) { Text("取消") }
                    }
                } else {
                    OutlinedButton(onClick = { confirmDelete = true }) { Text("删除文件") }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = text != original, onClick = {
                try {
                    FileOps.writeText(file, text)
                    model.say("已保存 ${file.name}")
                    onClose()
                } catch (e: Exception) {
                    model.say(e.message ?: "保存失败")
                }
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("关闭") } }
    )
}

@Composable
private fun ChangesDialog(project: Project, onClose: () -> Unit) {
    var changes by remember { mutableStateOf<List<GitEngine.FileChange>?>(null) }
    var diff by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var showDiff by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        try {
            changes = GitEngine.changes(project.dir)
            diff = GitEngine.diffPreview(project.dir)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "读取变化失败"
        }
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("文件变化") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (error.isNotBlank()) NoteText(error, isError = true)
                val list = changes
                if (list == null && error.isBlank()) Text("正在读取…")
                if (list != null) {
                    if (list.isEmpty()) Text("没有未提交的变化。")
                    list.forEach { Text("${it.state}  ${it.path}", style = MaterialTheme.typography.bodySmall) }
                    if (list.isNotEmpty() && diff.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("显示 Diff", modifier = Modifier.weight(1f))
                            Switch(checked = showDiff, onCheckedChange = { showDiff = it })
                        }
                        if (showDiff) LogBox(diff.lines())
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("关闭") } }
    )
}
