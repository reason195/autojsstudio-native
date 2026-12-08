package autojs6.mobile.studio.native.saf

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.FileNotFoundException

data class SafEntry(
    val name: String,
    val size: Long,
    val lastModified: Long,
)

/**
 * User-granted Storage Access Framework folder. No broad storage permissions
 * and no MANAGE_EXTERNAL_STORAGE are used. The URI grant is persisted as-is.
 */
class SafWorkspace(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("studio_prefs", Context.MODE_PRIVATE)

    fun attach(uri: Uri): Boolean {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        return runCatching {
            appContext.contentResolver.takePersistableUriPermission(uri, flags)
            prefs.edit().putString(KEY_TREE_URI, uri.toString()).apply()
            true
        }.getOrElse {
            // Some providers grant read-only access; keep it rather than losing the selection.
            runCatching {
                appContext.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
                prefs.edit().putString(KEY_TREE_URI, uri.toString()).apply()
                true
            }.getOrDefault(false)
        }
    }

    fun detach() {
        val uri = treeUri() ?: return
        runCatching {
            appContext.contentResolver.releasePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        prefs.edit().remove(KEY_TREE_URI).apply()
    }

    fun treeUri(): Uri? = prefs.getString(KEY_TREE_URI, null)
        ?.let { runCatching { Uri.parse(it) }.getOrNull() }

    fun displayName(): String? {
        val uri = treeUri() ?: return null
        return DocumentFile.fromTreeUri(appContext, uri)?.name ?: uri.lastPathSegment
    }

    fun list(): List<SafEntry> {
        val root = root() ?: return emptyList()
        return root.listFiles()
            .filter { it.isFile }
            .map { SafEntry(it.name ?: "(未命名)", it.length(), it.lastModified()) }
            .sortedBy { it.name.lowercase() }
            .take(500)
    }

    fun read(name: String): String {
        val file = find(name) ?: throw FileNotFoundException("工作区中没有文件：$name")
        val stream = appContext.contentResolver.openInputStream(file.uri)
            ?: throw FileNotFoundException("无法读取：$name")
        stream.use { input ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8_192)
            var total = 0
            while (total < MAX_FILE_BYTES) {
                val read = input.read(buffer)
                if (read < 0) break
                output.write(buffer, 0, read)
                total += read
            }
            return String(output.toByteArray(), Charsets.UTF_8)
        }
    }

    fun write(name: String, content: String): String {
        val cleanName = name.trim().ifEmpty { "script.js" }.take(120)
        val existing = find(cleanName)
        val target = existing ?: run {
            val root = root() ?: throw IllegalStateException("尚未选择 SAF 工作区。")
            root.createFile("application/javascript", cleanName)
                ?: root.createFile("text/plain", cleanName)
                ?: throw IllegalStateException("无法在工作区创建文件：$cleanName")
        }
        val stream = appContext.contentResolver.openOutputStream(target.uri, "wt")
            ?: throw IllegalStateException("无法写入：${target.name}")
        stream.use { it.write(content.toByteArray(Charsets.UTF_8)) }
        return target.uri.toString()
    }

    fun delete(name: String): Boolean {
        val file = find(name) ?: return false
        return file.delete()
    }

    private fun find(name: String): DocumentFile? =
        root()?.listFiles()?.firstOrNull { it.isFile && it.name == name }

    private fun root(): DocumentFile? {
        val uri = treeUri() ?: return null
        return DocumentFile.fromTreeUri(appContext, uri)
    }

    companion object {
        private const val KEY_TREE_URI = "saf.tree.uri"
        private const val MAX_FILE_BYTES = 1_048_576
    }
}
