package com.lotus.gitmobile.update

import com.lotus.gitmobile.BuildConfig

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

class UpdateManager(private val context: Context) {
    private val repository = GitHubUpdateRepository(
        com.lotus.gitmobile.BuildConfig.GITHUB_OWNER,
        com.lotus.gitmobile.BuildConfig.GITHUB_REPO
    )

    suspend fun check(): ReleaseInfo? = withContext(Dispatchers.IO) {
        val release = repository.latestRelease()
        if (compareVersions(release.versionName, BuildConfig.VERSION_NAME) > 0) release else null
    }

    suspend fun download(release: ReleaseInfo, onProgress: (Int) -> Unit): File =
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            val target = File(dir, "lotus-git-mobile-${release.versionName}.apk")
            val connection = (URL(release.apkUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20000
                readTimeout = 60000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Lotus-Git-Mobile")
            }
            try {
                if (connection.responseCode !in 200..299) {
                    throw IllegalStateException("APK 下载失败：HTTP ${connection.responseCode}")
                }
                val total = connection.contentLengthLong
                var received = 0L
                connection.inputStream.use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            received += count
                            if (total > 0) onProgress(((received * 100) / total).toInt().coerceIn(0, 100))
                        }
                        output.flush()
                    }
                }
            } catch (error: Exception) {
                target.delete()
                throw error
            } finally {
                connection.disconnect()
            }

            val expected = release.sha256
            if (!expected.isNullOrBlank()) {
                val actual = sha256(target)
                if (!actual.equals(expected, ignoreCase = true)) {
                    target.delete()
                    throw SecurityException("APK SHA-256 校验失败，已拒绝安装")
                }
            }
            target
        }

    fun canRequestInstallPackages(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            context.packageManager.canRequestPackageInstalls()

    fun installPermissionSettingsIntent(): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            )
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        }

    fun openInstallPermissionSettings() {
        context.startActivity(installPermissionSettingsIntent().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun install(file: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun compareVersions(remote: String, local: String): Int {
        fun parts(value: String) = value.split('.', '-', '+').map { it.toIntOrNull() ?: 0 }
        val a = parts(remote)
        val b = parts(local)
        for (i in 0 until maxOf(a.size, b.size)) {
            val diff = (a.getOrElse(i) { 0 }).compareTo(b.getOrElse(i) { 0 })
            if (diff != 0) return diff
        }
        return 0
    }
}
