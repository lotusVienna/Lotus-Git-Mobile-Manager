package com.lotus.gitmobile.git

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.api.MergeResult
import org.eclipse.jgit.api.errors.GitAPIException
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider
import org.eclipse.jgit.transport.RefSpec
import java.io.File

/** Local Git engine. Repositories are stored in the app-private files directory. */
class GitRepositoryManager(context: Context) {
    private val root = File(context.filesDir, "git-repositories").apply { mkdirs() }

    data class LocalRepository(
        val name: String,
        val fullName: String,
        val directory: File,
        val currentBranch: String
    )

    data class RepositoryStatus(
        val branch: String,
        val clean: Boolean,
        val staged: List<String>,
        val changed: List<String>,
        val untracked: List<String>,
        val branches: List<String>
    )

    suspend fun clone(fullName: String, cloneUrl: String, token: String): LocalRepository = withContext(Dispatchers.IO) {
        require(token.isNotBlank()) { "GitHub Token 不存在，请先连接 GitHub。" }
        val parts = fullName.split('/')
        require(parts.size == 2 && parts.all { it.isNotBlank() && it !in listOf(".", "..") }) { "仓库名称无效：$fullName" }
        val target = File(File(root, parts[0]), parts[1])
        if (File(target, ".git").exists()) throw IllegalStateException("仓库已经克隆：$fullName")
        if (target.exists() && target.listFiles()?.isNotEmpty() == true) throw IllegalStateException("目标目录已存在且不为空：${target.absolutePath}")
        target.parentFile?.mkdirs()
        try {
            Git.cloneRepository()
                .setURI(cloneUrl)
                .setDirectory(target)
                .setCredentialsProvider(credentials(token))
                .setCloneAllBranches(true)
                .call().use { git ->
                    LocalRepository(parts[1], fullName, target, git.repository.branch ?: "HEAD")
                }
        } catch (e: Exception) {
            target.deleteRecursively()
            throw GitOperationException("克隆失败：${friendlyMessage(e)}", e)
        }
    }

    suspend fun listLocal(): List<LocalRepository> = withContext(Dispatchers.IO) {
        if (!root.exists()) return@withContext emptyList()
        root.walkTopDown().filter { it.isDirectory && File(it, ".git").isDirectory }
            .mapNotNull { dir ->
                runCatching {
                    Git.open(dir).use { git ->
                        val relative = dir.relativeTo(root).invariantSeparatorsPath
                        LocalRepository(dir.name, relative, dir, git.repository.branch ?: "HEAD")
                    }
                }.getOrNull()
            }.toList().sortedBy { it.fullName.lowercase() }
    }

    suspend fun status(directory: File): RepositoryStatus = withContext(Dispatchers.IO) {
        open(directory).use { git ->
            val status = git.status().call()
            RepositoryStatus(
                branch = git.repository.branch ?: "HEAD",
                clean = status.isClean,
                staged = (status.added + status.changed + status.removed).sorted(),
                changed = (status.modified + status.missing).sorted(),
                untracked = status.untracked.sorted(),
                branches = git.branchList().call().map { it.name.removePrefix("refs/heads/") }.sorted()
            )
        }
    }

    suspend fun fetch(directory: File, token: String): String = withContext(Dispatchers.IO) {
        open(directory).use { git ->
            git.fetch().setRemote("origin").setCredentialsProvider(credentials(token)).call()
            "Fetch 完成"
        }
    }

    suspend fun pull(directory: File, token: String): String = withContext(Dispatchers.IO) {
        open(directory).use { git ->
            val result = git.pull().setRemote("origin").setCredentialsProvider(credentials(token)).call()
            when {
                result.isSuccessful -> if (result.mergeResult?.mergeStatus == MergeResult.MergeStatus.ALREADY_UP_TO_DATE) "Pull 完成：已经是最新版本" else "Pull 完成：已更新本地仓库"
                else -> "Pull 未完成：${result.mergeResult?.mergeStatus ?: "请检查本地修改或远程冲突"}"
            }
        }
    }

    suspend fun push(directory: File, token: String): String = withContext(Dispatchers.IO) {
        open(directory).use { git ->
            val results = git.push().setRemote("origin").setRefSpecs(RefSpec("HEAD:refs/heads/${git.repository.branch}"))
                .setCredentialsProvider(credentials(token)).call().toList()
            val rejected = results.flatMap { it.remoteUpdates }.filter { it.status.name.contains("REJECT") || it.status.name.contains("ERROR") }
            if (rejected.isNotEmpty()) throw IllegalStateException("Push 被远程拒绝：${rejected.joinToString { "${it.remoteName}: ${it.status}" }}")
            "Push 完成"
        }
    }

    suspend fun commit(directory: File, message: String, authorName: String, authorEmail: String): String = withContext(Dispatchers.IO) {
        require(message.isNotBlank()) { "请输入 Commit 信息。" }
        open(directory).use { git ->
            git.add().addFilepattern(".").call()
            val status = git.status().call()
            if (status.isClean) return@withContext "没有可提交的文件变更"
            git.commit().setMessage(message.trim())
                .setAuthor(authorName.ifBlank { "LGM User" }, authorEmail.ifBlank { "lgm-user@users.noreply.github.com" })
                .setCommitter(authorName.ifBlank { "LGM User" }, authorEmail.ifBlank { "lgm-user@users.noreply.github.com" })
                .call()
            "Commit 成功：${message.trim()}"
        }
    }

    suspend fun createBranch(directory: File, name: String): String = withContext(Dispatchers.IO) {
        val cleanName = name.trim()
        require(cleanName.isNotBlank()) { "请输入分支名称。" }
        open(directory).use { git ->
            git.branchCreate().setName(cleanName).call()
            git.checkout().setName(cleanName).call()
            "已创建并切换到分支：$cleanName"
        }
    }

    suspend fun checkout(directory: File, name: String): String = withContext(Dispatchers.IO) {
        open(directory).use { git ->
            val status = git.status().call()
            if (!status.isClean) throw IllegalStateException("工作区有未提交修改，请先 Commit 或处理变更后再切换分支。")
            git.checkout().setName(name).call()
            "已切换到分支：$name"
        }
    }

    private fun open(directory: File): Git {
        if (!File(directory, ".git").isDirectory) throw IllegalStateException("本地 Git 仓库不存在或已损坏。")
        return Git.open(directory)
    }

    private fun credentials(token: String) = UsernamePasswordCredentialsProvider("x-access-token", token)

    private fun friendlyMessage(error: Throwable): String {
        val message = generateSequence(error) { it.cause }.mapNotNull { it.message }.firstOrNull().orEmpty()
        return when {
            message.contains("not authorized", true) || message.contains("authentication", true) -> "认证失败，请检查 Token 权限"
            message.contains("not found", true) -> "仓库不存在或 Token 无权访问"
            message.contains("already exists", true) -> message
            else -> message.ifBlank { error.javaClass.simpleName }
        }
    }
}

class GitOperationException(message: String, cause: Throwable? = null) : Exception(message, cause)
