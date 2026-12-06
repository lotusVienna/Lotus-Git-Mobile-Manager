package com.lotus.gitmobile.github

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Stores real Git working copies in the app-private files directory. */
class LocalRepositoryStore(private val context: Context) {
    private val root = File(context.filesDir, "repositories").apply { mkdirs() }

    private fun expectedDirectory(repo: GitHubRepository): File =
        File(root, "${safe(repo.owner)}_${safe(repo.name)}")

    /** Finds a pre-existing working copy first, so upgrades do not hide earlier clones. */
    fun directoryFor(repo: GitHubRepository): File =
        findExistingClone(repo) ?: expectedDirectory(repo)

    fun isCloned(repo: GitHubRepository): Boolean = File(directoryFor(repo), ".git").exists()

    fun allCloned(): List<File> = findGitDirectories()
        .distinctBy { it.absolutePath }
        .sortedBy { it.name.lowercase() }

    private fun findExistingClone(repo: GitHubRepository): File? {
        val expectedUrl = repo.cloneUrl.removeSuffix(".git").lowercase()
        return findGitDirectories().firstOrNull { directory ->
            runCatching {
                Git.open(directory).use { git ->
                    val remote = git.repository.config.getString("remote", "origin", "url")
                    remote?.removeSuffix(".git")?.lowercase() == expectedUrl
                }
            }.getOrDefault(false)
        }
    }

    private fun findGitDirectories(): List<File> {
        val roots = listOfNotNull(context.filesDir, context.getExternalFilesDir(null)).distinctBy { it.absolutePath }
        return roots.flatMap { base ->
            runCatching {
                base.walkTopDown().maxDepth(8)
                    .filter { it.isDirectory && File(it, ".git").exists() }
                    .toList()
            }.getOrDefault(emptyList())
        }
    }

    suspend fun clone(repo: GitHubRepository, token: String): File = withContext(Dispatchers.IO) {
        val destination = directoryFor(repo)
        if (File(destination, ".git").exists()) return@withContext destination
        if (destination.exists()) destination.deleteRecursively()
        destination.parentFile?.mkdirs()
        try {
            Git.cloneRepository()
                .setURI(repo.cloneUrl)
                .setDirectory(destination)
                .setBranch(repo.defaultBranch.ifBlank { "main" })
                .setCredentialsProvider(UsernamePasswordCredentialsProvider("x-access-token", token))
                .setCloneAllBranches(false)
                .call().close()
            destination
        } catch (error: Exception) {
            destination.deleteRecursively()
            throw IllegalStateException("克隆失败：${error.message ?: "Git 操作错误"}", error)
        }
    }

    fun listFiles(directory: File): List<File> = directory.walkTopDown()
        .filter { it.isFile && !it.toPath().toString().contains("${File.separator}.git${File.separator}") }
        .take(500)
        .toList()

    suspend fun exportZip(directory: File, target: Uri) = withContext(Dispatchers.IO) {
        require(directory.isDirectory && File(directory, ".git").isDirectory) { "本地仓库不存在" }
        val output = context.contentResolver.openOutputStream(target)
            ?: throw IllegalStateException("无法创建导出文件")
        output.use { raw ->
            ZipOutputStream(raw).use { zip ->
                directory.walkTopDown().filter { it.isFile }.forEach { file ->
                    val relative = file.relativeTo(directory.parentFile).invariantSeparatorsPath
                    zip.putNextEntry(ZipEntry(relative))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
    }

    private fun safe(value: String): String = value.replace(Regex("[^A-Za-z0-9._-]"), "_")
}
