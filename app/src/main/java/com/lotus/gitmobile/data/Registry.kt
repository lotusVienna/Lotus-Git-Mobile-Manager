package com.lotus.gitmobile.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** 账号、仓库登记和存储位置，保存在应用私有目录的 registry.json。 */
class Registry(private val context: Context) {
    private val file = File(context.filesDir, "registry.json")

    /** private = 应用私有目录；external = 应用外部目录；custom = 自定义路径（需要“所有文件访问”授权） */
    var storageMode: String = "private"
    var customRoot: String = ""
    /** 对手机相册隐藏仓库里的图片（放 .nomedia）。默认开启。 */
    var hideFromGallery: Boolean = true
    var accounts: List<Account> = emptyList()
    var projects: List<Project> = emptyList()

    fun load() {
        if (!file.isFile) return
        val root = JSONObject(file.readText(Charsets.UTF_8))
        storageMode = root.optString("storageMode", "private").ifBlank { "private" }
        customRoot = root.optString("customRoot", "")
        hideFromGallery = root.optBoolean("hideFromGallery", true)

        val accountList = mutableListOf<Account>()
        val accountArray = root.optJSONArray("accounts") ?: JSONArray()
        for (i in 0 until accountArray.length()) {
            val a = accountArray.getJSONObject(i)
            accountList += Account(a.optString("login"), a.optString("name"), a.optString("email"))
        }
        accounts = accountList

        val projectList = mutableListOf<Project>()
        val projectArray = root.optJSONArray("projects") ?: JSONArray()
        for (i in 0 until projectArray.length()) {
            val p = projectArray.getJSONObject(i)
            val mode = if (p.optString("mode") == PublishMode.PUSH) PublishMode.PUSH else PublishMode.TAG
            projectList += Project(
                name = p.optString("name"),
                account = p.optString("account"),
                owner = p.optString("owner"),
                repo = p.optString("repo"),
                path = p.optString("path"),
                branch = p.optString("branch", "main").ifBlank { "main" },
                mode = mode,
                watch = p.optBoolean("watch", true)
            )
        }
        projects = projectList
    }

    fun save() {
        val root = JSONObject()
        root.put("storageMode", storageMode)
        root.put("customRoot", customRoot)
        root.put("hideFromGallery", hideFromGallery)
        val accountArray = JSONArray()
        accounts.forEach {
            accountArray.put(JSONObject().put("login", it.login).put("name", it.name).put("email", it.email))
        }
        root.put("accounts", accountArray)
        val projectArray = JSONArray()
        projects.forEach {
            projectArray.put(
                JSONObject()
                    .put("name", it.name).put("account", it.account)
                    .put("owner", it.owner).put("repo", it.repo)
                    .put("path", it.path).put("branch", it.branch)
                    .put("mode", it.mode).put("watch", it.watch)
            )
        }
        root.put("projects", projectArray)
        val tmp = File(file.parentFile, "registry.json.tmp")
        tmp.writeText(root.toString(2), Charsets.UTF_8)
        if (file.exists()) file.delete()
        tmp.renameTo(file)
    }

    fun privateRoot(): File = File(context.filesDir, "repositories")

    fun externalRoot(): File = File(context.getExternalFilesDir(null) ?: context.filesDir, "repositories")

    fun storageRoot(): File = when (storageMode) {
        "external" -> externalRoot()
        "custom" -> if (customRoot.isNotBlank()) File(customRoot) else privateRoot()
        else -> privateRoot()
    }

    fun defaultPath(owner: String, repo: String): File = File(File(storageRoot(), owner), repo)

    /** 用来发现“本地已存在但没登记”的仓库的扫描位置（含旧版本的存放目录）。 */
    fun scanRoots(): List<File> {
        val roots = mutableListOf(storageRoot(), privateRoot(), externalRoot(), File(context.filesDir, "git-repositories"))
        projects.forEach { p -> File(p.path).parentFile?.let { roots += it } }
        return roots.distinctBy { it.absolutePath }.filter { it.isDirectory }
    }

    fun findProject(owner: String, repo: String): Project? =
        projects.firstOrNull { it.owner.equals(owner, true) && it.repo.equals(repo, true) }

    fun uniqueName(base: String, owner: String): String {
        var name = base
        if (projects.any { it.name.equals(name, true) }) name = "$base-$owner"
        var i = 2
        while (projects.any { it.name.equals(name, true) }) { name = "$base-$owner-$i"; i++ }
        return name
    }
}
