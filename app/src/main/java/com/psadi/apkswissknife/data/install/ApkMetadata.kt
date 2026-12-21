package com.psadi.apkswissknife.data.install

/**
 * Metadata read from one APK file before installation.
 *
 * [parsed] is false when PackageManager could not parse the archive (for example a
 * split APK, which `getPackageArchiveInfo` returns null for, or an unreadable file).
 */
internal data class ApkMetadata(
    val originName: String,
    val parsed: Boolean = false,
    val packageName: String? = null,
    val versionCode: Long = 0L,
    val versionName: String? = null,
    val splitNames: List<String> = emptyList(),
    val signingCertHashes: Set<String> = emptySet(),
    val label: String? = null,
    val permissions: List<String> = emptyList()
)

/**
 * Picks the single base APK out of a set of APK files using manifest metadata first
 * and archive names only as a fallback. Entry names are never trusted when the
 * manifest was readable.
 */
internal object BaseApkSelector {

    sealed interface Selection {
        data class Selected(val index: Int) : Selection
        data class Error(val message: String) : Selection
    }

    fun select(candidates: List<ApkMetadata>): Selection {
        if (candidates.isEmpty()) return Selection.Error("No APK files to install")

        val parsed = candidates.withIndex().filter { it.value.parsed }
        if (parsed.isNotEmpty()) {
            val packages = parsed.mapNotNull { it.value.packageName }
                .filter { it.isNotBlank() }
                .distinct()
            if (packages.size > 1) {
                return Selection.Error(
                    "Selected APKs belong to different packages: ${packages.sorted().joinToString(", ")}"
                )
            }

            val namedBase = parsed.filter { isStandardBaseName(it.value.originName) }
            if (namedBase.size == 1) return Selection.Selected(namedBase.single().index)
            if (namedBase.size > 1) {
                return Selection.Error("Multiple base APKs found; select one app's base APK plus its splits")
            }

            val manifestBase = parsed.filter { it.value.splitNames.isEmpty() }
            if (manifestBase.size == 1) return Selection.Selected(manifestBase.single().index)
            if (manifestBase.isEmpty()) {
                return Selection.Error(
                    "No base APK found: the selected files are split APKs only. Select base.apk or the full bundle."
                )
            }
            return Selection.Error("Multiple base APKs found; select one app's base APK plus its splits")
        }

        // No manifest could be parsed. Fall back to conventional names.
        val namedBase = candidates.withIndex().filter { isStandardBaseName(it.value.originName) }
        if (namedBase.size == 1) return Selection.Selected(namedBase.single().index)
        if (namedBase.size > 1) {
            return Selection.Error("Multiple base APKs found; select one app's base APK plus its splits")
        }
        if (candidates.size == 1) {
            val only = candidates.single()
            if (looksLikeSplitName(only.originName)) {
                return Selection.Error(
                    "Selected APK looks like a split APK; select base.apk or the complete archive instead."
                )
            }
            return Selection.Selected(0)
        }
        return Selection.Error(
            "Could not identify the base APK among the selected files. Include base.apk or use the full .apks/.xapk/.apkm bundle."
        )
    }

    fun isStandardBaseName(name: String): Boolean {
        val leaf = leafName(name)
        return leaf == "base.apk" || leaf == "base-master.apk"
    }

    private fun looksLikeSplitName(name: String): Boolean {
        val leaf = leafName(name)
        if (leaf == "base-master.apk") return false
        return leaf.startsWith("split_") ||
            leaf.startsWith("split-") ||
            leaf.startsWith("config.") ||
            leaf.startsWith("config_") ||
            leaf.startsWith("base-")
    }

    private fun leafName(name: String): String =
        name.trim().substringAfterLast('/').substringAfterLast('\\').lowercase()
}
