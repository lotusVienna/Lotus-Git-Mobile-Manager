package com.lotus.gitmobile.ops

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lotus.gitmobile.AppModel
import com.lotus.gitmobile.data.Project
import com.lotus.gitmobile.data.SemVer
import com.lotus.gitmobile.git.GitEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 一次发布的完整流程（和电脑版一致的顺序）：
 * 说明/确认 → 选择版本号（仅打 Tag 的仓库）→ 检查文件变化 → 提交信息 → 提交、同步、推送、打 Tag → 跟踪构建。
 */
class PublishSession(private val model: AppModel, val project: Project) {
    enum class Step { INTRO, VERSION, COMMIT, RUN, DONE }

    var step by mutableStateOf(Step.INTRO)
        private set
    var working by mutableStateOf(false)
        private set
    var watching by mutableStateOf(false)
        private set
    var success by mutableStateOf(false)
        private set
    var nothingToPublish by mutableStateOf(false)
        private set

    var error by mutableStateOf("")
    var branch by mutableStateOf("")
        private set
    var notices by mutableStateOf<List<String>>(emptyList())
        private set

    var latestVersion by mutableStateOf("")
        private set
    var suggestedVersion by mutableStateOf("")
        private set
    var versionInput by mutableStateOf("")

    var changes by mutableStateOf<List<GitEngine.FileChange>>(emptyList())
        private set
    var commitMessage by mutableStateOf("")

    var buildSummary by mutableStateOf("")
        private set
    var downloadUrl by mutableStateOf("")
        private set
    val log = mutableStateListOf<String>()

    private var tagName = ""
    private var latestSemVer: SemVer? = null
    private var remoteTagNames: Set<String> = emptySet()
    private var job: Job? = null

    private val dir: File get() = project.dir
    val isTagMode: Boolean get() = !project.isPush

    init {
        val current = GitEngine.quickBranch(dir)
        val list = mutableListOf<String>()
        when {
            current == null -> error = "本地路径不是 Git 仓库：${project.path}"
            current == "(detached)" -> error = "当前不在任何分支上（detached HEAD），请先到“分支”里切换到一个分支。"
            else -> {
                branch = current
                if (current != project.branch) {
                    list += "当前分支（$current）不是登记分支（${project.branch}）。"
                    list += if (isTagMode) {
                        "Tag 会打在 $current 分支的最新提交上；如果构建流程只处理 ${project.branch} 分支，可能不会产出安装包。"
                    } else {
                        "自动构建通常只在 ${project.branch} 分支触发，推送 $current 可能不会构建，也不会生成发布。"
                    }
                }
                if (!File(dir, ".gitignore").exists()) {
                    list += "仓库里没有 .gitignore，会提交文件夹里的所有文件（包括数据库、密钥、缓存）。"
                }
            }
        }
        notices = list
    }

    private fun add(line: String) { log.add(line) }

    /** INTRO → 下一步。 */
    fun continueFromIntro() {
        if (branch.isEmpty() || working) return
        error = ""
        if (isTagMode) {
            work { loadVersions(); step = Step.VERSION }
        } else {
            work { checkChanges() }
        }
    }

    /** VERSION → 检查文件变化。 */
    fun confirmVersion() {
        if (working) return
        val text = versionInput.trim().trimStart('v', 'V')
        val version = SemVer.parse(text)
        if (version == null) { error = "版本号格式错误（应为 1.2.3）"; return }
        val latest = latestSemVer
        if (latest != null && version <= latest) { error = "新版本必须高于线上最新版本 v$latest"; return }
        val tag = "v$version"
        error = ""
        work {
            if (tag in remoteTagNames) throw IllegalStateException("线上已存在 Tag $tag")
            if (GitEngine.hasLocalTag(dir, tag)) throw IllegalStateException("本地已存在 Tag $tag")
            tagName = tag
            checkChanges()
        }
    }

    private suspend fun loadVersions() {
        val tags = model.api(project.account).tags(project.owner, project.repo)
        remoteTagNames = tags.map { it.name }.toSet()
        val latest = tags.mapNotNull { SemVer.parse(it.name) }.maxOrNull()
        latestSemVer = latest
        latestVersion = if (latest != null) "v$latest" else ""
        suggestedVersion = latest?.nextPatch()?.toString() ?: "0.1.0"
        versionInput = suggestedVersion
    }

    private suspend fun checkChanges() {
        val list = GitEngine.changes(dir)
        if (list.isEmpty()) {
            nothingToPublish = true
            error = if (tagName.isNotEmpty()) "没有检测到文件变化，无需发布（刚才选的版本号不会使用）。" else "没有检测到文件变化，无需发布。"
            step = Step.COMMIT
            return
        }
        changes = list
        if (commitMessage.isBlank()) {
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
            commitMessage = if (tagName.isNotEmpty()) "Release ${project.name} $tagName" else "Update ${project.name} $stamp"
        }
        step = Step.COMMIT
    }

    /** 小块的“带忙碌状态”执行，出错时把错误放进 error。 */
    private fun work(block: suspend () -> Unit) {
        working = true
        model.scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "操作失败"
            } finally {
                working = false
            }
        }
    }

    /** COMMIT → 提交、同步、推送、打 Tag、跟踪构建。 */
    fun run() {
        if (working || commitMessage.isBlank() || nothingToPublish) return
        step = Step.RUN
        working = true
        error = ""
        job = model.scope.launch {
            try {
                val account = model.findAccount(project.account)
                val name = account?.name?.ifBlank { project.account } ?: project.account
                val email = account?.email?.ifBlank { "${project.account}@users.noreply.github.com" }
                    ?: "${project.account}@users.noreply.github.com"
                val token = model.requireToken(project.account)

                add("提交 ${changes.size} 个文件的变化…")
                add("已提交 " + GitEngine.commitAll(dir, commitMessage.trim(), name, email))

                add("检查远程是否有新提交…")
                var fetched = true
                try {
                    GitEngine.fetch(dir, token)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    fetched = false
                    add("提示：${e.message}")
                }
                if (fetched) {
                    val state = GitEngine.syncState(dir)
                    if (state != null && state.behind > 0) {
                        add("远程比本地多 ${state.behind} 个提交（可能是构建流程自动写回的版本号），自动同步…")
                        GitEngine.pullRebase(dir, token)
                        add("同步完成")
                    }
                }

                val pushedAt = System.currentTimeMillis() - 60_000
                add("推送 $branch → origin/$branch …")
                GitEngine.pushBranch(dir, token, branch).forEach { add(it) }

                downloadUrl = if (tagName.isNotEmpty()) {
                    add("创建并推送 Tag $tagName …")
                    GitEngine.tagAndPush(dir, token, tagName, "${project.name} $tagName", name, email).forEach { add(it) }
                    "https://github.com/${project.owner}/${project.repo}/releases/tag/$tagName"
                } else {
                    "https://github.com/${project.owner}/${project.repo}/releases/latest"
                }
                add(if (tagName.isNotEmpty()) "$tagName 已推送，GitHub 将开始构建。" else "已推送，GitHub 将自动构建。")
                success = true

                if (project.watch) {
                    watching = true
                    val result = watchBuild(model.api(project.account), project, branch, tagName, pushedAt) { buildSummary = it }
                    watching = false
                    buildSummary = when {
                        result == null -> "等待超时，请稍后在“构建状态”里查看。"
                        result.isSuccess -> "构建成功，可以打开下载页面。"
                        result.isDone -> "构建失败（${runStateText(result)}）：请在“构建状态”里查看详情。"
                        else -> "等待超时，请稍后在“构建状态”里查看。"
                    }
                }
            } catch (e: CancellationException) {
                add("已停止等待，构建仍在 GitHub 上继续。")
                buildSummary = "已停止等待（构建仍在 GitHub 上继续）"
            } catch (e: Exception) {
                error = e.message ?: "发布失败"
                success = false
            } finally {
                working = false
                watching = false
                step = Step.DONE
            }
        }
    }

    /** 只在跟踪构建时可用：停止等待，不影响已经推送的内容。 */
    fun stopWatching() {
        if (watching) job?.cancel()
    }
}
