package io.github.bancott.deepport.data.dsh.remote

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** DSH Remote 的账号/设备接口（托管服务 dsh.r2049.cn）。 */
class RemoteAuth(private val context: Context) {

    data class HostInfo(
        val deviceId: String,
        val name: String,
        val platform: String,
        val identityKey: String,
        val harnessVersion: String,
    )

    private val prefs = context.getSharedPreferences("dsh_remote_auth", Context.MODE_PRIVATE)

    var accountToken: String
        get() = prefs.getString("account_token", "").orEmpty()
        set(value) = prefs.edit().putString("account_token", value).apply()

    var accessToken: String
        get() = prefs.getString("access_token", "").orEmpty()
        set(value) = prefs.edit().putString("access_token", value).apply()

    var refreshToken: String
        get() = prefs.getString("refresh_token", "").orEmpty()
        set(value) = prefs.edit().putString("refresh_token", value).apply()

    private fun request(
        path: String,
        method: String,
        token: String?,
        body: JSONObject? = null,
    ): JSONObject {
        val conn = (URL(BASE + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 20_000
            if (token != null) setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
        }
        try {
            if (body != null) {
                conn.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IllegalStateException("$path HTTP $code: ${text.take(200)}")
            return if (text.isBlank()) JSONObject() else JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    /** 用账号 token 注册本机 client 设备，成功后保存设备 token。 */
    fun register(identity: RemoteIdentity) {
        val body = JSONObject()
            .put("v", 1)
            .put(
                "device",
                JSONObject()
                    .put("deviceId", identity.deviceId)
                    .put("name", identity.name)
                    .put("role", "client")
                    .put("platform", identity.platform)
                    .put("identityKey", identity.publicKey)
                    .put("clientVersion", "0.6.7"),
            )
        val res = request("/api/v1/devices/register", "POST", accountToken, body)
        accessToken = res.optString("accessToken")
        refreshToken = res.optString("refreshToken")
    }

    fun refresh() {
        val body = JSONObject()
            .put("deviceId", RemoteIdentity.loadOrCreate(context).deviceId)
            .put("refreshToken", refreshToken)
        val res = request("/api/v1/auth/refresh", "POST", null, body)
        accessToken = res.optString("accessToken")
        refreshToken = res.optString("refreshToken")
    }

    fun hosts(identity: RemoteIdentity): List<HostInfo> {
        val res = request("/api/v1/devices", "GET", accessToken)
        val arr = res.optJSONArray("items") ?: return emptyList()
        val out = ArrayList<HostInfo>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("role") != "host") continue
            val full = request("/api/v1/devices/" + o.optString("deviceId"), "GET", accessToken)
            out += HostInfo(
                deviceId = full.optString("deviceId"),
                name = full.optString("name"),
                platform = full.optString("platform"),
                identityKey = full.optString("identityKey"),
                harnessVersion = full.optString("harnessVersion"),
            )
        }
        return out
    }

    fun accountMe(): JSONObject = request("/api/v1/auth/me", "GET", accountToken)

    companion object {
        const val BASE = "https://dsh.r2049.cn"
    }
}
