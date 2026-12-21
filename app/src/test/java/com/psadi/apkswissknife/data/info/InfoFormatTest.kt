package com.psadi.apkswissknife.data.info

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InfoFormatTest {

    @Test
    fun `formatBytes handles zero and units`() {
        assertEquals("0 B", InfoFormat.formatBytes(0))
        assertEquals("0 B", InfoFormat.formatBytes(-5))
        assertEquals("1 KB", InfoFormat.formatBytes(1024))
        assertEquals("1.5 KB", InfoFormat.formatBytes(1536))
        assertEquals("2 MB", InfoFormat.formatBytes(2L * 1024 * 1024))
    }

    @Test
    fun `formatTimestamp returns Unknown for missing time`() {
        assertEquals("Unknown", InfoFormat.formatTimestamp(0))
        assertEquals("Unknown", InfoFormat.formatTimestamp(-1))
    }

    @Test
    fun `abiFromSplitName maps config splits`() {
        assertEquals("arm64-v8a", InfoFormat.abiFromSplitName("config.arm64_v8a"))
        assertEquals("armeabi-v7a", InfoFormat.abiFromSplitName("config.armeabi_v7a"))
        assertEquals("x86_64", InfoFormat.abiFromSplitName("config.x86_64"))
        assertEquals("x86", InfoFormat.abiFromSplitName("config.x86"))
        assertEquals("riscv64", InfoFormat.abiFromSplitName("config.riscv64"))
        assertNull(InfoFormat.abiFromSplitName("config.xxhdpi"))
        assertNull(InfoFormat.abiFromSplitName("base"))
        assertNull(InfoFormat.abiFromSplitName(""))
    }

    @Test
    fun `abisFromZipEntries extracts only lib abi directories`() {
        val abis = InfoFormat.abisFromZipEntries(
            listOf(
                "lib/arm64-v8a/libnative.so",
                "lib/armeabi-v7a/libnative.so",
                "lib/x86_64/libnative.so",
                "lib/arm64-v8a/",
                "classes.dex",
                "lib/readme.txt",
                "assets/lib/fake.so"
            )
        )
        assertEquals(listOf("arm64-v8a", "armeabi-v7a", "x86_64"), abis)
    }

    @Test
    fun `sha256Fingerprint formats empty input correctly`() {
        assertEquals(
            "E3:B0:C4:42:98:FC:1C:14:9A:FB:F4:C8:99:6F:B9:24:" +
                "27:AE:41:E4:64:9B:93:4C:A4:95:99:1B:78:52:B8:55",
            InfoFormat.sha256Fingerprint(ByteArray(0))
        )
    }

    @Test
    fun `protectionLabel maps base protection levels`() {
        assertEquals("normal", InfoFormat.protectionLabel(0))
        assertEquals("dangerous", InfoFormat.protectionLabel(1))
        assertEquals("signature", InfoFormat.protectionLabel(2))
        assertEquals("signature or system", InfoFormat.protectionLabel(3))
        assertEquals("dangerous", InfoFormat.protectionLabel(0x11))
        assertEquals("unknown", InfoFormat.protectionLabel(-1))
    }

    @Test
    fun `jsonEscape escapes quotes backslashes and control chars`() {
        assertEquals("a\\\"b", InfoFormat.jsonEscape("a\"b"))
        assertEquals("a\\\\b", InfoFormat.jsonEscape("a\\b"))
        assertEquals("line1\\nline2", InfoFormat.jsonEscape("line1\nline2"))
        assertEquals("tab\\there", InfoFormat.jsonEscape("tab\there"))
        assertEquals("\\u0001", InfoFormat.jsonEscape("\u0001"))
    }

    @Test
    fun `derived model properties`() {
        val details = sampleDetails()
        assertTrue(details.isSplit)
        assertEquals(3, details.totalSplitCount)
        assertEquals("1 KB", details.formattedSize)
        assertFalse(sampleDetails(splits = emptyList()).isSplit)
        assertEquals(1, sampleDetails(splits = emptyList()).totalSplitCount)
    }

    companion object {
        fun sampleDetails(
            splits: List<SplitApkDetail> = listOf(
                SplitApkDetail("config.arm64_v8a", 2048L, "arm64-v8a"),
                SplitApkDetail("config.en", 512L, null)
            )
        ) = AppDetails(
            packageName = "com.example.app",
            appName = "Example \"App\"",
            versionName = "2.1.0",
            versionCode = 42L,
            minSdk = 26,
            targetSdk = 35,
            apkPath = "/data/app/com.example.app/base.apk",
            installedSizeBytes = 1024L,
            firstInstallTime = 1_700_000_000_000L,
            lastUpdateTime = 1_700_100_000_000L,
            isSystemApp = false,
            isUpdatedSystemApp = false,
            installerPackage = "com.android.vending",
            installerLabel = "Google Play Store",
            signing = SigningDetails(
                source = "APK contents signers",
                hasMultipleSigners = false,
                certificates = listOf(
                    SigningCertificate(
                        sha256 = "AA:BB",
                        subject = "CN=Example",
                        issuer = "CN=Example",
                        validFromMillis = 1_600_000_000_000L,
                        validUntilMillis = 1_800_000_000_000L
                    )
                )
            ),
            splitApks = splits,
            baseAbis = listOf("arm64-v8a"),
            requestedPermissions = listOf(
                PermissionDetail("android.permission.INTERNET", "Internet", "normal", true),
                PermissionDetail("android.permission.CAMERA", "Camera", "dangerous", false)
            ),
            components = ComponentSummary(
                activityCount = 2,
                serviceCount = 1,
                receiverCount = 1,
                providerCount = 0,
                exported = listOf("Activity: com.example.app.MainActivity")
            ),
            storageUsage = StorageUsage(4096L, 512L),
            launchable = true,
            playStoreUrl = "https://play.google.com/store/apps/details?id=com.example.app"
        )
    }
}
