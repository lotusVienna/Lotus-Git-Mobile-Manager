package com.lotus.gitmobile.github

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

 data class GitHubAccount(
    val login: String,
    val name: String,
    val avatarUrl: String,
    val publicRepos: Int,
    val privateRepos: Int,
    val htmlUrl: String
)

data class GitHubRepository(
    val id: Long,
    val name: String,
    val fullName: String,
    val owner: String,
    val description: String,
    val isPrivate: Boolean,
    val defaultBranch: String,
    val htmlUrl: String,
    val cloneUrl: String,
    val stars: Int,
    val forks: Int,
    val updatedAt: String
)

class GitHubApi(private val token: String) {
    suspend fun getAccount(): GitHubAccount = withContext(Dispatchers.IO) {
        val json = request("https://api.github.com/user") as JSONObject
        GitHubAccount(
            login = json.optString("login"),
            name = json.optString("name").takeUnless { it.isBlank() || it == "null" } ?: json.optString("login"),
            avatarUrl = json.optString("avatar_url"),
            publicRepos = json.optInt("public_repos"),
            privateRepos = json.optInt("total_private_repos"),
            htmlUrl = json.optString("html_url")
        )
    }

    suspend fun getRepositories(): List<GitHubRepository> = withContext(Dispatchers.IO) {
        val result = mutableListOf<GitHubRepository>()
        var page = 1
        while (page <= 10) {
            val array = request("https://api.github.com/user/repos?visibility=all&affiliation=owner,collaborator,organization_member&sort=updated&per_page=100&page=$page") as JSONArray
            for (index in 0 until array.length()) {
                val item = array.getJSONObject(index)
                val owner = item.optJSONObject("owner")?.optString("login").orEmpty()
                result += GitHubRepository(
                    id = item.optLong("id"), name = item.optString("name"),
                    fullName = item.optString("full_name"), owner = owner,
                    description = item.optString("description").takeUnless { it == "null" }.orEmpty(), isPrivate = item.optBoolean("private"),
                    defaultBranch = item.optString("default_branch").takeUnless { it.isBlank() || it == "null" } ?: "main",
                    htmlUrl = item.optString("html_url"), cloneUrl = item.optString("clone_url"),
                    stars = item.optInt("stargazers_count"), forks = item.optInt("forks_count"),
                    updatedAt = item.optString("updated_at")
                )
            }
            if (array.length() < 100) break
            page++
        }
        result
    }

    private fun request(urlText: String): Any {
        val connection = (URL(urlText).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "Lotus-Git-Mobile-Manager")
        }
        try {
            val code = connection.responseCode
            val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val message = runCatching { JSONObject(body).optString("message") }.getOrNull().orEmpty()
                throw GitHubApiException(code, when (code) {
                    401 -> "Token 无效或已过期，请重新输入"
                    403 -> "GitHub 拒绝访问：${message.ifBlank { "请检查 Token 权限或 API 速率限制" }}"
                    404 -> "GitHub API 资源不存在"
                    else -> "GitHub API 错误 ($code)：${message.ifBlank { body.take(160) }}"
                })
            }
            return if (body.trimStart().startsWith("[")) JSONArray(body) else JSONObject(body)
        } finally {
            connection.disconnect()
        }
    }
}

class GitHubApiException(val statusCode: Int, message: String) : Exception(message)
