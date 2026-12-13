package com.lotus.gitmobile.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import com.lotus.gitmobile.BuildConfig

@Composable
fun SettingsTab(model: AppModel) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { tick++ }
    val allFiles = remember(tick) { model.hasAllFilesAccess() }

    var mode by remember { mutableStateOf(model.storageMode) }
    var custom by remember { mutableStateOf(model.customRoot) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("设置", style = MaterialTheme.typography.headlineSmall)

        // ---- 存储位置 ----
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("新克隆的仓库放在哪里", fontWeight = FontWeight.SemiBold)
                StorageOption("应用私有目录（默认，最安全，其他应用看不到）", mode == "private") { mode = "private" }
                StorageOption("应用外部目录（USB/文件管理器可访问 Android/data）", mode == "external") { mode = "external" }
                StorageOption("自定义路径（其他编辑器也能改，需要“所有文件访问”授权）", mode == "custom") { mode = "custom" }
                if (mode == "custom") {
                    OutlinedTextField(
                        value = custom, onValueChange = { custom = it },
                        modifier = Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("自定义根文件夹") },
                        placeholder = { Text("/storage/emulated/0/Lotus/repos") }
                    )
                    FolderPickButton(model, "选择文件夹") { custom = it }
                }
                NoteText("仓库会放在 根文件夹/账号名/仓库名。只影响之后新克隆的仓库，已登记的仓库保持原路径。")
                Button(onClick = {
                    if (mode == "custom" && custom.isBlank()) {
                        model.say("请填写自定义根文件夹")
                    } else {
                        model.setStorage(mode, custom)
                        model.say("已保存存储位置")
                    }
                }) { Text("保存存储位置") }
            }
        }

        // ---- 相册 ----
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("对手机相册隐藏仓库里的图片", modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    Switch(checked = model.hideFromGallery, onCheckedChange = { model.updateHideFromGallery(it) })
                }
                NoteText(
                    "开启后，每个仓库文件夹里会放一个 .nomedia 文件，相册和媒体库就不会扫描里面的设计图和素材。" +
                        "这个文件只在手机本地生效（写进了 .git/info/exclude），不会出现在“变化”里，也不会推送到 GitHub。" +
                        "放在应用私有目录的仓库本来就不会被扫描，这个开关主要对外部目录和自定义路径有用。" +
                        "已经被相册收录过的图片，可能要重启手机或清除“相册/媒体存储”缓存后才会消失。"
                )
            }
        }

        // ---- 权限 ----
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("权限检查", fontWeight = FontWeight.SemiBold)
                NoteText(
                    if (allFiles) "所有文件访问：已授权（可以使用自定义路径）"
                    else "所有文件访问：未授权（只能使用应用私有/外部目录；要用自定义路径请授权）",
                    isError = false
                )
                if (!allFiles && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    OutlinedButton(onClick = {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        )
                        runCatching { permissionLauncher.launch(intent) }
                    }) { Text("去授权“所有文件访问”") }
                }
            }
        }

        // ---- 更新 ----
        UpdateSection()

        // ---- 关于 ----
        InfoCard("关于", "LotusGit 手机版 ${BuildConfig.VERSION_NAME}\n更新源：${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}（GitHub Releases，校验 SHA-256 后才会安装）")
    }
}

@Composable
private fun StorageOption(text: String, selected: Boolean, onSelect: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onSelect)
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}
