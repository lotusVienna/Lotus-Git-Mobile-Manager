package com.lotus.gitmobile.data

import java.io.File

/**
 * 让手机相册/媒体库不要扫描仓库里的图片（设计稿、素材等）。
 * 做法：在仓库根目录放一个空的 .nomedia 文件——系统媒体扫描会跳过这个文件夹及其所有子文件夹。
 * 同时把 .nomedia 写进 .git/info/exclude（只在本机生效的忽略列表），所以它不会出现在“变化”里，也不会被提交到 GitHub。
 * 放在应用私有目录里的仓库本来就不会被相册扫描，这个对外部目录和自定义路径才有意义。
 */
object MediaGuard {
    private const val ENTRY = ".nomedia"
    private const val MARKER = "# LotusGit：对手机相册隐藏仓库里的图片"

    fun hide(dir: File) {
        runCatching {
            if (!File(dir, ".git").exists()) return
            val nomedia = File(dir, ENTRY)
            if (nomedia.exists()) return           // 已有（可能是仓库自带的），不动它
            nomedia.createNewFile()
            val info = File(dir, ".git/info")
            info.mkdirs()
            val exclude = File(info, "exclude")
            val text = if (exclude.exists()) exclude.readText() else ""
            if (text.lines().none { it.trim() == ENTRY }) {
                val prefix = if (text.isEmpty() || text.endsWith("\n")) "" else "\n"
                exclude.appendText(prefix + MARKER + "\n" + ENTRY + "\n")
            }
        }
    }

    /** 只清理我们自己加的（有标记行）；仓库自带的 .nomedia 不会被删除。 */
    fun unhide(dir: File) {
        runCatching {
            val exclude = File(dir, ".git/info/exclude")
            if (!exclude.isFile) return
            val lines = exclude.readLines()
            if (lines.none { it.trim() == MARKER }) return
            File(dir, ENTRY).delete()
            val kept = lines.filterNot { it.trim() == MARKER || it.trim() == ENTRY }
            exclude.writeText(kept.joinToString("\n") + "\n")
        }
    }
}
