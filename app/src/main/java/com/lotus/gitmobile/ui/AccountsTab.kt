package com.lotus.gitmobile.ui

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
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.lotus.gitmobile.AppModel
import com.lotus.gitmobile.data.Account
import kotlinx.coroutines.launch

@Composable
fun AccountsTab(model: AppModel) {
    var showToken by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Account?>(null) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("GitHub 账号", style = MaterialTheme.typography.headlineSmall)
        NoteText("可以添加多个账号。每个仓库用它所属账号的 Token 推送，不会串号。Token 用 Android Keystore 加密保存。")

        if (model.accounts.isEmpty()) InfoCard("还没有账号", "点击下面的按钮，粘贴 GitHub Personal Access Token。")

        model.accounts.forEach { account ->
            val hasToken = model.vault.has(account.login)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(account.name, fontWeight = FontWeight.SemiBold)
                    Text("@${account.login}", style = MaterialTheme.typography.bodySmall)
                    val count = model.projects.count { it.account.equals(account.login, true) }
                    NoteText(if (hasToken) "Token 已保存 · 已登记 $count 个仓库" else "没有可用的 Token，请更新", isError = !hasToken)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { showToken = true }) { Text("更新 Token") }
                        OutlinedButton(onClick = { removing = account }) { Text("移除") }
                    }
                }
            }
        }

        Button(onClick = { showToken = true }, modifier = Modifier.fillMaxWidth()) { Text("添加账号") }

        InfoCard(
            "怎样创建 Token",
            "GitHub 网页 → Settings → Developer settings → Personal access tokens。\n" +
                "推荐 Classic token 勾选 repo 和 workflow：能读取所有仓库（含私有）、推送、打 Tag、删除 Release。\n" +
                "Fine-grained token 需要给所需仓库 Contents: Read and write、Actions: Read-only、Metadata: Read-only。"
        )
    }

    if (showToken) TokenDialog(model, onDismiss = { showToken = false })

    removing?.let { account ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("移除账号 @${account.login}") },
            text = { Text("只会删除手机上保存的这个账号的 Token 和记录，不会动 GitHub 上的任何东西，也不会删除已克隆的仓库。") },
            confirmButton = {
                TextButton(onClick = {
                    model.removeAccount(account.login)
                    removing = null
                    model.say("已移除 @${account.login}")
                }) { Text("移除") }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("取消") } }
        )
    }
}

@Composable
private fun TokenDialog(model: AppModel, onDismiss: () -> Unit) {
    var token by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!checking) onDismiss() },
        title = { Text("添加 / 更新账号") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("粘贴 GitHub Personal Access Token。验证通过后，账号会自动识别；账号已存在则更新它的 Token。")
                OutlinedTextField(
                    value = token, onValueChange = { token = it },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("GitHub Token") }, placeholder = { Text("ghp_… 或 github_pat_…") },
                    visualTransformation = PasswordVisualTransformation()
                )
                if (error.isNotBlank()) NoteText(error, isError = true)
            }
        },
        confirmButton = {
            TextButton(enabled = token.isNotBlank() && !checking, onClick = {
                val candidate = token.trim()
                checking = true
                error = ""
                model.scope.launch {
                    try {
                        val account = model.addAccount(candidate)
                        model.say("已连接 @${account.login}")
                        onDismiss()
                    } catch (e: Exception) {
                        error = e.message ?: "验证失败"
                    } finally {
                        checking = false
                    }
                }
            }) { Text(if (checking) "验证中…" else "验证并保存") }
        },
        dismissButton = { TextButton(enabled = !checking, onClick = onDismiss) { Text("取消") } }
    )
}
