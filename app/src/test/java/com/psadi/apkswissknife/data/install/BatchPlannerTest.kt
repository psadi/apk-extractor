package com.psadi.apkswissknife.data.install

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchPlannerTest {

    private fun parsed(pkg: String, name: String = "$pkg.apk") = ApkMetadata(
        originName = name,
        parsed = true,
        packageName = pkg
    )

    private fun unparsed(name: String) = ApkMetadata(originName = name)

    @Test
    fun splitsEachDistinctPackageIntoItsOwnGroup() {
        val result = BatchPlanner.groupLoose(
            listOf(
                parsed("com.example.one", "one.apk"),
                parsed("com.example.two", "two.apk"),
                parsed("com.example.three", "three.apk")
            )
        )
        assertTrue(result is BatchPlanner.Result.Groups)
        val groups = (result as BatchPlanner.Result.Groups).groups
        assertEquals(listOf(listOf(0), listOf(1), listOf(2)), groups)
    }

    @Test
    fun baseAndUnparsedSplitsFormOneGroup() {
        val result = BatchPlanner.groupLoose(
            listOf(
                unparsed("split_config.arm64_v8a.apk"),
                parsed("com.example.one", "base.apk"),
                unparsed("split_config.en.apk")
            )
        )
        val groups = (result as BatchPlanner.Result.Groups).groups
        assertEquals(listOf(listOf(0, 1, 2)), groups)
    }

    @Test
    fun multiplePackagesWithUnparsedSplitsAreRejected() {
        val result = BatchPlanner.groupLoose(
            listOf(
                parsed("com.example.one", "one.apk"),
                parsed("com.example.two", "two.apk"),
                unparsed("split_config.en.apk")
            )
        )
        assertTrue(result is BatchPlanner.Result.Error)
    }

    @Test
    fun allUnparsedFilesStayInOneGroupForBaseSelectorToJudge() {
        val result = BatchPlanner.groupLoose(
            listOf(
                unparsed("split_config.en.apk"),
                unparsed("base.apk")
            )
        )
        val groups = (result as BatchPlanner.Result.Groups).groups
        assertEquals(listOf(listOf(0, 1)), groups)
    }

    @Test
    fun samePackageTwiceStaysTogether() {
        val result = BatchPlanner.groupLoose(
            listOf(
                parsed("com.example.one", "one-base.apk"),
                parsed("com.example.one", "one-split.apk"),
                parsed("com.example.two", "two.apk")
            )
        )
        val groups = (result as BatchPlanner.Result.Groups).groups
        assertEquals(listOf(listOf(0, 1), listOf(2)), groups)
    }

    @Test
    fun emptySelectionIsAnError() {
        val result = BatchPlanner.groupLoose(emptyList())
        assertTrue(result is BatchPlanner.Result.Error)
    }

    @Test
    fun classifiesBundleEntries() {
        assertTrue(BundleEntries.isApkEntry("splits/base.apk"))
        assertTrue(BundleEntries.isObbEntry("Android/obb/com.example.app/main.1.com.example.app.obb"))
        assertTrue(!BundleEntries.isApkEntry("Android/obb/com.example.app/main.obb"))
        assertTrue(!BundleEntries.isObbEntry("ic_launcher.png"))
    }

    @Test
    fun extractsLeafNameFromEntryPaths() {
        assertEquals("main.1.com.example.app.obb", BundleEntries.leafName("Android/obb/com.example.app/main.1.com.example.app.obb"))
        assertEquals("base.apk", BundleEntries.leafName("splits\\base.apk"))
        assertEquals("config.apk", BundleEntries.leafName("config.apk"))
    }
}
