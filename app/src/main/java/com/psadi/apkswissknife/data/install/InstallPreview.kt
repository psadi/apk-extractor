package com.psadi.apkswissknife.data.install

import android.net.Uri

/**
 * Summary of one app selected for installation, written before anything is committed
 * to the package installer, so the pre-install sheet can show what will be installed.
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
    val blockedReason: String? = null,
    val obbCount: Int = 0,
    val obbBytes: Long = 0L,
    val obbCopySupported: Boolean = false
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

/**
 * A batch of one or more apps selected together. [sourceUris] is parallel to [apps];
 * each entry lists the user-selected URIs that make up that app so the installer can
 * stage and install it as its own queued job.
 */
data class InstallBatch(
    val apps: List<InstallPreview>,
    val sourceUris: List<List<Uri>> = emptyList(),
    val batchBlockedReason: String? = null
) {
    val totalBytes: Long get() = apps.sumOf { it.totalBytes }
    val totalObbCount: Int get() = apps.sumOf { it.obbCount }
    val totalObbBytes: Long get() = apps.sumOf { it.obbBytes }
    val hasObb: Boolean get() = apps.any { it.obbCount > 0 }
    val anyObbCopySupported: Boolean get() = apps.any { it.obbCount > 0 && it.obbCopySupported }
    val isSingle: Boolean get() = apps.size == 1
    val canConfirm: Boolean
        get() = batchBlockedReason == null && apps.isNotEmpty() && apps.none { it.blockedReason != null }
}

sealed interface PreviewOutcome {
    data class Ready(val batch: InstallBatch) : PreviewOutcome
    data class Unavailable(val message: String) : PreviewOutcome
}
