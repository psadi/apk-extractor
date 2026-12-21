package com.psadi.apkswissknife.data.info

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppDetailsExportTest {

    @Test
    fun `text export includes all sections and honest permission wording`() {
        val details = InfoFormatTest.sampleDetails()
        val text = AppDetailsExport.toText(details)

        assertTrue(text.startsWith("APK Swiss Knife — App Info"))
        assertTrue(text.contains("Package: com.example.app"))
        assertTrue(text.contains("Installer of record: Google Play Store (com.android.vending)"))
        assertTrue(text.contains("SHA-256: AA:BB"))
        assertTrue(text.contains("config.arm64_v8a [arm64-v8a] — 2 KB"))
        assertTrue(text.contains("Requested permissions (2)"))
        assertTrue(text.contains("declared in the manifest, not necessarily granted"))
        assertTrue(text.contains("android.permission.CAMERA (dangerous, not granted)"))
        assertTrue(text.contains("Exported components (1)"))
        assertTrue(text.contains("App data: 4 KB"))
        assertTrue(text.contains("Cache: 512 B"))
    }

    @Test
    fun `text export degrades cleanly when optional facts are missing`() {
        val details = InfoFormatTest.sampleDetails(splits = emptyList()).copy(
            signing = null,
            storageUsage = null,
            installerPackage = null,
            installerLabel = "Unknown (sideloaded or not reported)"
        )
        val text = AppDetailsExport.toText(details)
        assertTrue(text.contains("Signing:\n  Unavailable"))
        assertTrue(text.contains("Unavailable (requires Usage access permission)"))
        assertTrue(text.contains("Universal APK (no split APKs)"))
        assertFalse(text.contains("SHA-256:"))
    }

    @Test
    fun `json export is well formed and escapes values`() {
        val details = InfoFormatTest.sampleDetails()
        val json = AppDetailsExport.toJson(details)

        assertTrue(json.startsWith("{"))
        assertTrue(json.endsWith("}"))
        assertTrue(json.contains("\"packageName\": \"com.example.app\""))
        assertTrue(json.contains("\"appName\": \"Example \\\"App\\\"\""))
        assertTrue(json.contains("\"versionCode\": 42"))
        assertTrue(json.contains("\"installerPackage\": \"com.android.vending\""))
        assertTrue(json.contains("\"sha256\": \"AA:BB\""))
        assertTrue(json.contains("\"abi\": \"arm64-v8a\""))
        assertTrue(json.contains("\"granted\": false"))
        assertTrue(json.contains("\"storageUsage\": {\"dataBytes\": 4096, \"cacheBytes\": 512}"))
        assertTrue(json.contains("\"exported\": [\"Activity: com.example.app.MainActivity\"]"))

        // Braces and brackets balance outside string literals.
        assertBalanced(json)
    }

    @Test
    fun `json export can contain null sections`() {
        val details = InfoFormatTest.sampleDetails(splits = emptyList()).copy(
            signing = null,
            storageUsage = null
        )
        val json = AppDetailsExport.toJson(details)
        assertTrue(json.contains("\"signing\": null"))
        assertTrue(json.contains("\"splitApks\": [\n  ]"))
        assertTrue(json.contains("\"storageUsage\": null"))
        assertBalanced(json)
    }

    private fun assertBalanced(json: String) {
        var inString = false
        var escaped = false
        val stack = ArrayDeque<Char>()
        for (ch in json) {
            if (inString) {
                when {
                    escaped -> escaped = false
                    ch == '\\' -> escaped = true
                    ch == '"' -> inString = false
                }
                continue
            }
            when (ch) {
                '"' -> inString = true
                '{' -> stack.addLast('}')
                '[' -> stack.addLast(']')
                '}', ']' -> {
                    val expected = stack.removeLastOrNull()
                    assertTrue("Unexpected $ch", expected == ch)
                }
            }
        }
        assertTrue("Unterminated string", !inString)
        assertTrue("Unclosed structures: $stack", stack.isEmpty())
    }
}
