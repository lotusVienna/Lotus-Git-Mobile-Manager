# Build #23 修复记录

根据 GitHub Actions #23 日志，Release Kotlin 编译有三类错误：

1. `PluginConfigStore.getBoolean` 未声明 Boolean 返回类型，与实现冲突。
2. 旧版 `PluginRegistry` 仍引用 `LotusPlugin.id/displayName/version/description`，但 Plugin API 2.0 已统一通过 `manifest` 暴露元数据。
3. 工作流仍生成 `1.0.x` 版本和 `vN` 标签，与插件系统 2.0 的 `1.1.x` 版本线不一致。

本次修复：明确 `getBoolean` 返回 Boolean；将 Registry 改为读取 `plugin.manifest`；将发布版本名和 tag 统一为 `1.1.${BUILD_NUMBER}` 与 `v1.1.${BUILD_NUMBER}`。
