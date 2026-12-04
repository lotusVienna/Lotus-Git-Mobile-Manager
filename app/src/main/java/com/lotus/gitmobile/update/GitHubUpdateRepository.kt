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
                if (code == 404) {
                    throw IllegalStateException(
                        "尚未找到 GitHub Latest Release（HTTP 404）。请先向 main 推送一次代码，" +
                            "或在 Actions 手动运行 LGM Android Build and Release；工作流会自动生成版本号并发布 Release。"
                    )
                }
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
            val body = json.optString("body")
            val versionFromNotes = Regex("(?m)^LGM_VERSION_NAME=(\\d+\\.\\d+\\.\\d+)\\s*$")
                .find(body)?.groupValues?.get(1)
            val numericTag = tag.removePrefix("v").removePrefix("V").toIntOrNull()
            val semanticTag = tag.removePrefix("v").removePrefix("V")
                .takeIf { it.matches(Regex("\\d+\\.\\d+\\.\\d+")) }
            val versionName = versionFromNotes ?: semanticTag
                ?: numericTag?.let { "1.0.$it" }
                ?: throw IllegalStateException("Release 版本号格式无法识别：$tag")
            val digest = selected.optString("digest")
            val apiSha256 = digest.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")
            val notesSha256 = Regex("(?m)^LGM_SHA256=([a-fA-F0-9]{64})\\s*$")
                .find(body)?.groupValues?.get(1)
            val sha256 = apiSha256 ?: notesSha256
                ?: throw IllegalStateException(
                    "最新 Release 的 APK 缺少可信 SHA-256 摘要。为保证更新安全，LGM 已拒绝安装。"
                )
            return ReleaseInfo(
                tagName = tag,
                versionName = versionName,
                name = json.optString("name", tag),
                body = body,
                apkUrl = selected.getString("browser_download_url"),
                sha256 = sha256,
                htmlUrl = json.optString("html_url")
            )
        } finally {
            connection.disconnect()
        }
    }
}
