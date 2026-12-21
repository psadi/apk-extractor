package com.psadi.apkswissknife.data.install

/**
 * Summary of a user-selected install written before anything is committed to the
 * package installer, so the pre-install sheet can show what will be installed.
 */
data class InstallPreview(
    val appName: String,
    val packageName: String?,
    val versionName: String?,
    val versionCode: Long,
    val totalBytes: Long,
    val apkCount: Int,
    val splitCount: Int,
    val permissions: List<String>,
    val blockedReason: String? = null
) {
    companion object {
        fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return "0 B"
            val units = arrayOf("B", "KB", "MB", "GB")
            val group = (Math.log10(bytes.toDouble()) / Math.log10(1024.0)).toInt().coerceIn(0, units.lastIndex)
            val value = bytes / Math.pow(1024.0, group.toDouble())
            return String.format(java.util.Locale.US, if (group == 0) "%.0f %s" else "%.2f %s", value, units[group])
        }

        /** Turns `android.permission.INTERNET` into `INTERNET`; leaves custom names intact. */
        fun shortPermissionName(name: String): String =
            name.substringAfterLast('.').ifBlank { name }
    }
}

sealed interface PreviewOutcome {
    data class Ready(val preview: InstallPreview) : PreviewOutcome
    data class Unavailable(val message: String) : PreviewOutcome
}
