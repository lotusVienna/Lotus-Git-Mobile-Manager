package com.lotus.gitmobile.github

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

data class GitHubAccount(
    val login: String,
    val name: String,
    val email: String,
    val htmlUrl: String
)

data class GitHubRepository(
    val name: String,
    val fullName: String,
    val owner: String,
    val description: String,
    val isPrivate: Boolean,
    val defaultBranch: String,
    val htmlUrl: String,
    val cloneUrl: String
)

data class GitHubTag(val name: String, val sha: String)

data class GitHubRun(
    val id: Long,
    val number: Int,
    val status: String,
    val conclusion: String,
    val branch: String,
    val title: String,
    val createdAtMillis: Long,
    val htmlUrl: String
) {
    val isDone: Boolean get() = status == "completed"
    val isSuccess: Boolean get() = isDone && conclusion == "success"
}

class GitHubApiException(val statusCode: Int, message: String) : Exception(message)

/** 一个账号的 GitHub 接口访问（令牌由调用方传入）。 */
class GitHubApi(private val token: String) {

    suspend fun account(): GitHubAccount = withContext(Dispatchers.IO) {
        val json = request("GET", "https://api.github.com/user") as JSONObject
        val login = json.optString("login")
        val name = json.optString("name").takeUnless { it.isBlank() || it == "null" } ?: login
        val id = json.optLong("id")
        GitHubAccount(login, name, "$id+$login@users.noreply.github.com", json.optString("html_url"))
    }

    suspend fun repositories(): List<GitHubRepository> = withContext(Dispatchers.IO) {
        val result = mutableListOf<GitHubRepository>()
        for (page in 1..15) {
            val array = request(
                "GET",
                "https://api.github.com/user/repos?visibility=all&affiliation=owner,collaborator,organization_member&sort=full_name&per_page=100&page=$page"
            ) as JSONArray
            for (i in 0 until array.length()) result += parseRepo(array.getJSONObject(i))
            if (array.length() < 100) break
        }
        result
    }

    suspend fun repository(owner: String, repo: String): GitHubRepository = withContext(Dispatchers.IO) {
        parseRepo(request("GET", "https://api.github.com/repos/$owner/$repo") as JSONObject)
    }

    suspend fun branches(owner: String, repo: String): List<String> = withContext(Dispatchers.IO) {
        val result = mutableListOf<String>()
        for (page in 1..10) {
            val array = request("GET", "https://api.github.com/repos/$owner/$repo/branches?per_page=100&page=$page") as JSONArray
            for (i in 0 until array.length()) result += array.getJSONObject(i).optString("name")
            if (array.length() < 100) break
        }
        result
    }

    suspend fun tags(owner: String, repo: String): List<GitHubTag> = withContext(Dispatchers.IO) {
        val result = mutableListOf<GitHubTag>()
        for (page in 1..30) {
            val array = request("GET", "https://api.github.com/repos/$owner/$repo/tags?per_page=100&page=$page") as JSONArray
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                result += GitHubTag(item.optString("name"), item.optJSONObject("commit")?.optString("sha").orEmpty())
            }
            if (array.length() < 100) break
        }
        result
    }

    suspend fun runs(owner: String, repo: String, perPage: Int = 10): List<GitHubRun> = withContext(Dispatchers.IO) {
        val json = request("GET", "https://api.github.com/repos/$owner/$repo/actions/runs?per_page=$perPage") as JSONObject
        val array = json.optJSONArray("workflow_runs") ?: JSONArray()
        val list = mutableListOf<GitHubRun>()
        for (i in 0 until array.length()) {
            val r = array.getJSONObject(i)
            val title = r.optString("display_title").ifBlank { r.optString("name") }
            list += GitHubRun(
                id = r.optLong("id"),
                number = r.optInt("run_number"),
                status = r.optString("status"),
                conclusion = r.optString("conclusion").takeUnless { it == "null" }.orEmpty(),
                branch = r.optString("head_branch"),
                title = title,
                createdAtMillis = runCatching { Instant.parse(r.optString("created_at")).toEpochMilli() }.getOrDefault(0L),
                htmlUrl = r.optString("html_url")
            )
        }
        list
    }

    /** 按 Tag 找 Release；没有对应 Release 返回 null。 */
    suspend fun releaseIdByTag(owner: String, repo: String, tag: String): Long? = withContext(Dispatchers.IO) {
        try {
            val json = request("GET", "https://api.github.com/repos/$owner/$repo/releases/tags/$tag") as JSONObject
            json.optLong("id")
        } catch (e: GitHubApiException) {
            if (e.statusCode == 404) null else throw e
        }
    }

    suspend fun deleteRelease(owner: String, repo: String, id: Long) = withContext(Dispatchers.IO) {
        request("DELETE", "https://api.github.com/repos/$owner/$repo/releases/$id")
        Unit
    }

    suspend fun deleteTag(owner: String, repo: String, tag: String) = withContext(Dispatchers.IO) {
        request("DELETE", "https://api.github.com/repos/$owner/$repo/git/refs/tags/$tag")
        Unit
    }

    /**
     * 读取工作流文件，判断发布方式：
     * "Tag" = 由 Tag 触发；"Push" = 推送分支即构建；"None" = 没有工作流；null = 读取失败。
     */
    suspend fun detectMode(owner: String, repo: String): String? = withContext(Dispatchers.IO) {
        val files = mutableListOf<String>()
        try {
            val array = request("GET", "https://api.github.com/repos/$owner/$repo/contents/.github/workflows") as JSONArray
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                if (item.optString("name").matches(Regex(".*\\.ya?ml$"))) files += item.optString("path")
            }
        } catch (e: GitHubApiException) {
            return@withContext if (e.statusCode == 404) "None" else null
        } catch (_: Exception) {
            return@withContext null
        }
        if (files.isEmpty()) return@withContext "None"

        var hasTag = false
        var hasPush = false
        for (path in files) {
            val text = try {
                val json = request("GET", "https://api.github.com/repos/$owner/$repo/contents/$path") as JSONObject
                val b64 = json.optString("content").replace("\\s".toRegex(), "")
                String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8)
            } catch (_: Exception) { continue }
            val pushed = Regex("(?m)^\\s*push\\s*:").containsMatchIn(text) ||
                Regex("(?m)^on\\s*:\\s*\\[?[^\\r\\n]*\\bpush\\b").containsMatchIn(text)
            if (pushed) hasPush = true
            if (pushed && Regex("(?m)^\\s+tags\\s*:").containsMatchIn(text)) hasTag = true
        }
        when {
            hasTag -> "Tag"
            hasPush -> "Push"
            else -> "None"
        }
    }

    private fun parseRepo(item: JSONObject): GitHubRepository {
        val owner = item.optJSONObject("owner")?.optString("login").orEmpty()
        return GitHubRepository(
            name = item.optString("name"),
            fullName = item.optString("full_name"),
            owner = owner,
            description = item.optString("description").takeUnless { it == "null" }.orEmpty(),
            isPrivate = item.optBoolean("private"),
            defaultBranch = item.optString("default_branch").takeUnless { it.isBlank() || it == "null" } ?: "main",
            htmlUrl = item.optString("html_url"),
            cloneUrl = item.optString("clone_url")
        )
    }

    /** 成功返回 JSONObject / JSONArray；204 等无内容的响应返回 null。 */
    private fun request(method: String, urlText: String): Any? {
        val connection = (URL(urlText).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 25_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "Lotus-Git-Mobile")
        }
        try {
            val code = connection.responseCode
            val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val message = runCatching { JSONObject(body).optString("message") }.getOrNull().orEmpty()
                throw GitHubApiException(
                    code,
                    when (code) {
                        401 -> "Token 无效或已过期，请到“账号”页更新"
                        403 -> "GitHub 拒绝访问：${message.ifBlank { "请检查 Token 权限或 API 速率限制" }}"
                        404 -> "GitHub 上找不到该资源（也可能是 Token 没有这个仓库的权限）"
                        else -> "GitHub 接口错误 ($code)：${message.ifBlank { body.take(160) }}"
                    }
                )
            }
            val trimmed = body.trimStart()
            return when {
                trimmed.startsWith("[") -> JSONArray(trimmed)
                trimmed.startsWith("{") -> JSONObject(trimmed)
                else -> null
            }
        } finally {
            connection.disconnect()
        }
    }
}
