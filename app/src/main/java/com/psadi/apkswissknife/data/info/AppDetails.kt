package com.psadi.apkswissknife.data.info

/** Full picture of an installed package for the info hub. */
data class AppDetails(
    val packageName: String,
    val appName: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int,
    val targetSdk: Int,
    val apkPath: String,
    val installedSizeBytes: Long,
    val firstInstallTime: Long,
    val lastUpdateTime: Long,
    val isSystemApp: Boolean,
    val isUpdatedSystemApp: Boolean,
    val installerPackage: String?,
    val installerLabel: String,
    val signing: SigningDetails?,
    val splitApks: List<SplitApkDetail>,
    val baseAbis: List<String>,
    val requestedPermissions: List<PermissionDetail>,
    val components: ComponentSummary,
    val storageUsage: StorageUsage?,
    val launchable: Boolean,
    val playStoreUrl: String
) {
    val isSplit: Boolean get() = splitApks.isNotEmpty()
    val totalSplitCount: Int get() = if (isSplit) splitApks.size + 1 else 1
    val formattedSize: String get() = InfoFormat.formatBytes(installedSizeBytes)
}

data class SplitApkDetail(
    val name: String,
    val sizeBytes: Long,
    val abi: String?
) {
    val formattedSize: String get() = InfoFormat.formatBytes(sizeBytes)
}

/** Signing certificate parsed from the package's signing block (never fetched remotely). */
data class SigningCertificate(
    val sha256: String,
    val subject: String,
    val issuer: String,
    val validFromMillis: Long,
    val validUntilMillis: Long
)

data class SigningDetails(
    val source: String,
    val hasMultipleSigners: Boolean,
    val certificates: List<SigningCertificate>
)

/**
 * A permission the app *requests* in its manifest. [granted] reflects the current
 * OS grant state and may be false even for permissions the app declares.
 */
data class PermissionDetail(
    val name: String,
    val label: String,
    val protection: String,
    val granted: Boolean
)

data class ComponentSummary(
    val activityCount: Int,
    val serviceCount: Int,
    val receiverCount: Int,
    val providerCount: Int,
    val exported: List<String>
) {
    val totalCount: Int get() = activityCount + serviceCount + receiverCount + providerCount
}

data class StorageUsage(
    val dataBytes: Long,
    val cacheBytes: Long
) {
    val formattedData: String get() = InfoFormat.formatBytes(dataBytes)
    val formattedCache: String get() = InfoFormat.formatBytes(cacheBytes)
}
