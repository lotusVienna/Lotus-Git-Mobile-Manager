package com.lotus.gitmobile.ops

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lotus.gitmobile.AppModel
import com.lotus.gitmobile.data.MediaGuard
import com.lotus.gitmobile.data.Project
import com.lotus.gitmobile.git.GitEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 同步远程：在别的设备（电脑/另一台手机）推送过之后，把这台手机的源码更新到最新。
 * 两种方式：拉取更新（保留本地提交），或重新克隆（丢弃本地全部内容，完全以远程为准）。
 */
class SyncSession(private val model: AppModel, val project: Project) {
    enum class Step { LOADING, CHOOSE, RUN, DONE }

    var step by mutableStateOf(Step.LOADING)
        private set
    var working by mutableStateOf(false)
        private set
    var success by mutableStateOf(false)
        private set
    var error by mutableStateOf("")

    var repoMissing by mutableStateOf(false)
        private set
    var branch by mutableStateOf("")
        private set
    /** 落后/领先的提交数；-1 表示无法比较。 */
    var behind by mutableStateOf(-1)
        private set
    var ahead by mutableStateOf(-1)
        private set
    var dirtyCount by mutableStateOf(0)
        private set
    var fetchNote by mutableStateOf("")
        private set

    var confirming by mutableStateOf(false)
    var confirmText by mutableStateOf("")
    val log = mutableStateListOf<String>()

    init {
        load()
    }

    private fun add(line: String) { log.add(line) }

    private fun load() {
        working = true
        model.scope.launch {
            try {
                val dir = project.dir
                if (!File(dir, ".git").exists()) {
                    repoMissing = true
                    step = Step.CHOOSE
                    return@launch
                }
                branch = GitEngine.quickBranch(dir) ?: ""
                try {
                    GitEngine.fetch(dir, model.requireToken(project.account))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    fetchNote = e.message ?: "获取远程信息失败"
                }
                dirtyCount = GitEngine.changes(dir).size
                val state = GitEngine.syncState(dir)
                behind = state?.behind ?: -1
                ahead = state?.ahead ?: -1
                step = Step.CHOOSE
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "读取状态失败"
                step = Step.CHOOSE
            } finally {
                working = false
            }
        }
    }

    /** 拉取远程更新（pull --rebase）。有未提交修改时拒绝，避免弄丢。 */
    fun pull() {
        if (working) return
        step = Step.RUN
        working = true
        error = ""
        model.scope.launch {
            try {
                if (dirtyCount > 0) {
                    throw IllegalStateException("有 $dirtyCount 个文件没有提交。请先发布（提交），或者选择“重新克隆”。")
                }
                val token = model.requireToken(project.account)
                add("拉取远程更新（pull --rebase）…")
                GitEngine.pullRebase(project.dir, token)
                add("已同步到最新。")
                success = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "拉取失败"
            } finally {
                working = false
                step = Step.DONE
            }
        }
    }

    /** 重新克隆：先克隆到临时文件夹，成功后才替换原文件夹；克隆失败不会动原来的内容。 */
    fun reclone() {
        if (working) return
        step = Step.RUN
        working = true
        error = ""
        model.scope.launch {
            try {
                val token = model.requireToken(project.account)
                val target = project.dir.absoluteFile.canonicalFile
                if (target.parentFile == null || target.path.length < 12) {
                    throw IllegalStateException("路径过短，拒绝操作：${target.path}")
                }
                val protectedRoots = listOf(
                    model.registry.storageRoot(), model.registry.privateRoot(),
                    model.registry.externalRoot(), model.context.filesDir
                ).map { it.canonicalFile }
                if (protectedRoots.any { it == target }) throw IllegalStateException("这是存放仓库的根文件夹，拒绝操作。")
                if (target.exists() && !File(target, ".git").exists() && (target.listFiles()?.isNotEmpty() == true)) {
                    throw IllegalStateException("这个文件夹存在，但不是 Git 仓库，为避免误删，拒绝操作。")
                }
                model.checkPathAllowed(target)

                val tmp = File(target.parentFile, target.name + ".reclone-tmp")
                withContext(Dispatchers.IO) { if (tmp.exists()) tmp.deleteRecursively() }
                val url = "https://github.com/${project.owner}/${project.repo}.git"

                add("克隆到临时文件夹…")
                try {
                    GitEngine.clone(url, tmp, token, project.branch)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    add("按登记分支（${project.branch}）克隆失败，改用仓库默认分支重试…")
                    GitEngine.clone(url, tmp, token, null)
                }

                add("克隆完成，替换本地文件夹…")
                withContext(Dispatchers.IO) { if (target.exists()) target.deleteRecursively() }
                if (target.exists()) {
                    throw IllegalStateException("旧文件夹没有删干净（可能有文件被占用）。新克隆的内容保留在：${tmp.absolutePath}")
                }
                val renamed = withContext(Dispatchers.IO) { tmp.renameTo(target) }
                if (!renamed) throw IllegalStateException("重命名失败。新克隆的内容保留在：${tmp.absolutePath}")
                if (model.hideFromGallery) withContext(Dispatchers.IO) { MediaGuard.hide(target) }
                add("重新克隆完成，本地已和 GitHub 一致。")
                success = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "重新克隆失败"
            } finally {
                working = false
                step = Step.DONE
            }
        }
    }
}
