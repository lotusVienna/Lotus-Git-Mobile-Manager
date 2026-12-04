package com.lotus.gitmobile.update

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class GitHubUpdateRepository(
    private val owner: String,
    private val repo: String
) {
    fun latestRelease(): ReleaseInfo {
        val endpoint = "https://api.github.com/repos/$owner/$repo/releases/latest"
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "Lotus-Git-Mobile")
        }

        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                val detail = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw IllegalStateException("GitHub API 返回 HTTP $code ${detail.take(250)}")
            }
            val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            val assets = json.optJSONArray("assets") ?: throw IllegalStateException("Release 没有附件")
            var apk: JSONObject? = null
            for (i in 0 until assets.length()) {
                val asset = assets.getJSONObject(i)
                if (asset.optString("name").endsWith(".apk", ignoreCase = true)) {
                    apk = asset
                    break
                }
            }
            val selected = apk ?: throw IllegalStateException("最新 Release 未找到 APK 附件")
            val tag = json.optString("tag_name")
            return ReleaseInfo(
                tagName = tag,
                versionName = tag.removePrefix("v").removePrefix("V"),
                name = json.optString("name", tag),
                body = json.optString("body"),
                apkUrl = selected.getString("browser_download_url"),
                sha256 = selected.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:"),
                htmlUrl = json.optString("html_url")
            )
        } finally {
            connection.disconnect()
        }
    }
}
