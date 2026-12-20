package com.lingowand.app.core.modelmanager

import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

/**
 * Computes and verifies SHA-256 digests for downloaded offline models.
 */
object IntegrityVerifier {

    fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(16 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString(separator = "") { "%02x".format(it) }
    }

    fun verify(file: File, expectedSha256: String?): Boolean {
        if (!file.exists() || file.length() <= 0L) return false
        if (expectedSha256.isNullOrBlank()) return true
        return computeSha256(file).equals(expectedSha256, ignoreCase = true)
    }
}
