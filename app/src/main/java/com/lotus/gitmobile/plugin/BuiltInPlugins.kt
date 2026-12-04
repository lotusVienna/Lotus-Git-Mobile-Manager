package com.lotus.gitmobile.plugin

import com.lotus.gitmobile.pluginapi.LotusPlugin
import com.lotus.gitmobile.pluginapi.PluginContext

class GitWorkspacePlugin : LotusPlugin {
    override val id = "com.lotus.plugin.git-workspace"
    override val displayName = "Git Workspace"
    override val version = "1.0.0"
    override val description = "本地仓库与 Git 工作区基础能力"

    override fun onEnable(context: PluginContext) {}
}

class GitHubPlugin : LotusPlugin {
    override val id = "com.lotus.plugin.github"
    override val displayName = "GitHub Integration"
    override val version = "1.0.0"
    override val description = "GitHub 仓库与 Releases 集成基础模块"

    override fun onEnable(context: PluginContext) {}
}
