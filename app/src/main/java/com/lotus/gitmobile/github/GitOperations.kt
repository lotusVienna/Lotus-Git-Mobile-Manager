package com.lotus.gitmobile.github

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.lib.PersonIdent
import org.eclipse.jgit.transport.RefSpec
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider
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


    data class PushReport(
        val branch: String,
        val remote: String,
        val updates: List<String>
    )

    /** Pushes only the current local branch to the same branch on origin. Never force-pushes. */
    suspend fun push(directory: File, token: String): PushReport = withContext(Dispatchers.IO) {
        require(token.isNotBlank()) { "GitHub Token 不存在，请重新连接 GitHub。" }
        open(directory).use { git ->
            val repository = git.repository
            val branch = repository.branch
            require(branch.isNotBlank() && branch != "HEAD") { "当前处于 detached HEAD，无法推送。请先切换到本地分支。" }
            val remoteUrl = repository.config.getString("remote", "origin", "url")
                ?: throw IllegalStateException("当前仓库没有配置 origin 远程地址。")
            val normalizedRemote = remoteUrl.removeSuffix(".git")
            require(normalizedRemote.startsWith("https://github.com/", ignoreCase = true) ||
                normalizedRemote.startsWith("http://github.com/", ignoreCase = true) ||
                normalizedRemote.startsWith("git@github.com:", ignoreCase = true) ||
                normalizedRemote.startsWith("ssh://git@github.com/", ignoreCase = true)) {
                "origin 不是 GitHub 仓库地址，已取消推送。"
            }

            val result = try {
                git.push()
                    .setRemote("origin")
                    .setCredentialsProvider(UsernamePasswordCredentialsProvider("x-access-token", token))
                    .setRefSpecs(RefSpec("refs/heads/$branch:refs/heads/$branch"))
                    .setTimeout(45)
                    .call()
            } catch (error: Exception) {
                val detail = error.message.orEmpty()
                val friendly = when {
                    detail.contains("non-fast-forward", ignoreCase = true) || detail.contains("rejected", ignoreCase = true) ->
                        "GitHub 拒绝推送：远程分支可能有新提交。请先 Fetch/Pull 后再尝试。"
                    detail.contains("auth", ignoreCase = true) || detail.contains("not authorized", ignoreCase = true) || detail.contains("401") || detail.contains("403") ->
                        "GitHub 认证或权限不足。请确认 Token 对该仓库具有 Contents: Read and write 权限。"
                    else -> "Push 失败：${detail.ifBlank { error.javaClass.simpleName }}"
                }
                throw IllegalStateException(friendly, error)
            }

            // JGit PushCommand.call() returns an Iterable<PushResult>, not a single PushResult.
            // Collect remote updates from every result before mapping their statuses.
            val updates = result.flatMap { pushResult -> pushResult.remoteUpdates }.map { update ->
                val status = update.status
                val message = update.message.orEmpty()
                when (status) {
                    org.eclipse.jgit.transport.RemoteRefUpdate.Status.OK -> "${update.remoteName}：推送成功"
                    org.eclipse.jgit.transport.RemoteRefUpdate.Status.UP_TO_DATE -> "${update.remoteName}：已经是最新"
                    org.eclipse.jgit.transport.RemoteRefUpdate.Status.REJECTED_NONFASTFORWARD ->
                        throw IllegalStateException("远程分支领先于本地，拒绝非快进推送。请先 Fetch/Pull。")
                    org.eclipse.jgit.transport.RemoteRefUpdate.Status.REJECTED_NODELETE,
                    org.eclipse.jgit.transport.RemoteRefUpdate.Status.REJECTED_REMOTE_CHANGED,
                    org.eclipse.jgit.transport.RemoteRefUpdate.Status.REJECTED_OTHER_REASON ->
                        throw IllegalStateException("GitHub 拒绝推送：${message.ifBlank { status.name }}")
                    else -> "${update.remoteName}：${message.ifBlank { status.name }}"
                }
            }
            PushReport(branch = branch, remote = normalizedRemote, updates = updates)
        }
    }

    private fun open(directory: File): Git {
        require(directory.isDirectory && File(directory, ".git").exists()) { "本地 Git 仓库不存在" }
        return try { Git.open(directory) } catch (error: Exception) {
            throw IllegalStateException("无法打开本地 Git 仓库：${error.message}", error)
        }
    }
}
