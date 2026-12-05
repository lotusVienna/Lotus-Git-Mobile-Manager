package com.lotus.gitmobile.plugin

import android.content.Context
import org.json.JSONObject
import com.lotus.gitmobile.pluginapi.*
import java.io.File
import java.util.zip.ZipFile

/** Persistent plugin lifecycle manager. Only trusted host-registered code is executable in v1.1. */
class PluginManager(private val appContext: Context, private val coreVersion: String,
                    private val dataRoot: File = File(appContext.filesDir, "plugins")) {
    private val plugins = linkedMapOf<String, LotusPlugin>()
    private val enabled = linkedSetOf<String>()
    private val errors = mutableMapOf<String, String>()
    private val granted = mutableMapOf<String, MutableSet<String>>()
    private val prefs = appContext.getSharedPreferences("lgm_plugin_manager_v2", Context.MODE_PRIVATE)

    init {
        dataRoot.mkdirs()
        register(GitWorkspacePlugin())
        register(GitHubPlugin())
        restoreEnabled()
    }

    @Synchronized fun register(plugin: LotusPlugin) {
        validateManifest(plugin.manifest)
        require(!plugins.containsKey(plugin.manifest.id)) { "重复的插件 ID：${plugin.manifest.id}" }
        plugins[plugin.manifest.id] = plugin
        granted.getOrPut(plugin.manifest.id) { mutableSetOf() }
            .addAll(prefs.getStringSet("permissions:${plugin.manifest.id}", emptySet()).orEmpty())
    }

    @Synchronized fun all(): List<PluginDescriptor> = plugins.values.map { p ->
        val m = p.manifest
        val state = when {
            errors.containsKey(m.id) -> PluginState.ERROR
            !compatible(m) -> PluginState.INCOMPATIBLE
            enabled.contains(m.id) -> PluginState.ENABLED
            else -> PluginState.DISABLED
        }
        PluginDescriptor(m.id, m.name, m.version, m.description, m.author, true, state,
            m.dependencies, m.permissions, granted[m.id]?.toSet() ?: emptySet(), errors[m.id])
    }

    @Synchronized fun enable(id: String) {
        val p = requireNotNull(plugins[id]) { "未安装插件：$id" }
        require(compatible(p.manifest)) { "插件与当前 LGM Core 版本不兼容" }
        p.manifest.dependencies.filterNot { it.optional }.forEach { dep ->
            val target = plugins[dep.pluginId] ?: error("缺少依赖插件：${dep.pluginId}")
            require(SemVer.satisfies(target.manifest.version, dep.versionRange)) {
                "依赖版本不满足：${dep.pluginId} ${dep.versionRange}"
            }
            require(enabled.contains(dep.pluginId)) { "请先启用依赖插件：${target.manifest.name}" }
        }
        val missing = p.manifest.permissions.map { it.key }.filterNot { granted[id]?.contains(it) == true }
        require(missing.isEmpty()) { "尚未授权权限：${missing.joinToString()}" }
        if (enabled.add(id)) {
            try {
                p.onEnable(contextFor(id))
                errors.remove(id)
                persist()
            } catch (t: Throwable) {
                enabled.remove(id)
                errors[id] = t.message ?: "插件启动失败"
                persist()
                throw IllegalStateException(errors[id], t)
            }
        }
    }

    @Synchronized fun disable(id: String) {
        val p = requireNotNull(plugins[id]) { "未知插件：$id" }
        val dependants = plugins.values.filter { candidate ->
            enabled.contains(candidate.manifest.id) &&
                candidate.manifest.dependencies.any { it.pluginId == id && !it.optional }
        }
        dependants.forEach { disable(it.manifest.id) }
        if (enabled.remove(id)) {
            runCatching { p.onDisable() }.onFailure { errors[id] = it.message ?: "停止失败" }
            persist()
        }
    }

    @Synchronized fun uninstall(id: String, deleteData: Boolean = false) {
        val p = requireNotNull(plugins[id]) { "未知插件：$id" }
        require(!p.manifest.id.startsWith("com.lotus.plugin.")) { "内置插件不能卸载" }
        require(plugins.values.none { candidate ->
            enabled.contains(candidate.manifest.id) &&
                candidate.manifest.dependencies.any { it.pluginId == id && !it.optional }
        }) { "仍有启用中的插件依赖此插件" }
        disable(id)
        plugins.remove(id); granted.remove(id); errors.remove(id)
        if (deleteData) pluginData(id).deleteRecursively()
        persist()
    }

    @Synchronized fun setPermission(id: String, permission: String, allow: Boolean) {
        val p = requireNotNull(plugins[id]) { "未知插件：$id" }
        require(p.manifest.permissions.any { it.key == permission }) { "插件未声明此权限" }
        if (!allow && enabled.contains(id)) disable(id)
        val set = granted.getOrPut(id) { mutableSetOf() }
        if (allow) set.add(permission) else set.remove(permission)
        prefs.edit().putStringSet("permissions:$id", set.toSet()).apply()
    }

    fun config(id: String): PluginConfigStore {
        require(plugins.containsKey(id)) { "未知插件：$id" }
        return JsonPluginConfig(File(pluginData(id), "config.json"))
    }

    /** ZIP package v1: plugin.json validation only; executable code is never dynamically loaded. */
    fun validatePackage(file: File): JSONObject = ZipFile(file).use { zip ->
        val entry = zip.getEntry("plugin.json") ?: error("插件包缺少 plugin.json")
        require(entry.size in 1..65536) { "Manifest 文件大小无效" }
        val json = JSONObject(zip.getInputStream(entry).bufferedReader().use { it.readText() })
        val id = json.getString("id")
        require(id.matches(Regex("[A-Za-z0-9]+(\\.[A-Za-z0-9_-]+)+"))) { "插件 ID 格式无效" }
        require(SemVer.parse(json.getString("version")) != null) { "插件版本必须为 SemVer 格式" }
        require(!plugins.containsKey(id)) { "插件已安装：$id" }
        val min = json.optString("minCoreVersion", "1.1.0")
        require(SemVer.satisfies(coreVersion, ">=$min")) { "需要 LGM Core $min 或更高版本" }
        json
    }

    private fun restoreEnabled() {
        prefs.getStringSet("enabled", emptySet()).orEmpty().forEach { id ->
            if (plugins.containsKey(id)) runCatching { enable(id) }.onFailure {
                errors[id] = it.message ?: "恢复状态失败"
            }
        }
    }
    private fun persist() { prefs.edit().putStringSet("enabled", enabled.toSet()).apply() }
    private fun compatible(m: PluginManifest) =
        SemVer.satisfies(coreVersion, ">=${m.minCoreVersion}") &&
            (m.maxCoreVersion == null || SemVer.satisfies(coreVersion, "<=${m.maxCoreVersion}"))
    private fun validateManifest(m: PluginManifest) {
        require(m.id.matches(Regex("[A-Za-z0-9]+(\\.[A-Za-z0-9_-]+)+"))) { "插件 ID 格式无效" }
        require(SemVer.parse(m.version) != null && SemVer.parse(m.minCoreVersion) != null) {
            "插件版本必须使用 SemVer"
        }
    }
    private fun contextFor(id: String) = PluginContext(coreVersion, pluginData(id).absolutePath,
        config(id), granted[id]?.toSet() ?: emptySet())
    private fun pluginData(id: String) = File(dataRoot, id).apply { mkdirs() }

    private class JsonPluginConfig(private val file: File) : PluginConfigStore {
        private val json = runCatching { if (file.exists()) JSONObject(file.readText()) else JSONObject() }
            .getOrElse { JSONObject() }
        @Synchronized override fun getString(key: String, defaultValue: String) = json.optString(key, defaultValue)
        @Synchronized override fun putString(key: String, value: String) { json.put(key, value); save() }
        @Synchronized override fun getBoolean(key: String, defaultValue: Boolean): Boolean = json.optBoolean(key, defaultValue)
        @Synchronized override fun putBoolean(key: String, value: Boolean) { json.put(key, value); save() }
        private fun save() { file.parentFile?.mkdirs(); file.writeText(json.toString(2)) }
    }
}

object SemVer {
    private val regex = Regex("^(0|[1-9]\\d*)\\.(0|[1-9]\\d*)\\.(0|[1-9]\\d*)(?:-[0-9A-Za-z.-]+)?(?:\\+[0-9A-Za-z.-]+)?$")
    fun parse(value: String): List<Int>? {
        if (!regex.matches(value)) return null
        return value.substringBefore('-').substringBefore('+').split('.').map { it.toInt() }
    }
    fun compare(a: String, b: String): Int {
        val x = parse(a) ?: error("无效版本：$a"); val y = parse(b) ?: error("无效版本：$b")
        for (i in 0..2) if (x[i] != y[i]) return x[i].compareTo(y[i])
        return 0
    }
    fun satisfies(version: String, range: String): Boolean {
        if (range == "*" || range.isBlank()) return true
        return range.split(" ").filter { it.isNotBlank() }.all { token ->
            val op = listOf(">=", "<=", ">", "<", "=").firstOrNull { token.startsWith(it) } ?: "="
            val target = token.removePrefix(op); val c = compare(version, target)
            when (op) { ">=" -> c >= 0; "<=" -> c <= 0; ">" -> c > 0; "<" -> c < 0; else -> c == 0 }
        }
    }
}
