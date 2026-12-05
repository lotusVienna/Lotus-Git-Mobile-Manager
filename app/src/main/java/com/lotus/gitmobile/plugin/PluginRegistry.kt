package com.lotus.gitmobile.plugin

import com.lotus.gitmobile.pluginapi.LotusPlugin
import com.lotus.gitmobile.pluginapi.PluginContext
import com.lotus.gitmobile.pluginapi.PluginDescriptor

/** Legacy in-process registry retained for compatibility with older internal callers. */
class PluginRegistry(
    private val context: PluginContext
) {
    private val plugins = linkedMapOf<String, LotusPlugin>()
    private val enabled = mutableSetOf<String>()

    init {
        register(GitWorkspacePlugin())
        register(GitHubPlugin())
    }

    fun register(plugin: LotusPlugin) {
        val id = plugin.manifest.id
        require(id.isNotBlank()) { "Plugin id cannot be blank" }
        require(!plugins.containsKey(id)) { "Duplicate plugin id: $id" }
        plugins[id] = plugin
    }

    fun all(): List<Pair<PluginDescriptor, Boolean>> = plugins.values.map { plugin ->
        val manifest = plugin.manifest
        PluginDescriptor(
            id = manifest.id,
            displayName = manifest.name,
            version = manifest.version,
            description = manifest.description,
            author = manifest.author,
            dependencies = manifest.dependencies,
            permissions = manifest.permissions
        ) to enabled.contains(manifest.id)
    }

    fun setEnabled(id: String, value: Boolean) {
        val plugin = requireNotNull(plugins[id]) { "Unknown plugin: $id" }
        if (value && enabled.add(id)) plugin.onEnable(context)
        if (!value && enabled.remove(id)) plugin.onDisable()
    }
}
