package com.lotus.gitmobile

import android.content.Context
import android.os.Build
import android.os.Environment
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lotus.gitmobile.data.Account
import com.lotus.gitmobile.data.MediaGuard
import com.lotus.gitmobile.data.Project
import com.lotus.gitmobile.data.PublishMode
import com.lotus.gitmobile.data.Registry
import com.lotus.gitmobile.git.GitEngine
import com.lotus.gitmobile.github.GitHubApi
import com.lotus.gitmobile.github.GitHubRepository
import com.lotus.gitmobile.security.TokenVault
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** 全应用共享的状态和账号、仓库操作。界面只读取这里的状态并调用这里的方法。 */
class AppModel(val context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val registry = Registry(context)
    val vault = TokenVault(context)

    var accounts by mutableStateOf<List<Account>>(emptyList())
        private set
    var projects by mutableStateOf<List<Project>>(emptyList())
        private set
    var storageMode by mutableStateOf("private")
        private set
    var customRoot by mutableStateOf("")
        private set
    var hideFromGallery by mutableStateOf(true)
        private set

    var notice by mutableStateOf("")
    var busy by mutableStateOf(false)
    var busyText by mutableStateOf("")

    // 在线仓库浏览（放在这里，切换页面时不会丢）
    var browseLogin by mutableStateOf("")
    var browseRepos by mutableStateOf<List<GitHubRepository>>(emptyList())
    var browseLocal by mutableStateOf<Map<String, File>>(emptyMap())
    var browseLoading by mutableStateOf(false)
    var browseSearch by mutableStateOf("")

    init {
        runCatching { registry.load() }
        refresh()
        migrateLegacyToken()
        applyGalleryGuard()
    }

    private fun refresh() {
        accounts = registry.accounts
        projects = registry.projects
        storageMode = registry.storageMode
        customRoot = registry.customRoot
        hideFromGallery = registry.hideFromGallery
    }

    fun say(message: String) { notice = message }

    /** 在后台跑一个耗时操作，期间界面显示“处理中”；失败时把错误提示出来。 */
    fun launchBusy(text: String, block: suspend () -> Unit) {
        scope.launch {
            busy = true
            busyText = text
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                say(e.message ?: "操作失败")
            } finally {
                busy = false
            }
        }
    }

    // ---------- 账号 ----------

    fun token(login: String): String? = vault.read(login)

    fun requireToken(login: String): String =
        vault.read(login) ?: throw IllegalStateException("账号 $login 没有可用的 Token，请到“账号”页更新。")

    fun api(login: String): GitHubApi = GitHubApi(requireToken(login))

    fun findAccount(login: String): Account? = accounts.firstOrNull { it.login.equals(login, true) }

    /** 校验 Token 并保存；已存在的账号会更新 Token。 */
    suspend fun addAccount(token: String): Account {
        val info = GitHubApi(token.trim()).account()
        vault.save(info.login, token.trim())
        val account = Account(info.login, info.name, info.email)
        registry.accounts = registry.accounts.filterNot { it.login.equals(info.login, true) } + account
        registry.save()
        refresh()
        return account
    }

    fun removeAccount(login: String) {
        vault.delete(login)
        registry.accounts = registry.accounts.filterNot { it.login.equals(login, true) }
        registry.save()
        refresh()
        if (browseLogin.equals(login, true)) { browseLogin = ""; browseRepos = emptyList() }
    }

    /** 升级自旧版（单账号）时，把原来保存的令牌迁移成一个账号。 */
    private fun migrateLegacyToken() {
        val legacy = vault.readLegacy() ?: return
        if (accounts.isNotEmpty()) { vault.deleteLegacy(); return }
        scope.launch {
            try {
                addAccount(legacy)
                vault.deleteLegacy()
                say("已把旧版保存的 GitHub 账号迁移过来")
            } catch (_: Exception) { }
        }
    }

    // ---------- 仓库登记 ----------

    fun addProject(account: Account, owner: String, repo: String, dir: File, branch: String, mode: String, watch: Boolean): Project {
        val project = Project(
            name = registry.uniqueName(repo, owner),
            account = account.login,
            owner = owner,
            repo = repo,
            path = dir.absolutePath,
            branch = branch.ifBlank { "main" },
            mode = mode,
            watch = watch
        )
        registry.projects = registry.projects + project
        registry.save()
        refresh()
        if (registry.hideFromGallery) MediaGuard.hide(dir)
        return project
    }

    fun updateProject(old: Project, new: Project) {
        registry.projects = registry.projects.map { if (it.key == old.key) new else it }
        registry.save()
        refresh()
    }

    fun removeProjectRecord(project: Project) {
        registry.projects = registry.projects.filterNot { it.key == project.key }
        registry.save()
        refresh()
    }

    fun findProject(owner: String, repo: String): Project? = registry.findProject(owner, repo)

    fun defaultPath(owner: String, repo: String): File = registry.defaultPath(owner, repo)

    // ---------- 存储位置 ----------

    fun hasAllFilesAccess(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()

    /** 路径不在应用自己的目录里时，必须已经授权“所有文件访问”。 */
    fun checkPathAllowed(dir: File) {
        val target = dir.absoluteFile.canonicalPath
        val inApp = listOfNotNull(context.filesDir, context.getExternalFilesDir(null))
            .any { target.startsWith(it.canonicalPath) }
        if (!inApp && !hasAllFilesAccess()) {
            throw IllegalStateException("这个路径在应用目录之外，需要先到“设置”页授权“所有文件访问”。")
        }
    }

    /** 开启/关闭“对相册隐藏仓库图片”，并立刻对所有已登记仓库生效。 */
    fun updateHideFromGallery(on: Boolean) {
        registry.hideFromGallery = on
        registry.save()
        refresh()
        applyGalleryGuard()
    }

    private fun applyGalleryGuard() {
        val on = registry.hideFromGallery
        val dirs = registry.projects.map { File(it.path) }
        scope.launch {
            withContext(Dispatchers.IO) { dirs.forEach { if (on) MediaGuard.hide(it) else MediaGuard.unhide(it) } }
        }
    }

    fun setStorage(mode: String, custom: String) {
        registry.storageMode = mode
        registry.customRoot = custom.trim()
        registry.save()
        refresh()
    }

    // ---------- 在线仓库浏览 ----------

    fun loadBrowse(account: Account) {
        browseLogin = account.login
        browseLoading = true
        scope.launch {
            try {
                val repos = api(account.login).repositories()
                val local = scanLocal()
                browseRepos = repos
                browseLocal = local
                say("已读取 ${repos.size} 个仓库")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                browseRepos = emptyList()
                say(e.message ?: "读取仓库失败")
            } finally {
                browseLoading = false
            }
        }
    }

    /** 扫描本机已有的仓库：owner/repo（小写）-> 文件夹。 */
    suspend fun scanLocal(): Map<String, File> = withContext(Dispatchers.IO) {
        val map = mutableMapOf<String, File>()
        for (root in registry.scanRoots()) {
            root.walkTopDown().maxDepth(3)
                .onEnter { dir -> dir.name != ".git" && (dir == root || !File(dir.parentFile, ".git").exists()) }
                .filter { it.isDirectory && File(it, ".git").exists() }
                .forEach { dir ->
                    val url = GitEngine.quickOrigin(dir)
                    val parsed = if (url != null) GitEngine.parseGitHubUrl(url) else null
                    if (parsed != null) map.putIfAbsent((parsed.first + "/" + parsed.second).lowercase(), dir)
                }
        }
        for (p in registry.projects) {
            if (File(p.path, ".git").exists()) map[p.key] = File(p.path)
        }
        map
    }

    /** 克隆并登记。发布方式根据仓库的工作流自动判断，之后可在项目设置里改。 */
    suspend fun cloneAndRegister(account: Account, repo: GitHubRepository, dir: File, branch: String): Project {
        val token = requireToken(account.login)
        GitEngine.clone(repo.cloneUrl, dir, token, branch)
        val detected = runCatching { GitHubApi(token).detectMode(repo.owner, repo.name) }.getOrNull()
        val mode = if (detected == "Push") PublishMode.PUSH else PublishMode.TAG
        return addProject(account, repo.owner, repo.name, dir, branch, mode, true)
    }

    /** 登记一个已经在手机上的仓库文件夹（任意路径）。 */
    suspend fun registerLocal(account: Account, owner: String, repo: String, dir: File, defaultBranch: String): Project {
        val detected = runCatching { api(account.login).detectMode(owner, repo) }.getOrNull()
        val mode = if (detected == "Push") PublishMode.PUSH else PublishMode.TAG
        val branch = defaultBranch.ifBlank { GitEngine.quickBranch(dir) ?: "main" }
        return addProject(account, owner, repo, dir, branch, mode, true)
    }
}
