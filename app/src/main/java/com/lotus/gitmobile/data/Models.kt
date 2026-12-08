package com.lotus.gitmobile.data

import java.io.File

/** 已添加的 GitHub 账号（令牌不在这里，存放在 TokenVault）。 */
data class Account(
    val login: String,
    val name: String,
    val email: String
)

/** 发布方式：TAG = 打 Tag 发布（先选版本号）；PUSH = 推送即构建（不打 Tag、不选版本号）。 */
object PublishMode {
    const val TAG = "Tag"
    const val PUSH = "Push"
}

/** 一个已登记的仓库。 */
data class Project(
    val name: String,
    val account: String,
    val owner: String,
    val repo: String,
    val path: String,
    val branch: String,
    val mode: String,
    val watch: Boolean
) {
    val isPush: Boolean get() = mode == PublishMode.PUSH
    val dir: File get() = File(path)
    val key: String get() = (owner + "/" + repo).lowercase()
    val modeText: String get() = if (isPush) "自动构建" else "打 Tag"
}

/** 语义化版本，仅支持 1.2.3 这种三段式。 */
data class SemVer(val major: Int, val minor: Int, val patch: Int) : Comparable<SemVer> {
    override fun compareTo(other: SemVer): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        return patch.compareTo(other.patch)
    }

    override fun toString(): String = "$major.$minor.$patch"
    fun nextPatch(): SemVer = SemVer(major, minor, patch + 1)

    companion object {
        private val pattern = Regex("^[vV]?(\\d+)\\.(\\d+)\\.(\\d+)$")
        fun parse(text: String): SemVer? {
            val m = pattern.find(text.trim()) ?: return null
            return SemVer(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
        }
    }
}
