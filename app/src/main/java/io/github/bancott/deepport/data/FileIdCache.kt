package io.github.bancott.deepport.data

import android.content.Context

/**
 * 附件上传后拿到的 `file_id` 缓存（跨进程）。
 *
 * 之前只放在内存的 HashMap 里，冷启动就没了——只要历史消息里带附件，
 * 下次发消息会把历史附件**全部重传一遍**，既费流量又慢，还会把图片读进内存造成峰值。
 *
 * 这里按 `baseUrl + 本地路径` 存下来，24 小时内直接复用。
 * 过期不清理也不会出错，只是会重新上传一次；换 baseUrl 或换 Key 时 key 不同，自然不复用。
 */
class FileIdCache(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("ds_file_ids", Context.MODE_PRIVATE)

    private companion object {
        /** file_id 有有效期，超过这个时长就当作失效，重新上传 */
        const val TTL_MS = 24L * 60 * 60 * 1000
    }

    private fun key(baseUrl: String, path: String): String =
        baseUrl.trimEnd('/') + "|" + path

    fun get(baseUrl: String, path: String): String? {
        if (baseUrl.isBlank() || path.isBlank()) return null
        val raw = prefs.getString(key(baseUrl, path), null) ?: return null
        val sep = raw.indexOf('|')
        if (sep <= 0) return null
        val at = raw.substring(0, sep).toLongOrNull() ?: return null
        val id = raw.substring(sep + 1)
        if (id.isBlank() || System.currentTimeMillis() - at > TTL_MS) return null
        return id
    }

    fun put(baseUrl: String, path: String, fileId: String) {
        if (baseUrl.isBlank() || path.isBlank() || fileId.isBlank()) return
        prefs.edit()
            .putString(key(baseUrl, path), System.currentTimeMillis().toString() + "|" + fileId)
            .apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }
}
