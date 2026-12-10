package com.voicetyping.app.feature.importer

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.voicetyping.app.data.BookIndex
import com.voicetyping.app.data.BookStore
import com.voicetyping.app.data.ImportedChapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException

/** 一次选文件后的完整结果。 */
data class LoadedNovel(
    val fileName: String,
    val suggestedTitle: String,
    val novel: ParsedNovel,
)

/** 把系统文件选择器拿到的 Uri 读成章节，再交给 BookStore 落盘。 */
class TxtNovelImporter(private val context: Context) {

    private val store = BookStore(context)

    fun displayName(uri: Uri): String {
        val projection = arrayOf(OpenableColumns.DISPLAY_NAME)
        try {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (column >= 0) {
                        val value = cursor.getString(column)
                        if (!value.isNullOrBlank()) return value
                    }
                }
            }
        } catch (_: Exception) {
            // 查询失败时退回路径末段，不影响导入。
        }
        return uri.lastPathSegment?.substringAfterLast('/').orEmpty()
    }

    private fun readBytes(uri: Uri): ByteArray {
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw IOException("无法读取该文件")
        val buffer = ByteArrayOutputStream()
        stream.use { input ->
            val chunk = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(chunk)
                if (read < 0) break
                total += read
                if (total > TxtNovelParser.MAX_FILE_BYTES) {
                    throw IOException("文件超过 64 MB，请拆分后再导入")
                }
                buffer.write(chunk, 0, read)
            }
        }
        return buffer.toByteArray()
    }

    suspend fun load(uri: Uri): LoadedNovel = withContext(Dispatchers.IO) {
        val fileName = displayName(uri)
        val baseName = fileName.substringBeforeLast('.').trim().ifBlank { "导入作品" }
        val bytes = readBytes(uri)
        if (bytes.isEmpty()) throw IOException("文件内容为空")
        val (text, charsetName) = TxtNovelParser.decode(bytes)
        val parsed = TxtNovelParser.parse(text, baseName)
        LoadedNovel(
            fileName = fileName.ifBlank { "$baseName.txt" },
            suggestedTitle = baseName,
            novel = parsed.copy(charsetName = charsetName),
        )
    }

    suspend fun save(title: String, chapters: List<ImportedChapter>): BookIndex =
        store.importBook(title = title, chapters = chapters)
}