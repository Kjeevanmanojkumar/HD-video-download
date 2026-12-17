package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.net.URI
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object SecurityUtils {
    private val allowedSchemes = setOf("http", "https")
    private val sensitiveQueryParams = Regex(
        "(?i)(token|auth|sig|signature|cookie|ndus|pass|password|key|secret|expires|st)=[^&\\s]+"
    )

    fun isValidWebUrl(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > 4096) return false
        return runCatching {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase() ?: return false
            scheme in allowedSchemes && !uri.host.isNullOrBlank()
        }.getOrDefault(false)
    }

    fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        return runCatching {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase() ?: "https"
            val host = uri.host?.lowercase() ?: return trimmed
            val port = if (uri.port != -1 && uri.port != 80 && uri.port != 443) ":${uri.port}" else ""
            val path = (uri.rawPath ?: "").ifEmpty { "/" }
            val query = uri.rawQuery?.let { "?$it" } ?: ""
            "$scheme://$host$port$path$query"
        }.getOrDefault(trimmed)
    }

    fun extractHost(url: String): String =
        runCatching { URI(url.trim()).host?.lowercase()?.removePrefix("www.") ?: "unknown" }
            .getOrDefault("unknown")

    fun sanitizeFilename(rawName: String, fallbackExt: String = "mp4"): String {
        val withoutTraversal = rawName
            .replace("..", "_")
            .replace("/", "_")
            .replace("\\", "_")
        val cleaned = withoutTraversal
            .replace(Regex("[<>:\"|?*\\u0000-\\u001F]"), "_")
            .trim()
            .trim('.')
            .take(120)
        val base = cleaned.ifBlank { "video_${System.currentTimeMillis()}" }
        return if (base.contains('.')) base else "$base.$fallbackExt"
    }

    fun resolveSafeChildFile(baseDir: File, fileName: String): File {
        val safeName = sanitizeFilename(fileName)
        val candidate = File(baseDir, safeName)
        val baseCanonical = baseDir.canonicalPath
        val candidateCanonical = candidate.canonicalPath
        require(
            candidateCanonical == baseCanonical ||
                candidateCanonical.startsWith(baseCanonical + File.separator)
        ) {
            "Unsafe destination path rejected"
        }
        return candidate
    }

    fun redactSensitive(input: String?): String {
        if (input.isNullOrBlank()) return ""
        return input
            .replace(sensitiveQueryParams) { match ->
                val eqIdx = match.value.indexOf('=')
                if (eqIdx > 0) "${match.value.substring(0, eqIdx)}=[REDACTED]" else "[REDACTED]"
            }
            .replace(Regex("(?i)(Cookie|Authorization|Set-Cookie):\\s*[^\\r\\n]+")) {
                "${it.groupValues[1]}: [REDACTED]"
            }
    }
}

class SecureCookieVault(context: Context) {
    private val prefs = context.getSharedPreferences("secure_site_vault", Context.MODE_PRIVATE)

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "uhd_downloader_cookie_aes_key"
        private const val AES_GCM = "AES/GCM/NoPadding"
    }

    private fun getOrCreateSecretKey(): SecretKey? = runCatching {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        generator.generateKey()
    }.getOrNull()

    fun saveSiteCookie(domainKey: String, cookieHeader: String) {
        val trimmed = cookieHeader.trim()
        if (trimmed.isEmpty()) {
            prefs.edit().remove("cookie_$domainKey").apply()
            return
        }
        val key = getOrCreateSecretKey()
        if (key == null) {
            // Fallback in environments without hardware/AndroidKeyStore (e.g. unit tests)
            val encoded = Base64.encodeToString(trimmed.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            prefs.edit().putString("cookie_$domainKey", "b64:$encoded").apply()
            return
        }
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val cipherText = cipher.doFinal(trimmed.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + cipherText.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(cipherText, 0, combined, 1 + iv.size, cipherText.size)
        val b64 = Base64.encodeToString(combined, Base64.NO_WRAP)
        prefs.edit().putString("cookie_$domainKey", "gcm:$b64").apply()
    }

    fun getSiteCookie(domainKey: String): String? {
        val stored = prefs.getString("cookie_$domainKey", null) ?: return null
        return runCatching {
            when {
                stored.startsWith("b64:") -> {
                    String(Base64.decode(stored.removePrefix("b64:"), Base64.NO_WRAP), Charsets.UTF_8)
                }
                stored.startsWith("gcm:") -> {
                    val key = getOrCreateSecretKey() ?: return null
                    val raw = Base64.decode(stored.removePrefix("gcm:"), Base64.NO_WRAP)
                    val ivLen = raw[0].toInt() and 0xFF
                    val iv = raw.copyOfRange(1, 1 + ivLen)
                    val cipherText = raw.copyOfRange(1 + ivLen, raw.size)
                    val cipher = Cipher.getInstance(AES_GCM)
                    cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                    String(cipher.doFinal(cipherText), Charsets.UTF_8)
                }
                else -> null
            }
        }.getOrNull()
    }

    fun hasSiteCookie(domainKey: String): Boolean = !getSiteCookie(domainKey).isNullOrBlank()

    fun clearAll() {
        prefs.edit().clear().apply()
    }
}
