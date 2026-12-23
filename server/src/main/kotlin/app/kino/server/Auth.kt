package app.kino.server

import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * [password] null means open access. [secret] signs sessions, QR codes and player links; rotating it
 * signs out every device at once.
 */
class Auth(
    private val password: () -> String?,
    private val secret: () -> ByteArray,
    private val now: () -> Long = System::currentTimeMillis,
) {
    enum class Result { OK, WRONG, LOCKED }

    private class Failures(val count: Int, val lockedUntil: Long)

    private val failures = ConcurrentHashMap<String, Failures>()

    val required: Boolean get() = password() != null

    fun check(candidate: String, peer: String): Result {
        val expected = password() ?: return Result.OK
        val f = failures[peer]
        if (f != null && f.lockedUntil > now()) return Result.LOCKED
        if (same(candidate, expected)) {
            failures.remove(peer)
            return Result.OK
        }
        failures.compute(peer) { _, old ->
            val n = (old?.count ?: 0) + 1
            // Five free attempts, then 30 s, 60 s, 120 s ... up to 15 minutes.
            val wait = if (n < 5) 0L else minOf(30_000L shl minOf(n - 5, 5), 900_000L)
            Failures(n, now() + wait)
        }
        return Result.WRONG
    }

    fun lockSeconds(peer: String): Long =
        failures[peer]?.let { ((it.lockedUntil - now() + 999) / 1000).coerceAtLeast(0) } ?: 0

    fun session(): String = sign("session")
    fun isSession(token: String?): Boolean = token != null && same(token, session())

    /** Short-lived token inside the QR code, so a photographed code is useless later. */
    fun pairingToken(validMs: Long = 10 * 60_000): String {
        val until = ((now() + validMs) / 1000).toString(36)
        return until + "." + sign("pair:$until")
    }

    fun isPairing(token: String): Boolean {
        val until = token.substringBefore('.')
        val seconds = until.toLongOrNull(36) ?: return false
        return seconds * 1000 > now() && same(token.substringAfter('.', ""), sign("pair:$until"))
    }

    /** Grants read access to exactly one file, for player apps, which don't share the browser's cookie. */
    fun linkToken(path: List<String>): String = sign("link:" + path.joinToString("/"))
    fun isLink(token: String, path: List<String>): Boolean = same(token, linkToken(path))

    private fun sign(text: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret(), "HmacSHA256"))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(text.toByteArray()).copyOf(16))
    }

    private fun same(a: String, b: String) = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())
}
