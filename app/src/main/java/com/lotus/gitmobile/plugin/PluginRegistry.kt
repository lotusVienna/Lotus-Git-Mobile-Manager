package com.lotus.gitmobile.plugin

import com.lotus.gitmobile.pluginapi.LotusPlugin
import com.lotus.gitmobile.pluginapi.PluginContext
import com.lotus.gitmobile.pluginapi.PluginDescriptor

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
        require(plugin.id.isNotBlank()) { "Plugin id cannot be blank" }
        require(!plugins.containsKey(plugin.id)) { "Duplicate plugin id: ${plugin.id}" }
        plugins[plugin.id] = plugin
    }

    fun all(): List<Pair<PluginDescriptor, Boolean>> =
        plugins.values.map {
            PluginDescriptor(it.id, it.displayName, it.version, it.description) to enabled.contains(it.id)
        }

    fun setEnabled(id: String, value: Boolean) {
        val plugin = requireNotNull(plugins[id]) { "Unknown plugin: $id" }
        if (value && enabled.add(id)) plugin.onEnable(context)
        if (!value && enabled.remove(id)) plugin.onDisable()
    }
}
