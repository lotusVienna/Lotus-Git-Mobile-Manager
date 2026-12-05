package com.lotus.gitmobile.plugin
import com.lotus.gitmobile.pluginapi.*

class GitWorkspacePlugin : LotusPlugin {
    override val manifest = PluginManifest(
        "com.lotus.plugin.git-workspace", "Git Workspace", "1.0.0",
        "本地仓库与 Git 工作区基础能力", author = "Lotus",
        permissions = listOf(PluginPermission.REPOSITORY_READ, PluginPermission.REPOSITORY_WRITE, PluginPermission.FILE_IMPORT)
    )
    override fun onEnable(context: PluginContext) {}
}
class GitHubPlugin : LotusPlugin {
    override val manifest = PluginManifest(
        "com.lotus.plugin.github", "GitHub Integration", "1.0.0",
        "GitHub 仓库与 Releases 集成基础模块", author = "Lotus",
        permissions = listOf(PluginPermission.NETWORK_ACCESS, PluginPermission.GITHUB_ACCESS)
    )
    override fun onEnable(context: PluginContext) {}
}
