package com.psadi.apkswissknife.data.info

/** Renders [AppDetails] as readable text or JSON for sharing/export. */
object AppDetailsExport {

    fun toText(details: AppDetails): String = buildString {
        appendLine("APK Swiss Knife — App Info")
        appendLine("Name: ${details.appName}")
        appendLine("Package: ${details.packageName}")
        appendLine("Version: ${details.versionName} (${details.versionCode})")
        appendLine("APK path: ${details.apkPath}")
        appendLine("Installed size: ${details.formattedSize}")
        appendLine("Min SDK: API ${details.minSdk} · Target SDK: API ${details.targetSdk}")
        appendLine("Installed: ${InfoFormat.formatTimestamp(details.firstInstallTime)}")
        appendLine("Last updated: ${InfoFormat.formatTimestamp(details.lastUpdateTime)}")
        appendLine("System app: ${if (details.isSystemApp) "yes" else "no"}" +
            if (details.isUpdatedSystemApp) " (updated system app)" else "")
        appendLine("Installer of record: ${details.installerLabel}" +
            details.installerPackage?.let { " ($it)" }.orEmpty())
        appendLine("Play Store: ${details.playStoreUrl}")
        appendLine()
        appendLine("Signing:")
        val signing = details.signing
        if (signing == null) {
            appendLine("  Unavailable")
        } else {
            appendLine("  Source: ${signing.source}")
            appendLine("  Multiple signers: ${if (signing.hasMultipleSigners) "yes" else "no"}")
            signing.certificates.forEachIndexed { index, cert ->
                appendLine("  Certificate ${index + 1}:")
                appendLine("    SHA-256: ${cert.sha256}")
                appendLine("    Subject: ${cert.subject}")
                appendLine("    Issuer: ${cert.issuer}")
                appendLine("    Validity: ${InfoFormat.formatDate(cert.validFromMillis)} → ${InfoFormat.formatDate(cert.validUntilMillis)}")
            }
        }
        appendLine()
        appendLine("Splits (${details.splitApks.size}):")
        if (details.splitApks.isEmpty()) {
            appendLine("  Universal APK (no split APKs)")
        } else {
            details.splitApks.forEach { split ->
                val abi = split.abi?.let { " [$it]" }.orEmpty()
                appendLine("  ${split.name}$abi — ${split.formattedSize}")
            }
        }
        appendLine("Base ABIs: ${if (details.baseAbis.isEmpty()) "none" else details.baseAbis.joinToString(", ")}")
        appendLine()
        appendLine("Requested permissions (${details.requestedPermissions.size}) — declared in the manifest, not necessarily granted:")
        if (details.requestedPermissions.isEmpty()) {
            appendLine("  None")
        } else {
            details.requestedPermissions.forEach { perm ->
                appendLine("  ${perm.name} (${perm.protection}, ${if (perm.granted) "granted" else "not granted"})")
            }
        }
        appendLine()
        appendLine("Components: ${details.components.totalCount} total " +
            "(${details.components.activityCount} activities, ${details.components.serviceCount} services, " +
            "${details.components.receiverCount} receivers, ${details.components.providerCount} providers)")
        appendLine("Exported components (${details.components.exported.size}):")
        if (details.components.exported.isEmpty()) {
            appendLine("  None")
        } else {
            details.components.exported.forEach { appendLine("  $it") }
        }
        appendLine()
        appendLine("Storage usage:")
        val usage = details.storageUsage
        if (usage == null) {
            appendLine("  Unavailable (requires Usage access permission)")
        } else {
            appendLine("  App data: ${usage.formattedData}")
            appendLine("  Cache: ${usage.formattedCache}")
        }
    }.trimEnd()

    fun toJson(details: AppDetails): String {
        val sb = StringBuilder()
        fun q(value: String) = "\"${InfoFormat.jsonEscape(value)}\""
        sb.append("{\n")
        sb.append("  \"packageName\": ${q(details.packageName)},\n")
        sb.append("  \"appName\": ${q(details.appName)},\n")
        sb.append("  \"versionName\": ${q(details.versionName)},\n")
        sb.append("  \"versionCode\": ${details.versionCode},\n")
        sb.append("  \"minSdk\": ${details.minSdk},\n")
        sb.append("  \"targetSdk\": ${details.targetSdk},\n")
        sb.append("  \"apkPath\": ${q(details.apkPath)},\n")
        sb.append("  \"installedSizeBytes\": ${details.installedSizeBytes},\n")
        sb.append("  \"firstInstallTime\": ${details.firstInstallTime},\n")
        sb.append("  \"lastUpdateTime\": ${details.lastUpdateTime},\n")
        sb.append("  \"isSystemApp\": ${details.isSystemApp},\n")
        sb.append("  \"isUpdatedSystemApp\": ${details.isUpdatedSystemApp},\n")
        sb.append("  \"installerPackage\": ${details.installerPackage?.let(::q) ?: "null"},\n")
        sb.append("  \"installerLabel\": ${q(details.installerLabel)},\n")
        sb.append("  \"launchable\": ${details.launchable},\n")
        sb.append("  \"playStoreUrl\": ${q(details.playStoreUrl)},\n")
        val signing = details.signing
        if (signing == null) {
            sb.append("  \"signing\": null,\n")
        } else {
            sb.append("  \"signing\": {\n")
            sb.append("    \"source\": ${q(signing.source)},\n")
            sb.append("    \"hasMultipleSigners\": ${signing.hasMultipleSigners},\n")
            sb.append("    \"certificates\": [\n")
            signing.certificates.forEachIndexed { index, cert ->
                val comma = if (index < signing.certificates.lastIndex) "," else ""
                sb.append("      {\n")
                sb.append("        \"sha256\": ${q(cert.sha256)},\n")
                sb.append("        \"subject\": ${q(cert.subject)},\n")
                sb.append("        \"issuer\": ${q(cert.issuer)},\n")
                sb.append("        \"validFromMillis\": ${cert.validFromMillis},\n")
                sb.append("        \"validUntilMillis\": ${cert.validUntilMillis}\n")
                sb.append("      }$comma\n")
            }
            sb.append("    ]\n")
            sb.append("  },\n")
        }
        sb.append("  \"splitApks\": [\n")
        details.splitApks.forEachIndexed { index, split ->
            val comma = if (index < details.splitApks.lastIndex) "," else ""
            sb.append("    {\"name\": ${q(split.name)}, \"sizeBytes\": ${split.sizeBytes}, " +
                "\"abi\": ${split.abi?.let(::q) ?: "null"}}$comma\n")
        }
        sb.append("  ],\n")
        sb.append("  \"baseAbis\": [${details.baseAbis.joinToString(", ") { q(it) }}],\n")
        sb.append("  \"requestedPermissions\": [\n")
        details.requestedPermissions.forEachIndexed { index, perm ->
            val comma = if (index < details.requestedPermissions.lastIndex) "," else ""
            sb.append("    {\"name\": ${q(perm.name)}, \"label\": ${q(perm.label)}, " +
                "\"protection\": ${q(perm.protection)}, \"granted\": ${perm.granted}}$comma\n")
        }
        sb.append("  ],\n")
        sb.append("  \"components\": {\n")
        sb.append("    \"activityCount\": ${details.components.activityCount},\n")
        sb.append("    \"serviceCount\": ${details.components.serviceCount},\n")
        sb.append("    \"receiverCount\": ${details.components.receiverCount},\n")
        sb.append("    \"providerCount\": ${details.components.providerCount},\n")
        sb.append("    \"exported\": [${details.components.exported.joinToString(", ") { q(it) }}]\n")
        sb.append("  },\n")
        val usage = details.storageUsage
        if (usage == null) {
            sb.append("  \"storageUsage\": null\n")
        } else {
            sb.append("  \"storageUsage\": {\"dataBytes\": ${usage.dataBytes}, \"cacheBytes\": ${usage.cacheBytes}}\n")
        }
        sb.append("}")
        return sb.toString()
    }
}
