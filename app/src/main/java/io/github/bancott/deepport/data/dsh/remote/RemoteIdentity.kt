package io.github.bancott.deepport.data.dsh.remote

import android.content.Context
import org.bouncycastle.math.ec.rfc7748.X25519
import java.security.SecureRandom
import java.util.Base64

/** DSH Remote 设备身份：ULID + X25519 密钥对，base64url 编码。 */
class RemoteIdentity private constructor(
    val deviceId: String,
    val name: String,
    val platform: String,
    val publicKey: String,
    val privateKey: String,
) {
    companion object {
        private const val PREFS = "dsh_remote_identity"
        private const val KEY_ID = "device_id"
        private const val KEY_NAME = "name"
        private const val KEY_PLATFORM = "platform"
        private const val KEY_PUB = "public_key"
        private const val KEY_PRIV = "private_key"
        private const val CROCKFORD = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

        fun loadOrCreate(context: Context): RemoteIdentity {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val saved = prefs.getString(KEY_PRIV, null)
            if (saved != null) {
                return RemoteIdentity(
                    deviceId = prefs.getString(KEY_ID, "").orEmpty(),
                    name = prefs.getString(KEY_NAME, "").orEmpty(),
                    platform = prefs.getString(KEY_PLATFORM, "android").orEmpty(),
                    publicKey = prefs.getString(KEY_PUB, "").orEmpty(),
                    privateKey = saved,
                )
            }
            val priv = ByteArray(32)
            SecureRandom().nextBytes(priv)
            val pub = ByteArray(32)
            X25519.generatePublicKey(priv, 0, pub, 0)

            val identity = RemoteIdentity(
                deviceId = ulid(),
                name = android.os.Build.MODEL.ifBlank { "Android" },
                platform = "android",
                publicKey = b64url(pub),
                privateKey = b64url(priv),
            )
            prefs.edit()
                .putString(KEY_ID, identity.deviceId)
                .putString(KEY_NAME, identity.name)
                .putString(KEY_PLATFORM, identity.platform)
                .putString(KEY_PUB, identity.publicKey)
                .putString(KEY_PRIV, identity.privateKey)
                .apply()
            return identity
        }

        fun b64url(bytes: ByteArray): String =
            Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

        fun ulid(): String {
            var time = System.currentTimeMillis()
            val chars = CharArray(26)
            for (i in 9 downTo 0) {
                chars[i] = CROCKFORD[(time % 32).toInt()]
                time /= 32
            }
            val rand = ByteArray(16)
            SecureRandom().nextBytes(rand)
            for (i in 0 until 16) {
                chars[10 + i] = CROCKFORD[(rand[i].toInt() and 0xFF) % 32]
            }
            return String(chars)
        }
    }
}
