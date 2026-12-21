package com.psadi.apkswissknife.data.install

/**
 * Pure selection-planning helpers used to turn a multi-file selection into one
 * install job per app. Kept free of Android dependencies so it is unit-testable.
 */
internal object BatchPlanner {

    sealed interface Result {
        /** Each inner list holds indices into the input list, one list per app. */
        data class Groups(val groups: List<List<Int>>) : Result
        data class Error(val message: String) : Result
    }

    /**
     * Groups individually selected APK files into per-package buckets using manifest
     * metadata. Files whose manifest cannot be parsed (split APKs, typically) are
     * attached to the single known package; if several distinct packages are present
     * alongside unparseable files the selection is ambiguous and rejected.
     */
    fun groupLoose(metas: List<ApkMetadata>): Result {
        if (metas.isEmpty()) return Result.Error("No APK files found")

        val byPackage = LinkedHashMap<String, MutableList<Int>>()
        metas.forEachIndexed { index, meta ->
            val pkg = meta.packageName
            if (meta.parsed && !pkg.isNullOrBlank()) {
                byPackage.getOrPut(pkg) { ArrayList() }.add(index)
            }
        }
        val unknown = metas.indices.filter { index ->
            val meta = metas[index]
            !(meta.parsed && !meta.packageName.isNullOrBlank())
        }

        return when {
            byPackage.isEmpty() -> Result.Groups(listOf(metas.indices.toList()))

            byPackage.size == 1 -> {
                val all = (byPackage.values.first() + unknown).sorted()
                Result.Groups(listOf(all))
            }

            unknown.isEmpty() -> Result.Groups(byPackage.values.map { it.sorted() })

            else -> Result.Error(
                "Selected files mix several apps with split APKs that cannot be matched. " +
                    "Select one app's base APK with its splits at a time, or pick complete bundles."
            )
        }
    }

}

/**
 * Archive entry classification for bundles (.apks/.xapk/.apkm).
 */
internal object BundleEntries {
    fun isApkEntry(name: String): Boolean = name.lowercase().endsWith(".apk")

    fun isObbEntry(name: String): Boolean = name.lowercase().endsWith(".obb")

    /** Leaf file name of a zip entry, stripping any directory structure. */
    fun leafName(name: String): String =
        name.trim().substringAfterLast('/').substringAfterLast('\\')
}
