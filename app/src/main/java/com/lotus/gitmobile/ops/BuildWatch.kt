package com.lotus.gitmobile.ops

import com.lotus.gitmobile.data.Project
import com.lotus.gitmobile.github.GitHubApi
import com.lotus.gitmobile.github.GitHubRun
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun runStateText(run: GitHubRun): String = when {
    run.status == "completed" -> when (run.conclusion) {
        "success" -> "成功"
        "failure" -> "失败"
        "cancelled" -> "已取消"
        "" -> "已结束"
        else -> run.conclusion
    }
    run.status == "in_progress" -> "构建中"
    run.status == "queued" -> "排队中"
    else -> run.status
}

fun formatTime(millis: Long): String =
    if (millis <= 0L) "" else SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(millis))

/**
 * 等待本次推送触发的构建：Tag 模式按 Tag 名匹配，推送即构建模式按“分支 + 推送之后创建”匹配。
 * 最长等 15 分钟；协程被取消（用户点了“停止等待”）时抛出取消异常。
 */
suspend fun watchBuild(
    api: GitHubApi,
    project: Project,
    branch: String,
    tag: String,
    sinceMillis: Long,
    onStatus: (String) -> Unit
): GitHubRun? {
    val deadline = System.currentTimeMillis() + 15 * 60 * 1000L
    var last: GitHubRun? = null
    val startedAt = System.currentTimeMillis()
    while (System.currentTimeMillis() < deadline) {
        delay(5_000)
        val seconds = (System.currentTimeMillis() - startedAt) / 1000
        val runs = try {
            api.runs(project.owner, project.repo, 10)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        val run = runs.firstOrNull {
            if (tag.isNotEmpty()) it.branch == tag else it.branch == branch && it.createdAtMillis >= sinceMillis
        }
        if (run == null) {
            onStatus("等待构建开始… ${seconds}s")
            continue
        }
        last = run
        onStatus("构建状态：${runStateText(run)}  ${seconds}s")
        if (run.isDone) return run
    }
    return last
}
