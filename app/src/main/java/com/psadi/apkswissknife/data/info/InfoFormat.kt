package com.psadi.apkswissknife.data.info

import java.security.MessageDigest
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Pure helpers used by the info hub, kept Android-free so they are unit testable. */
object InfoFormat {

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val digitGroups = (Math.log10(bytes.toDouble()) / Math.log10(1024.0)).toInt().coerceIn(0, units.size - 1)
        val format = DecimalFormat("#,##0.#")
        return "${format.format(bytes / Math.pow(1024.0, digitGroups.toDouble()))} ${units[digitGroups]}"
    }

    fun formatTimestamp(millis: Long): String {
        if (millis <= 0L) return "Unknown"
        val sdf = SimpleDateFormat("MMM d, yyyy HH:mm", Locale.getDefault())
        return sdf.format(Date(millis))
    }

    fun formatDate(millis: Long): String {
        if (millis <= 0L) return "Unknown"
        val sdf = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
        return sdf.format(Date(millis))
    }

    /** Maps a split name such as `config.arm64_v8a` to the ABI it targets. */
    fun abiFromSplitName(splitName: String): String? {
        val candidate = splitName.trim().removePrefix("config.").lowercase(Locale.US)
        return when (candidate) {
            "arm64_v8a" -> "arm64-v8a"
            "armeabi_v7a" -> "armeabi-v7a"
            "armeabi" -> "armeabi"
            "x86" -> "x86"
            "x86_64" -> "x86_64"
            "mips" -> "mips"
            "mips64" -> "mips64"
            "riscv64" -> "riscv64"
            else -> null
        }
    }

    /** Extracts the ABIs referenced by `lib/<abi>/...` entries of an APK zip listing. */
    fun abisFromZipEntries(entryNames: List<String>): List<String> {
        return entryNames.mapNotNull { name ->
            val trimmed = name.trimStart('/')
            if (!trimmed.startsWith("lib/")) return@mapNotNull null
            val rest = trimmed.removePrefix("lib/")
            if (!rest.contains('/')) return@mapNotNull null
            rest.substringBefore('/').takeIf { it.isNotBlank() }
        }.distinct().sorted()
    }

    /** Uppercase, colon separated SHA-256 fingerprint of a DER encoded certificate. */
    fun sha256Fingerprint(certDer: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(certDer)
        return digest.joinToString(":") { "%02X".format(it) }
    }

    /** Maps a raw PackageManager protectionLevel to a plain label. */
    fun protectionLabel(protectionLevel: Int): String {
        if (protectionLevel < 0) return "unknown"
        return when (protectionLevel and 0x0f) {
            0 -> "normal"
            1 -> "dangerous"
            2 -> "signature"
            3 -> "signature or system"
            else -> "other"
        }
    }

    fun jsonEscape(value: String): String {
        val sb = StringBuilder(value.length + 8)
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> if (ch < ' ') {
                    sb.append("\\u").append("%04x".format(ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        return sb.toString()
    }
}
