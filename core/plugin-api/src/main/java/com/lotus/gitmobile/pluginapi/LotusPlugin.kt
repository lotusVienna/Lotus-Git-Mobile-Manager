package com.lotus.gitmobile.pluginapi

/**
 * Stable entry point for first-party and future plugin modules.
 * Plugins are registered by the host app; this API does not execute downloaded code.
 */
interface LotusPlugin {
    val id: String
    val displayName: String
    val version: String
    val description: String
    fun onEnable(context: PluginContext) {}
    fun onDisable() {}
}

data class PluginContext(
    val appVersion: String,
    val dataDirectory: String
)

enum class PluginState { ENABLED, DISABLED, ERROR }

data class PluginDescriptor(
    val id: String,
    val displayName: String,
    val version: String,
    val description: String,
    val builtIn: Boolean = true
)
