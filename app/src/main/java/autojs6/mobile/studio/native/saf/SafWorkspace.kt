package autojs6.mobile.studio.native.saf

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.FileNotFoundException
import java.io.IOException
import java.io.OutputStream

data class SafEntry(
    val name: String,
    val size: Long,
    val lastModified: Long,
)

/**
 * User-granted Storage Access Framework folder. No broad storage permissions
 * and no MANAGE_EXTERNAL_STORAGE are used. The URI grant is persisted as-is.
 *
 * All failures are surfaced as exceptions with a user-readable Chinese
 * message (revoked grant, read-only provider, missing file, I/O error).
 */
class SafWorkspace(context: Context) {

    private val appContext = context.applicationContext
    private val resolver get() = appContext.contentResolver
    private val prefs = appContext.getSharedPreferences("studio_prefs", Context.MODE_PRIVATE)

    fun attach(uri: Uri): Boolean {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        return runCatching {
            resolver.takePersistableUriPermission(uri, flags)
            prefs.edit().putString(KEY_TREE_URI, uri.toString()).apply()
            true
        }.getOrElse {
            // Some providers grant read-only access; keep it rather than losing the selection.
            runCatching {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                prefs.edit().putString(KEY_TREE_URI, uri.toString()).apply()
                true
            }.getOrDefault(false)
        }
    }

    fun detach() {
        val uri = treeUri() ?: return
        runCatching {
            resolver.releasePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        runCatching { resolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        prefs.edit().remove(KEY_TREE_URI).apply()
    }

    fun treeUri(): Uri? = prefs.getString(KEY_TREE_URI, null)
        ?.let { runCatching { Uri.parse(it) }.getOrNull() }

    fun displayName(): String? {
        val uri = treeUri() ?: return null
        return runCatching { DocumentFile.fromTreeUri(appContext, uri)?.name }.getOrNull()
            ?: uri.lastPathSegment
    }

    /** Whether the persisted grant still allows writing. */
    fun canWrite(): Boolean {
        val uri = treeUri() ?: return false
        return hasGrant(uri, write = true)
    }

    fun list(): List<SafEntry> {
        if (treeUri() == null) return emptyList()
        val root = requireRoot(write = false)
        return guard("列出目录") {
            root.listFiles()
                .filter { it.isFile }
                .map { SafEntry(it.name ?: "(未命名)", it.length(), it.lastModified()) }
                .sortedBy { it.name.lowercase() }
                .take(500)
        }
    }

    fun read(name: String): String {
        val cleanName = sanitize(name)
        val root = requireRoot(write = false)
        val file = find(root, cleanName) ?: throw FileNotFoundException("工作区中没有文件：$cleanName")
        if (file.length() > MAX_FILE_BYTES) {
            throw IllegalArgumentException("文件 $cleanName 超过 1 MB 读取上限（${file.length()} 字节）。")
        }
        return guard("读取 $cleanName") {
            val stream = resolver.openInputStream(file.uri)
                ?: throw FileNotFoundException("无法打开：$cleanName")
            stream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8_192)
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > MAX_FILE_BYTES) {
                        throw IllegalArgumentException("文件 $cleanName 超过 1 MB 读取上限。")
                    }
                    output.write(buffer, 0, read)
                }
                String(output.toByteArray(), Charsets.UTF_8)
            }
        }
    }

    fun write(name: String, content: String): String {
        val cleanName = sanitize(name)
        val bytes = content.toByteArray(Charsets.UTF_8)
        val root = requireRoot(write = true)
        val existing = guard("查找 $cleanName") { find(root, cleanName) }
        val target = existing ?: guard("创建 $cleanName") {
            root.createFile(mimeFor(cleanName), cleanName)
                ?: root.createFile("application/octet-stream", cleanName)
                ?: throw IOException("文档提供方拒绝创建文件")
        }
        try {
            guard("写入 $cleanName") {
                openOutput(target.uri).use { out ->
                    out.write(bytes)
                    out.flush()
                }
            }
        } catch (t: RuntimeException) {
            // Do not leave an empty half-created file behind.
            if (existing == null) runCatching { target.delete() }
            throw t
        }
        return target.uri.toString()
    }

    fun delete(name: String): Boolean {
        val cleanName = sanitize(name)
        val root = requireRoot(write = true)
        val file = find(root, cleanName) ?: return false
        return guard("删除 $cleanName") { file.delete() }
    }

    private fun openOutput(uri: Uri): OutputStream =
        runCatching { resolver.openOutputStream(uri, "wt") }
            .getOrElse { if (it is SecurityException) throw it else null }
            ?: resolver.openOutputStream(uri, "w")
            ?: throw IOException("文档提供方未返回输出流")

    private fun requireRoot(write: Boolean): DocumentFile {
        val uri = treeUri() ?: throw IllegalStateException("尚未选择 SAF 工作区，请在设备页选择目录。")
        if (!hasGrant(uri, write)) {
            throw IllegalStateException(
                if (write) {
                    "SAF 工作区没有写入授权（可能为只读或授权已被撤销），请在设备页重新选择目录。"
                } else {
                    "SAF 工作区授权已失效，请在设备页重新选择目录。"
                },
            )
        }
        val root = runCatching { DocumentFile.fromTreeUri(appContext, uri) }.getOrNull()
        if (root == null || !root.exists()) {
            throw IllegalStateException("SAF 工作区目录不存在或已被移除，请重新选择。")
        }
        return root
    }

    private fun hasGrant(uri: Uri, write: Boolean): Boolean =
        runCatching {
            resolver.persistedUriPermissions.any {
                it.uri == uri && it.isReadPermission && (!write || it.isWritePermission)
            }
        }.getOrDefault(false)

    private fun find(root: DocumentFile, name: String): DocumentFile? =
        root.listFiles().firstOrNull { it.isFile && it.name == name }

    private fun sanitize(name: String): String {
        val trimmed = name.trim().ifEmpty { "script.js" }
        require(trimmed != "." && trimmed != ".." && '/' !in trimmed && '\\' !in trimmed) {
            "文件名不能包含路径或分隔符：$name"
        }
        require(trimmed.none { it.isISOControl() }) { "文件名包含控制字符：$name" }
        require(trimmed.length <= 120) { "文件名过长（最多 120 字符）。" }
        return trimmed
    }

    private fun mimeFor(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "js" -> "application/javascript"
        "json" -> "application/json"
        "txt", "md", "log" -> "text/plain"
        else -> "application/octet-stream"
    }

    private inline fun <T> guard(operation: String, block: () -> T): T =
        try {
            block()
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (e: IllegalStateException) {
            throw e
        } catch (e: SecurityException) {
            throw IllegalStateException("$operation 失败：目录授权已失效，请重新选择 SAF 目录。", e)
        } catch (e: FileNotFoundException) {
            throw IllegalStateException("$operation 失败：文件不存在或已被移动。", e)
        } catch (e: IOException) {
            throw IllegalStateException("$operation 失败：${e.message ?: "I/O 错误"}（可能存储空间不足或提供方已断开）。", e)
        } catch (e: UnsupportedOperationException) {
            throw IllegalStateException("$operation 失败：文档提供方不支持该操作。", e)
        }

    companion object {
        private const val KEY_TREE_URI = "saf.tree.uri"
        private const val MAX_FILE_BYTES = 1_048_576
    }
}
