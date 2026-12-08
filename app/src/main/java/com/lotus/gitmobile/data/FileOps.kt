package com.lotus.gitmobile.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipInputStream

/** 仓库工作区里的文件操作：浏览、编辑、导入文件、导入 ZIP。永远不会碰 .git 目录。 */
object FileOps {
    private const val MAX_EDIT_BYTES = 512 * 1024

    data class Entry(val file: File, val isDir: Boolean)

    fun list(dir: File): List<Entry> {
        val children = dir.listFiles() ?: return emptyList()
        return children
            .filter { it.name != ".git" }
            .map { Entry(it, it.isDirectory) }
            .sortedWith(compareBy<Entry> { !it.isDir }.thenBy { it.file.name.lowercase() })
    }

    fun isEditable(file: File): Boolean {
        if (!file.isFile || file.length() > MAX_EDIT_BYTES) return false
        val head = ByteArray(minOf(8000L, file.length()).toInt())
        file.inputStream().use { it.read(head) }
        return head.none { it.toInt() == 0 }
    }

    fun readText(file: File): String = file.readText(Charsets.UTF_8)

    fun writeText(file: File, text: String) {
        file.parentFile?.mkdirs()
        file.writeText(text, Charsets.UTF_8)
    }

    /** 检查名字是否安全（不能带路径分隔符，也不能是 .git）。 */
    fun validName(name: String): Boolean {
        val n = name.trim()
        return n.isNotEmpty() && n != "." && n != ".." && n != ".git" && !n.contains('/') && !n.contains('\\')
    }

    private fun displayName(context: Context, uri: Uri): String {
        var name = ""
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) name = cursor.getString(index).orEmpty()
        }
        return name.ifBlank { "imported-" + System.currentTimeMillis() }
    }

    /** 把选中的文件复制进目录（同名覆盖），返回复制数量。 */
    suspend fun importFiles(context: Context, uris: List<Uri>, dest: File): Int = withContext(Dispatchers.IO) {
        dest.mkdirs()
        var count = 0
        for (uri in uris) {
            val name = displayName(context, uri).substringAfterLast('/')
            if (!validName(name)) continue
            val input = context.contentResolver.openInputStream(uri) ?: continue
            input.use { source -> File(dest, name).outputStream().use { source.copyTo(it) } }
            count++
        }
        count
    }

    /**
     * 把 ZIP 解压进仓库目录（同名覆盖，不删除多余文件）。
     * 如果压缩包里所有内容都在同一个顶层文件夹里（GitHub 下载的源码包就是这样），自动去掉这一层。
     */
    suspend fun importZip(context: Context, uri: Uri, dest: File): Int = withContext(Dispatchers.IO) {
        dest.mkdirs()
        val destCanonical = dest.canonicalFile

        // 第一遍：判断是否有统一的顶层文件夹
        val tops = mutableSetOf<String>()
        var hasRootFile = false
        (context.contentResolver.openInputStream(uri) ?: throw IllegalStateException("无法读取所选 ZIP")).use { raw ->
            ZipInputStream(raw).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val name = entry.name.replace('\\', '/').trimStart('/')
                    if (name.isNotEmpty() && !name.startsWith("__MACOSX/")) {
                        if (name.contains('/')) tops += name.substringBefore('/') else if (!entry.isDirectory) hasRootFile = true
                    }
                    entry = zip.nextEntry
                }
            }
        }
        val strip = tops.size == 1 && !hasRootFile

        // 第二遍：解压
        var count = 0
        (context.contentResolver.openInputStream(uri) ?: throw IllegalStateException("无法读取所选 ZIP")).use { raw ->
            ZipInputStream(raw).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    var name = entry.name.replace('\\', '/').trimStart('/')
                    if (strip && name.contains('/')) name = name.substringAfter('/') else if (strip) name = ""
                    val segments = name.split('/').filter { it.isNotEmpty() }
                    val skip = name.isEmpty() || name.startsWith("__MACOSX/") || segments.any { it == ".git" || it == ".." }
                    if (!skip) {
                        val target = File(dest, segments.joinToString("/"))
                        // 防止 zip-slip：解压结果必须仍在仓库目录内
                        if (!target.canonicalFile.path.startsWith(destCanonical.path + File.separator)) {
                            throw SecurityException("ZIP 里含有不安全的路径：${entry.name}")
                        }
                        if (entry.isDirectory) {
                            target.mkdirs()
                        } else {
                            target.parentFile?.mkdirs()
                            target.outputStream().use { zip.copyTo(it) }
                            count++
                        }
                    }
                    entry = zip.nextEntry
                }
            }
        }
        count
    }
}
