package com.lotus.gitmobile.git

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eclipse.jgit.api.CreateBranchCommand
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.api.ListBranchCommand
import org.eclipse.jgit.api.RebaseCommand
import org.eclipse.jgit.api.ResetCommand
import org.eclipse.jgit.diff.DiffFormatter
import org.eclipse.jgit.lib.BranchTrackingStatus
import org.eclipse.jgit.lib.PersonIdent
import org.eclipse.jgit.transport.PushResult
import org.eclipse.jgit.transport.RefSpec
import org.eclipse.jgit.transport.RemoteRefUpdate
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider
import java.io.ByteArrayOutputStream
import java.io.File

/** 所有本地 Git 操作（JGit）。需要联网的操作用传入的令牌认证，只推送、不会改写别的东西。 */
object GitEngine {

    data class FileChange(val path: String, val state: String)
    data class BranchInfo(val name: String, val isLocal: Boolean, val isRemote: Boolean)
    data class SyncState(val behind: Int, val ahead: Int)

    private fun credentials(token: String) = UsernamePasswordCredentialsProvider("x-access-token", token)

    private fun open(dir: File): Git {
        if (!dir.isDirectory || !File(dir, ".git").exists()) {
            throw IllegalStateException("这个文件夹不是 Git 仓库：${dir.absolutePath}")
        }
        return Git.open(dir)
    }

    // ---------- 不启动 JGit 的快速读取（界面列表用）----------

    /** 直接读 .git/HEAD，返回当前分支名；不是仓库返回 null，detached 返回 "(detached)"。 */
    fun quickBranch(dir: File): String? {
        val head = File(dir, ".git/HEAD")
        if (!head.isFile) return null
        val line = runCatching { head.readText().trim() }.getOrNull() ?: return null
        return if (line.startsWith("ref: refs/heads/")) line.removePrefix("ref: refs/heads/") else "(detached)"
    }

    /** 直接读 .git/config，返回 origin 的地址。 */
    fun quickOrigin(dir: File): String? {
        val config = File(dir, ".git/config")
        if (!config.isFile) return null
        var inOrigin = false
        for (raw in runCatching { config.readLines() }.getOrDefault(emptyList())) {
            val line = raw.trim()
            if (line.startsWith("[")) {
                inOrigin = line.replace(" ", "").equals("[remote\"origin\"]", ignoreCase = true)
                continue
            }
            if (inOrigin && line.startsWith("url")) {
                val value = line.substringAfter("=", "").trim()
                if (value.isNotEmpty()) return value
            }
        }
        return null
    }

    /** 从 origin 地址里解析出 owner/repo。 */
    fun parseGitHubUrl(url: String): Pair<String, String>? {
        val m = Regex("github\\.com[:/]+([^/\\s]+)/([^/\\s]+?)(?:\\.git)?/?$").find(url.trim()) ?: return null
        return Pair(m.groupValues[1], m.groupValues[2])
    }

    // ---------- 克隆 ----------

    suspend fun clone(url: String, dir: File, token: String, branch: String?) = withContext(Dispatchers.IO) {
        if (dir.exists() && (dir.listFiles()?.isNotEmpty() == true)) {
            throw IllegalStateException("目标文件夹已存在且不为空：${dir.absolutePath}")
        }
        dir.parentFile?.mkdirs()
        try {
            val command = Git.cloneRepository()
                .setURI(url)
                .setDirectory(dir)
                .setCredentialsProvider(credentials(token))
                .setCloneAllBranches(true)
            if (!branch.isNullOrBlank()) command.setBranch(branch)
            command.call().close()
        } catch (error: Exception) {
            dir.deleteRecursively()
            throw IllegalStateException("克隆失败：${friendly(error)}", error)
        }
    }

    // ---------- 状态 / 提交 ----------

    suspend fun changes(dir: File): List<FileChange> = withContext(Dispatchers.IO) {
        open(dir).use { git ->
            val status = git.status().call()
            val map = linkedMapOf<String, String>()
            status.added.forEach { map[it] = "新增" }
            status.changed.forEach { map[it] = "已暂存修改" }
            status.removed.forEach { map[it] = "已暂存删除" }
            status.modified.forEach { map[it] = "修改" }
            status.missing.forEach { map[it] = "删除" }
            status.untracked.forEach { map[it] = "新文件" }
            status.conflicting.forEach { map[it] = "冲突" }
            map.entries.sortedBy { it.key }.map { FileChange(it.key, it.value) }
        }
    }

    suspend fun diffPreview(dir: File): String = withContext(Dispatchers.IO) {
        open(dir).use { git ->
            val out = ByteArrayOutputStream()
            DiffFormatter(out).use { formatter ->
                formatter.setRepository(git.repository)
                formatter.setDetectRenames(true)
                git.diff().call().forEach { formatter.format(it) }
                git.diff().setCached(true).call().forEach { formatter.format(it) }
            }
            val text = out.toString(Charsets.UTF_8.name())
            if (text.length > 12_000) text.take(12_000) + "\n\n…内容过长，已截断…" else text
        }
    }

    /** 暂存全部变化（含删除）并提交，返回提交的短哈希。 */
    suspend fun commitAll(dir: File, message: String, name: String, email: String): String = withContext(Dispatchers.IO) {
        require(message.isNotBlank()) { "请填写提交信息" }
        open(dir).use { git ->
            if (git.status().call().isClean) throw IllegalStateException("没有可提交的变化")
            git.add().addFilepattern(".").call()
            git.add().setUpdate(true).addFilepattern(".").call()
            val ident = PersonIdent(name, email)
            val commit = git.commit().setMessage(message.trim()).setAuthor(ident).setCommitter(ident).call()
            commit.name.take(10)
        }
    }

    suspend fun headSha(dir: File): String = withContext(Dispatchers.IO) {
        open(dir).use { git ->
            git.repository.resolve("HEAD")?.name ?: throw IllegalStateException("仓库还没有任何提交")
        }
    }

    // ---------- 同步 ----------

    suspend fun fetch(dir: File, token: String) = withContext(Dispatchers.IO) {
        try {
            open(dir).use { git ->
                git.fetch().setRemote("origin").setRemoveDeletedRefs(true)
                    .setCredentialsProvider(credentials(token)).call()
            }
            Unit
        } catch (error: Exception) {
            throw IllegalStateException("获取远程信息失败：${friendly(error)}", error)
        }
    }

    /** 当前分支相对远程的落后/领先提交数；没有上游分支返回 null。 */
    suspend fun syncState(dir: File): SyncState? = withContext(Dispatchers.IO) {
        open(dir).use { git ->
            val status = BranchTrackingStatus.of(git.repository, git.repository.branch)
            if (status == null) null else SyncState(status.behindCount, status.aheadCount)
        }
    }

    /** git pull --rebase；有冲突会自动放弃并报错。 */
    suspend fun pullRebase(dir: File, token: String) = withContext(Dispatchers.IO) {
        open(dir).use { git ->
            val result = try {
                git.pull().setRebase(true).setRemote("origin").setCredentialsProvider(credentials(token)).call()
            } catch (error: Exception) {
                runCatching { git.rebase().setOperation(RebaseCommand.Operation.ABORT).call() }
                throw IllegalStateException("同步失败：${friendly(error)}", error)
            }
            if (!result.isSuccessful) {
                runCatching { git.rebase().setOperation(RebaseCommand.Operation.ABORT).call() }
                throw IllegalStateException("同步时出现冲突，已自动放弃同步。请先在电脑上处理冲突。")
            }
        }
    }

    // ---------- 推送 / Tag ----------

    suspend fun pushBranch(dir: File, token: String, branch: String, force: Boolean = false): List<String> =
        withContext(Dispatchers.IO) {
            open(dir).use { git ->
                val results = try {
                    git.push().setRemote("origin")
                        .setRefSpecs(RefSpec("refs/heads/$branch:refs/heads/$branch"))
                        .setForce(force)
                        .setCredentialsProvider(credentials(token))
                        .setTimeout(60)
                        .call()
                } catch (error: Exception) {
                    throw IllegalStateException(pushFailureText(error), error)
                }
                val lines = evaluate(results)
                // 新分支首次推送后，补上上游配置，之后才能显示落后/领先
                val config = git.repository.config
                if (config.getString("branch", branch, "remote") == null) {
                    config.setString("branch", branch, "remote", "origin")
                    config.setString("branch", branch, "merge", "refs/heads/$branch")
                    config.save()
                }
                lines
            }
        }

    suspend fun tagAndPush(dir: File, token: String, tag: String, message: String, name: String, email: String): List<String> =
        withContext(Dispatchers.IO) {
            open(dir).use { git ->
                git.tag().setName(tag).setMessage(message).setAnnotated(true)
                    .setTagger(PersonIdent(name, email)).call()
                val results = try {
                    git.push().setRemote("origin")
                        .setRefSpecs(RefSpec("refs/tags/$tag:refs/tags/$tag"))
                        .setCredentialsProvider(credentials(token))
                        .setTimeout(60)
                        .call()
                } catch (error: Exception) {
                    throw IllegalStateException(pushFailureText(error), error)
                }
                evaluate(results)
            }
        }

    suspend fun hasLocalTag(dir: File, tag: String): Boolean = withContext(Dispatchers.IO) {
        open(dir).use { git -> git.repository.exactRef("refs/tags/$tag") != null }
    }

    suspend fun deleteLocalTags(dir: File, tags: List<String>) = withContext(Dispatchers.IO) {
        if (tags.isEmpty()) return@withContext
        open(dir).use { git ->
            runCatching { git.tagDelete().setTags(*tags.map { "refs/tags/$it" }.toTypedArray()).call() }
        }
        Unit
    }

    // ---------- 分支 ----------

    suspend fun branches(dir: File): List<BranchInfo> = withContext(Dispatchers.IO) {
        open(dir).use { git ->
            val local = git.branchList().call().map { it.name.removePrefix("refs/heads/") }.toSet()
            val remote = git.branchList().setListMode(ListBranchCommand.ListMode.REMOTE).call()
                .map { it.name.removePrefix("refs/remotes/origin/") }
                .filter { it != "HEAD" && !it.startsWith("refs/") }.toSet()
            (local + remote).sorted().map { BranchInfo(it, it in local, it in remote) }
        }
    }

    suspend fun checkout(dir: File, name: String, remoteOnly: Boolean) = withContext(Dispatchers.IO) {
        open(dir).use { git ->
            if (!git.status().call().isClean) {
                throw IllegalStateException("有未提交的修改，请先发布（提交）后再切换分支。")
            }
            if (remoteOnly) {
                git.checkout().setCreateBranch(true).setName(name).setStartPoint("origin/$name")
                    .setUpstreamMode(CreateBranchCommand.SetupUpstreamMode.TRACK).call()
            } else {
                git.checkout().setName(name).call()
            }
        }
        Unit
    }

    suspend fun createBranch(dir: File, name: String) = withContext(Dispatchers.IO) {
        require(name.isNotBlank() && !name.contains(' ')) { "分支名不能为空，也不能包含空格" }
        open(dir).use { git ->
            if (!git.status().call().isClean) {
                throw IllegalStateException("有未提交的修改，请先发布（提交）后再新建分支。")
            }
            git.checkout().setCreateBranch(true).setName(name.trim()).call()
        }
        Unit
    }

    // ---------- 回退 ----------

    suspend fun resetHard(dir: File, sha: String) = withContext(Dispatchers.IO) {
        open(dir).use { git -> git.reset().setMode(ResetCommand.ResetType.HARD).setRef(sha).call() }
        Unit
    }

    /** 某个提交是否在 origin/<branch> 的历史上。 */
    suspend fun isAncestorOfRemote(dir: File, sha: String, branch: String): Boolean = withContext(Dispatchers.IO) {
        open(dir).use { git ->
            val repo = git.repository
            val remoteId = repo.resolve("refs/remotes/origin/$branch") ?: return@use false
            val target = repo.resolve(sha) ?: return@use false
            org.eclipse.jgit.revwalk.RevWalk(repo).use { walk ->
                walk.isMergedInto(walk.parseCommit(target), walk.parseCommit(remoteId))
            }
        }
    }

    // ---------- 内部工具 ----------

    private fun evaluate(results: Iterable<PushResult>): List<String> {
        val lines = mutableListOf<String>()
        for (result in results) {
            for (update in result.remoteUpdates) {
                val detail = update.message.orEmpty()
                when (update.status) {
                    RemoteRefUpdate.Status.OK -> lines += "${update.remoteName}：推送成功"
                    RemoteRefUpdate.Status.UP_TO_DATE -> lines += "${update.remoteName}：已经是最新"
                    RemoteRefUpdate.Status.REJECTED_NONFASTFORWARD ->
                        throw IllegalStateException("远程分支领先于本地，推送被拒绝。请先同步（拉取）后重试。")
                    RemoteRefUpdate.Status.REJECTED_NODELETE,
                    RemoteRefUpdate.Status.REJECTED_REMOTE_CHANGED,
                    RemoteRefUpdate.Status.REJECTED_OTHER_REASON ->
                        throw IllegalStateException("GitHub 拒绝推送：${detail.ifBlank { update.status.name }}")
                    else -> lines += "${update.remoteName}：${detail.ifBlank { update.status.name }}"
                }
            }
        }
        return lines
    }

    private fun pushFailureText(error: Exception): String {
        val detail = friendly(error)
        return when {
            detail.contains("non-fast-forward", true) || detail.contains("rejected", true) ->
                "GitHub 拒绝推送：远程分支可能有新提交，请先同步。"
            detail.contains("not authorized", true) || detail.contains("auth", true) ||
                detail.contains("401") || detail.contains("403") ->
                "GitHub 认证或权限不足：请确认 Token 对该仓库有 Contents 读写权限。"
            else -> "推送失败：$detail"
        }
    }

    private fun friendly(error: Throwable): String {
        val message = generateSequence(error) { it.cause }.mapNotNull { it.message }.firstOrNull().orEmpty()
        return message.ifBlank { error.javaClass.simpleName }
    }
}
