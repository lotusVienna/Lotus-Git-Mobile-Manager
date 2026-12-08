package com.lotus.gitmobile.ops

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lotus.gitmobile.AppModel
import com.lotus.gitmobile.data.Project
import com.lotus.gitmobile.data.SemVer
import com.lotus.gitmobile.git.GitEngine
import com.lotus.gitmobile.github.GitHubTag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** 回滚到某个版本：回退分支，并清理所有更高版本的 Release 和 Tag。仅适用于打 Tag 的仓库。 */
class RollbackSession(private val model: AppModel, val project: Project) {
    enum class Step { LOADING, PICK, CONFIRM, RUN, DONE }

    data class Version(val semver: SemVer, val tag: GitHubTag)

    var step by mutableStateOf(Step.LOADING)
        private set
    var error by mutableStateOf("")
    var versions by mutableStateOf<List<Version>>(emptyList())
        private set
    var target by mutableStateOf<Version?>(null)
        private set
    var confirmText by mutableStateOf("")
    var working by mutableStateOf(false)
        private set
    var success by mutableStateOf(false)
        private set
    val log = mutableStateListOf<String>()

    val higher: List<Version>
        get() {
            val t = target ?: return emptyList()
            return versions.filter { it.semver > t.semver }
        }

    val expectedWord: String
        get() = "ROLLBACK " + (target?.tag?.name ?: "")

    init {
        load()
    }

    private fun add(line: String) { log.add(line) }

    private fun load() {
        working = true
        model.scope.launch {
            try {
                if (project.isPush) throw IllegalStateException("这个仓库是“自动构建”模式，没有版本 Tag，不支持版本回滚。")
                val current = GitEngine.quickBranch(project.dir)
                    ?: throw IllegalStateException("本地路径不是 Git 仓库：${project.path}")
                if (current != project.branch) {
                    throw IllegalStateException("回滚只能在登记分支（${project.branch}）上进行，当前是 $current。请先切换分支。")
                }
                val dirty = GitEngine.changes(project.dir)
                if (dirty.isNotEmpty()) throw IllegalStateException("有 ${dirty.size} 个文件未提交，请先处理再回滚。")

                val tags = model.api(project.account).tags(project.owner, project.repo)
                val list = tags.mapNotNull { tag -> SemVer.parse(tag.name)?.let { Version(it, tag) } }
                    .sortedByDescending { it.semver }
                if (list.size < 2) throw IllegalStateException("线上版本不足两个，无法回滚。")
                versions = list
                step = Step.PICK
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "读取版本失败"
                step = Step.DONE
            } finally {
                working = false
            }
        }
    }

    fun pick(version: Version) {
        target = version
        confirmText = ""
        error = ""
        if (higher.isEmpty()) {
            error = "这已经是最新版本，没有更高版本需要清理。"
            return
        }
        step = Step.CONFIRM
    }

    fun back() {
        error = ""
        step = Step.PICK
    }

    fun run() {
        val t = target ?: return
        if (working || confirmText != expectedWord) return
        val toRemove = higher
        step = Step.RUN
        working = true
        error = ""
        model.scope.launch {
            try {
                val token = model.requireToken(project.account)
                val api = model.api(project.account)
                val dir = project.dir

                add("获取远程最新状态…")
                GitEngine.fetch(dir, token)
                if (!GitEngine.isAncestorOfRemote(dir, t.tag.sha, project.branch)) {
                    throw IllegalStateException("目标版本的提交不在 ${project.branch} 分支的历史上，拒绝回滚。")
                }
                val sync = GitEngine.syncState(dir)
                if (sync != null && sync.ahead > 0) {
                    throw IllegalStateException("本地有 ${sync.ahead} 个尚未推送的提交，请先推送或处理后再回滚。")
                }

                // 先回退分支：如果分支受保护被拒绝，此时还没有删除任何 Release 或 Tag
                val oldHead = GitEngine.headSha(dir)
                add("回退 ${project.branch} 到 ${t.tag.name} …")
                GitEngine.resetHard(dir, t.tag.sha)
                try {
                    GitEngine.pushBranch(dir, token, project.branch, force = true)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    runCatching { GitEngine.resetHard(dir, oldHead) }
                    throw IllegalStateException("回退远程分支失败（分支可能受保护，或远程有新提交）：${e.message}。没有删除任何 Release 或 Tag。")
                }
                add("远程分支已回退，本地已同步。")

                for (v in toRemove) {
                    try {
                        val id = api.releaseIdByTag(project.owner, project.repo, v.tag.name)
                        if (id != null) {
                            api.deleteRelease(project.owner, project.repo, id)
                            add("已删除 Release：${v.tag.name}")
                        } else {
                            add("${v.tag.name} 没有对应的 Release")
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        add("删除 Release ${v.tag.name} 失败：${e.message}")
                    }
                    try {
                        api.deleteTag(project.owner, project.repo, v.tag.name)
                        add("已删除线上 Tag：${v.tag.name}")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        add("删除 Tag ${v.tag.name} 失败：${e.message}")
                    }
                }
                GitEngine.deleteLocalTags(dir, toRemove.map { it.tag.name })
                add("回滚完成：当前版本 ${t.tag.name}。")
                success = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "回滚失败"
            } finally {
                working = false
                step = Step.DONE
            }
        }
    }
}
