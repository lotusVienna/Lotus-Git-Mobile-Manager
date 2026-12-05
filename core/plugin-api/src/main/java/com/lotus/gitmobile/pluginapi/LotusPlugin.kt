package com.lotus.gitmobile.pluginapi

/** LGM Plugin API v2. Executable third-party plugins will use isolated Android services/IPC. */
interface LotusPlugin {
    val manifest: PluginManifest
    fun onEnable(context: PluginContext) {}
    fun onDisable() {}
}
data class PluginManifest(
    val id: String, val name: String, val version: String, val description: String,
    val author: String = "Unknown", val minCoreVersion: String = "1.1.0",
    val maxCoreVersion: String? = null,
    val dependencies: List<PluginDependency> = emptyList(),
    val permissions: List<PluginPermission> = emptyList()
)
data class PluginDependency(val pluginId: String, val versionRange: String = "*", val optional: Boolean = false)
enum class PluginPermission(val key: String, val label: String, val description: String) {
    REPOSITORY_READ("repository.read", "读取仓库", "读取已授权的本地仓库信息"),
    REPOSITORY_WRITE("repository.write", "修改仓库", "修改仓库文件及 Git 工作区"),
    NETWORK_ACCESS("network.access", "网络访问", "访问网络服务"),
    GITHUB_ACCESS("github.access", "GitHub 访问", "通过 LGM 授权访问 GitHub API"),
    FILE_IMPORT("file.import", "导入文件", "通过系统文件选择器导入文件"),
    NOTIFICATIONS("notifications", "通知", "发送插件相关通知")
}
enum class PluginState { INSTALLED, ENABLED, DISABLED, ERROR, UPDATE_AVAILABLE, INCOMPATIBLE }
interface PluginConfigStore {
    fun getString(key: String, defaultValue: String = ""): String
    fun putString(key: String, value: String)
    fun getBoolean(key: String, defaultValue: Boolean = false): Boolean
    fun putBoolean(key: String, value: Boolean)
}
data class PluginContext(
    val appVersion: String, val dataDirectory: String,
    val config: PluginConfigStore, val grantedPermissions: Set<String>
)
data class PluginDescriptor(
    val id: String, val displayName: String, val version: String, val description: String,
    val author: String = "Unknown", val builtIn: Boolean = false,
    val state: PluginState = PluginState.DISABLED,
    val dependencies: List<PluginDependency> = emptyList(),
    val permissions: List<PluginPermission> = emptyList(),
    val grantedPermissions: Set<String> = emptySet(), val error: String? = null
)
