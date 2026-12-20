package com.psadi.apkswissknife.data.install

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BaseApkSelectorTest {

    private fun base(
        name: String = "base.apk",
        pkg: String = "com.example.app",
        versionCode: Long = 10L,
        splitNames: List<String> = emptyList()
    ) = ApkMetadata(
        originName = name,
        parsed = true,
        packageName = pkg,
        versionCode = versionCode,
        versionName = "1.0",
        splitNames = splitNames
    )

    private fun unparsed(name: String) = ApkMetadata(originName = name)

    private fun selectedIndex(candidates: List<ApkMetadata>): Int {
        val result = BaseApkSelector.select(candidates)
        assertTrue("Expected selection, got $result", result is BaseApkSelector.Selection.Selected)
        return (result as BaseApkSelector.Selection.Selected).index
    }

    private fun assertError(candidates: List<ApkMetadata>) {
        val result = BaseApkSelector.select(candidates)
        assertTrue("Expected error, got $result", result is BaseApkSelector.Selection.Error)
    }

    @Test
    fun selectsBaseUsingManifestMetadata() {
        // Splits are not parseable with getPackageArchiveInfo, so their metadata is absent.
        val candidates = listOf(
            base(),
            unparsed("split_config.arm64_v8a.apk"),
            unparsed("split_config.xxhdpi.apk")
        )
        assertEquals(0, selectedIndex(candidates))
    }

    @Test
    fun selectsBaseRegardlessOfEntryOrder() {
        val candidates = listOf(
            unparsed("split_config.en.apk"),
            base(name = "base.apk"),
            unparsed("split_config.arm64_v8a.apk")
        )
        assertEquals(1, selectedIndex(candidates))
    }

    @Test
    fun prefersBaseEvenWhenSplitNamesAreReportedOnIt() {
        val candidates = listOf(
            base(name = "base.apk", splitNames = listOf("config.en")),
            base(name = "split_config.en.apk", splitNames = listOf("config.en"))
        )
        assertEquals(0, selectedIndex(candidates))
    }

    @Test
    fun fallsBackToConventionalBaseNameWhenNothingParsed() {
        val candidates = listOf(
            unparsed("split_config.arm64_v8a.apk"),
            unparsed("base.apk")
        )
        assertEquals(1, selectedIndex(candidates))
    }

    @Test
    fun recognisesBundletoolMasterBaseName() {
        val candidates = listOf(
            unparsed("splits/base-en.apk"),
            unparsed("splits/base-master.apk"),
            unparsed("splits/base-arm64_v8a.apk")
        )
        assertEquals(1, selectedIndex(candidates))
    }

    @Test
    fun singleMonolithicApkIsSelected() {
        val candidates = listOf(unparsed("myapp.apk"))
        assertEquals(0, selectedIndex(candidates))
    }

    @Test
    fun rejectsSingleSplitLookingApkWithoutMetadata() {
        assertError(listOf(unparsed("split_config.arm64_v8a.apk")))
    }

    @Test
    fun rejectsMultiplePackages() {
        val candidates = listOf(
            base(pkg = "com.example.one"),
            base(name = "other.apk", pkg = "com.example.two")
        )
        assertError(candidates)
    }

    @Test
    fun rejectsSplitOnlySelectionWithMetadata() {
        val candidates = listOf(
            base(name = "split_config.en.apk", splitNames = listOf("config.en")),
            base(name = "split_config.arm64_v8a.apk", splitNames = listOf("config.arm64_v8a"))
        )
        assertError(candidates)
    }

    @Test
    fun rejectsAmbiguousSelectionWithoutMetadata() {
        val candidates = listOf(
            unparsed("first.apk"),
            unparsed("second.apk")
        )
        assertError(candidates)
    }

    @Test
    fun rejectsMultipleBaseApksWithMetadata() {
        val candidates = listOf(
            base(name = "first.apk"),
            base(name = "second.apk")
        )
        assertError(candidates)
    }

    @Test
    fun rejectsEmptySelection() {
        assertError(emptyList())
    }
}
