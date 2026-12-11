package com.voicetyping.app.data.sync

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * 上次同步基线：key -> 两端指纹。
 *
 * 三方比对依赖它区分「本地改过」和「远端改过」，文件一旦损坏按空基线处理，
 * 下次同步会退化成保守策略（两端都有差异时保留双份），不会误覆盖。
 */
class SyncStateStore(context: Context) {

    private val file = File(context.filesDir, "sync/baseline.json")

    fun load(): Map<String, SyncBaseline> {
        if (!file.isFile) return emptyMap()
        val text = runCatching { file.readText() }.getOrNull().orEmpty()
        if (text.isBlank()) return emptyMap()
        return try {
            val root = JSONObject(text)
            val items = root.optJSONObject("files") ?: return emptyMap()
            buildMap {
                items.keys().forEach { key ->
                    val obj = items.optJSONObject(key) ?: return@forEach
                    put(
                        key,
                        SyncBaseline(
                            key = key,
                            size = obj.optLong("size"),
                            localModified = obj.optLong("local"),
                            remoteModified = obj.optLong("remote"),
                        ),
                    )
                }
            }
        } catch (_: org.json.JSONException) {
            emptyMap()
        }
    }

    fun save(baselines: Map<String, SyncBaseline>) {
        file.parentFile?.mkdirs()
        val files = JSONObject()
        baselines.values.sortedBy { it.key }.forEach { record ->
            files.put(
                record.key,
                JSONObject()
                    .put("size", record.size)
                    .put("local", record.localModified)
                    .put("remote", record.remoteModified),
            )
        }
        val root = JSONObject().put("version", 1).put("files", files)
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(root.toString())
        if (file.exists()) file.delete()
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
    }
}