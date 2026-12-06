package com.lotus.gitmobile.github

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.lib.PersonIdent
import org.eclipse.jgit.diff.DiffFormatter
import java.io.ByteArrayOutputStream
import java.io.File

/** Local Git status, diff summary and commit operations. No network calls are made here. */
class GitOperations {
    data class Change(val path: String, val state: String)
    data class StatusReport(
        val branch: String,
        val changes: List<Change>,
        val staged: Int,
        val unstaged: Int,
        val untracked: Int,
        val diffPreview: String
    ) {
        val isClean: Boolean get() = changes.isEmpty()
    }

    suspend fun status(directory: File): StatusReport = withContext(Dispatchers.IO) {
        open(directory).use { git ->
            val status = git.status().call()
            val changes = linkedMapOf<String, String>()
            status.added.forEach { changes[it] = "已暂存新增" }
            status.changed.forEach { changes[it] = "已暂存修改" }
            status.removed.forEach { changes[it] = "已暂存删除" }
            status.modified.forEach { changes[it] = "已修改" }
            status.missing.forEach { changes[it] = "已删除" }
            status.untracked.forEach { changes[it] = "未跟踪" }
            status.conflicting.forEach { changes[it] = "冲突" }
            val branch = git.repository.branch ?: "HEAD"
            val diffOutput = ByteArrayOutputStream()
            DiffFormatter(diffOutput).use { formatter ->
                formatter.setRepository(git.repository)
                formatter.setDetectRenames(true)
                git.diff().call().forEach { formatter.format(it) }
                git.diff().setCached(true).call().forEach { formatter.format(it) }
            }
            val diffText = diffOutput.toString(Charsets.UTF_8.name()).let {
                if (it.length > 12_000) it.take(12_000) + "\n\n…Diff 内容过长，已截断…" else it
            }
            StatusReport(
                branch = branch,
                changes = changes.entries.sortedBy { it.key }.map { Change(it.key, it.value) },
                staged = status.added.size + status.changed.size + status.removed.size,
                unstaged = status.modified.size + status.missing.size,
                untracked = status.untracked.size,
                diffPreview = diffText
            )
        }
    }

    suspend fun commit(
        directory: File,
        message: String,
        authorName: String,
        authorEmail: String
    ): String = withContext(Dispatchers.IO) {
        require(message.isNotBlank()) { "请填写提交信息" }
        require(authorName.isNotBlank()) { "请填写提交者名称" }
        require(authorEmail.contains('@')) { "请填写有效的提交者邮箱" }
        open(directory).use { git ->
            val before = git.status().call()
            require(!before.isClean) { "工作区没有可提交的更改" }
            // Stage additions/modifications and tracked updates/deletions.
            git.add().addFilepattern(".").call()
            git.add().setUpdate(true).addFilepattern(".").call()
            val result = git.commit()
                .setMessage(message.trim())
                .setAuthor(PersonIdent(authorName.trim(), authorEmail.trim()))
                .setCommitter(PersonIdent(authorName.trim(), authorEmail.trim()))
                .call()
            result.name.take(10)
        }
    }

    private fun open(directory: File): Git {
        require(directory.isDirectory && File(directory, ".git").exists()) { "本地 Git 仓库不存在" }
        return try { Git.open(directory) } catch (error: Exception) {
            throw IllegalStateException("无法打开本地 Git 仓库：${error.message}", error)
        }
    }
}
