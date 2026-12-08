package com.lotus.gitmobile.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lotus.gitmobile.BuildConfig
import com.lotus.gitmobile.update.ReleaseInfo
import com.lotus.gitmobile.update.UpdateManager
import kotlinx.coroutines.launch
import java.io.File

/** 应用自更新（沿用原来的 GitHub Releases + SHA-256 校验流程）。 */
@Composable
fun UpdateSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val updater = remember { UpdateManager(context) }
    var status by remember { mutableStateOf("点击下面的按钮检查是否有新版本") }
    var checking by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    var release by remember { mutableStateOf<ReleaseInfo?>(null) }
    var downloadedFile by remember { mutableStateOf<File?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var showInstallPermission by remember { mutableStateOf(false) }

    val installSettingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val file = downloadedFile
        if (file != null && updater.canRequestInstallPackages()) {
            runCatching { updater.install(file) }
                .onFailure { status = "无法启动安装器：${it.message ?: "未知错误"}" }
        } else if (file != null) {
            status = "尚未获得安装授权。请开启允许此来源安装应用，然后点击安装更新。"
        }
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("应用更新", fontWeight = FontWeight.SemiBold)
            Text(status)
            Button(
                enabled = !checking && !downloading,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    scope.launch {
                        checking = true
                        status = "正在检查 GitHub Releases…"
                        try {
                            release = updater.check()
                            status = if (release == null) "当前已是最新版本 ${BuildConfig.VERSION_NAME}" else "发现新版本 ${release!!.versionName}"
                        } catch (e: Exception) {
                            status = e.message ?: "检查更新失败"
                        } finally {
                            checking = false
                        }
                    }
                }
            ) { Text(if (checking) "检查中…" else "检查应用更新") }

            release?.let { latest ->
                Text("新版本：${latest.name}（${latest.versionName}）", fontWeight = FontWeight.Bold)
                val notes = latest.body.lineSequence()
                    .filterNot { it.startsWith("LGM_VERSION_NAME=") || it.startsWith("LGM_SHA256=") }
                    .joinToString("\n").trim()
                if (notes.isNotBlank()) Text(notes.take(240))
                Button(
                    enabled = !downloading,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        scope.launch {
                            downloading = true
                            progress = 0
                            status = "正在下载更新…"
                            try {
                                val file = updater.download(latest) { progress = it }
                                downloadedFile = file
                                status = "下载完成，SHA-256 校验通过"
                                if (updater.canRequestInstallPackages()) updater.install(file) else showInstallPermission = true
                            } catch (e: Exception) {
                                status = e.message ?: "下载失败"
                            } finally {
                                downloading = false
                            }
                        }
                    }
                ) { Text(if (downloading) "下载中 $progress%" else "下载并准备安装") }
                if (downloading) {
                    LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                }
                downloadedFile?.let { file ->
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            if (updater.canRequestInstallPackages()) {
                                runCatching { updater.install(file) }
                                    .onFailure { status = "无法启动安装器：${it.message ?: "未知错误"}" }
                            } else {
                                showInstallPermission = true
                            }
                        }
                    ) { Text("安装已下载的更新") }
                }
            }
        }
    }

    if (showInstallPermission) {
        AlertDialog(
            onDismissRequest = { showInstallPermission = false },
            title = { Text("需要安装授权") },
            text = { Text("Android 要求允许 LotusGit 安装此来源的应用。请在系统设置中开启，然后返回应用点击安装。") },
            confirmButton = {
                TextButton(onClick = {
                    showInstallPermission = false
                    installSettingsLauncher.launch(updater.installPermissionSettingsIntent())
                }) { Text("打开系统设置") }
            },
            dismissButton = { TextButton(onClick = { showInstallPermission = false }) { Text("取消") } }
        )
    }
}
