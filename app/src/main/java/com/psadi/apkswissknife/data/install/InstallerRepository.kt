package com.psadi.apkswissknife.data.install

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.OpenableColumns
import com.psadi.apkswissknife.data.model.AppInfo
import com.psadi.apkswissknife.data.model.ExtractedApk
import com.psadi.apkswissknife.util.InstallReceiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/**
 * Single installation engine for every install path in the app:
 *  - installed app (single APK or base + splits)
 *  - extracted backups (.apk, .apks, directory of APKs)
 *  - SAF / content URIs (.apk, .apks, .xapk, .apkm), possibly several apps at once
 *
 * Content URIs are copied to the app cache before zip parsing because SAF streams
 * are not reliably seekable. The staging directory is removed after the session has
 * been committed (or abandoned).
 */
class InstallerRepository(private val context: Context) {

    private val packageManager: PackageManager
        get() = context.packageManager

    private data class StagedApk(val file: File, val originName: String)

    /** [displayName] is the leaf file name (used when copying OBB files to Android/obb/<pkg>). */
    private data class StagedFile(val file: File, val displayName: String)

    private data class Unpacked(val apks: List<StagedApk>, val obbs: List<StagedFile>)

    /** One app's worth of staged files plus the URIs the user selected for it. */
    private data class SelectionGroup(
        val uris: List<Uri>,
        val apks: List<StagedApk>,
        val obbs: List<StagedFile>
    )

    private enum class ArchiveKind { APK, BUNDLE, UNKNOWN }

    private class InstallException(message: String) : Exception(message)

    suspend fun installInstalledApp(appInfo: AppInfo): InstallOutcome = withContext(Dispatchers.IO) {
        if (!canInstallPackages()) return@withContext InstallOutcome.NeedsPermission(appInfo.appName)
        val baseFile = File(appInfo.apkPath)
        if (!baseFile.exists()) return@withContext InstallOutcome.Rejected("Source APK not found")

        val apks = buildList {
            add(StagedApk(baseFile, baseFile.name))
            appInfo.splitApkPaths.forEach { path ->
                val splitFile = File(path)
                if (splitFile.exists() && splitFile.absolutePath != baseFile.absolutePath) {
                    add(StagedApk(splitFile, splitFile.name))
                }
            }
        }
        try {
            installApks(apks, emptyList(), appInfo.appName, copyObb = false)
        } catch (e: Exception) {
            InstallOutcome.Failed(e.localizedMessage ?: "Install failed")
        }
    }

    suspend fun installExtractedApk(item: ExtractedApk): InstallOutcome = withContext(Dispatchers.IO) {
        if (!canInstallPackages()) return@withContext InstallOutcome.NeedsPermission(item.appName)

        val workDir = createStagingDir()
        try {
            val apks: List<StagedApk> = when {
                item.isDirectory && item.filePath != null -> {
                    val dir = File(item.filePath)
                    if (!dir.exists() || !dir.isDirectory) {
                        return@withContext InstallOutcome.Rejected("Backup folder not found")
                    }
                    val files = dir.listFiles { file ->
                        file.isFile && file.name.lowercase().endsWith(".apk")
                    }?.sortedBy { it.name } ?: emptyList()
                    files.map { StagedApk(it, it.name) }
                }

                item.filePath != null -> {
                    val file = File(item.filePath)
                    if (!file.exists()) {
                        return@withContext InstallOutcome.Rejected("Backup file not found: ${item.fileName}")
                    }
                    if (item.isSplitBundle || isBundleFileName(file.name)) {
                        unpackBundle(file, workDir).apks
                    } else {
                        listOf(StagedApk(file, file.name))
                    }
                }

                else -> {
                    val staged = stageUri(item.fileUri, workDir, preferredName = item.fileName, index = 0)
                    if (item.isSplitBundle || isBundleFileName(staged.displayName)) {
                        unpackBundle(staged.file, workDir).apks
                    } else {
                        listOf(StagedApk(staged.file, staged.displayName))
                    }
                }
            }

            if (apks.isEmpty()) {
                return@withContext InstallOutcome.Rejected("No APK files found in ${item.fileName}")
            }
            installApks(apks, emptyList(), item.appName.takeIf { it.isNotBlank() }, copyObb = false)
        } catch (e: InstallException) {
            InstallOutcome.Rejected(e.message ?: "Cannot read backup")
        } catch (e: Exception) {
            InstallOutcome.Failed(e.localizedMessage ?: "Install failed")
        } finally {
            workDir.deleteRecursively()
        }
    }

    /**
     * Installs one app from user-selected files. Accepts a single .apk, multiple
     * .apk files (base + splits) and .apks/.xapk/.apkm bundles. When [copyObb] is true
     * and the selection contains OBB data (.xapk), those files are copied to
     * Android/obb/<package>/ where the platform allows it.
     */
    suspend fun installFromUris(uris: List<Uri>, copyObb: Boolean = false): InstallOutcome =
        withContext(Dispatchers.IO) {
            if (uris.isEmpty()) return@withContext InstallOutcome.Rejected("No files selected")
            if (!canInstallPackages()) return@withContext InstallOutcome.NeedsPermission()

            val workDir = createStagingDir()
            try {
                val groups = stageGroups(uris, workDir)
                if (groups.size != 1) {
                    return@withContext InstallOutcome.Rejected(
                        "Selected files contain ${groups.size} separate apps; install them one at a time"
                    )
                }
                val group = groups.single()
                installApks(group.apks, group.obbs, fallbackName = null, copyObb = copyObb)
            } catch (e: InstallException) {
                InstallOutcome.Rejected(e.message ?: "Cannot read selected files")
            } catch (e: Exception) {
                InstallOutcome.Failed(e.localizedMessage ?: "Install failed")
            } finally {
                workDir.deleteRecursively()
            }
        }

    /**
     * Reads a user-selected set of files (same formats as [installFromUris]) and returns
     * one preview per app for the pre-install confirmation sheet without starting any
     * install session. Staging is temporary and removed before returning.
     */
    suspend fun inspectUris(uris: List<Uri>): PreviewOutcome = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) return@withContext PreviewOutcome.Unavailable("No files selected")

        val workDir = createStagingDir()
        try {
            val groups = stageGroups(uris, workDir)
            val previews = groups.map { previewForGroup(it) }
            val totalBytes = previews.sumOf { it.totalBytes + it.obbBytes }
            val batchBlocked = if (totalBytes > 0L && context.cacheDir.usableSpace < totalBytes + MIN_FREE_BYTES) {
                "Not enough free storage space to install the selected apps"
            } else {
                null
            }
            PreviewOutcome.Ready(
                InstallBatch(
                    apps = previews,
                    sourceUris = groups.map { it.uris },
                    batchBlockedReason = batchBlocked
                )
            )
        } catch (e: InstallException) {
            PreviewOutcome.Unavailable(e.message ?: "Cannot read selected files")
        } catch (e: Exception) {
            PreviewOutcome.Unavailable(e.localizedMessage ?: "Cannot inspect selected files")
        } finally {
            workDir.deleteRecursively()
        }
    }

    /**
     * Stages every selected URI in [workDir] and splits the result into one group per app.
     * Each bundle is one app; loose .apk files are grouped by manifest package name.
     */
    private fun stageGroups(uris: List<Uri>, workDir: File): List<SelectionGroup> {
        val loose = ArrayList<Pair<Uri, StagedApk>>()
        val bundleGroups = ArrayList<SelectionGroup>()
        var apkCount = 0

        uris.forEachIndexed { index, uri ->
            val staged = stageUri(uri, workDir, index = index)
            when (inspectArchive(staged.file)) {
                ArchiveKind.APK -> {
                    loose.add(uri to StagedApk(staged.file, staged.displayName))
                    apkCount++
                }

                ArchiveKind.BUNDLE -> {
                    val unpacked = unpackBundle(staged.file, workDir)
                    apkCount += unpacked.apks.size
                    bundleGroups.add(SelectionGroup(listOf(uri), unpacked.apks, unpacked.obbs))
                }

                ArchiveKind.UNKNOWN -> throw InstallException("Unsupported file: ${staged.displayName}")
            }
            if (apkCount > MAX_APK_COUNT) {
                throw InstallException("Too many APK files; limit is $MAX_APK_COUNT")
            }
        }

        if (loose.isEmpty() && bundleGroups.isEmpty()) throw InstallException("No APK files found")

        val looseGroups = groupLooseApks(loose)
        val merged = mergeGroups(bundleGroups + looseGroups)
        if (merged.isEmpty()) throw InstallException("No APK files found")
        return merged
    }

    private fun groupLooseApks(loose: List<Pair<Uri, StagedApk>>): List<SelectionGroup> {
        if (loose.isEmpty()) return emptyList()
        val metas = loose.map { readMetadata(it.second) }
        return when (val result = BatchPlanner.groupLoose(metas)) {
            is BatchPlanner.Result.Error -> throw InstallException(result.message)
            is BatchPlanner.Result.Groups -> result.groups.map { indices ->
                SelectionGroup(
                    uris = indices.map { loose[it].first },
                    apks = indices.map { loose[it].second },
                    obbs = emptyList()
                )
            }
        }
    }

    /**
     * Merges groups that resolve to the same package (e.g. a bundle plus extra splits).
     * Groups whose package cannot be resolved (split-only loose files) join the one
     * known package when that is unambiguous.
     */
    private fun mergeGroups(groups: List<SelectionGroup>): List<SelectionGroup> {
        if (groups.size <= 1) return groups
        val result = ArrayList<SelectionGroup>()
        val indexByPackage = HashMap<String, Int>()
        val orphans = ArrayList<SelectionGroup>()
        groups.forEach { group ->
            val pkg = groupPackageName(group)
            when {
                pkg == null -> orphans.add(group)
                indexByPackage.containsKey(pkg) -> {
                    val target = indexByPackage.getValue(pkg)
                    result[target] = combine(result[target], group)
                }
                else -> {
                    indexByPackage[pkg] = result.size
                    result.add(group)
                }
            }
        }
        orphans.forEach { orphan ->
            val singleKnown = indexByPackage.values.firstOrNull()
            if (indexByPackage.size == 1 && singleKnown != null) {
                result[singleKnown] = combine(result[singleKnown], orphan)
            } else {
                result.add(orphan)
            }
        }
        return result
    }

    private fun combine(a: SelectionGroup, b: SelectionGroup): SelectionGroup = SelectionGroup(
        uris = (a.uris + b.uris).distinct(),
        apks = a.apks + b.apks,
        obbs = a.obbs + b.obbs
    )

    private fun groupPackageName(group: SelectionGroup): String? {
        val metas = group.apks.map { readMetadata(it) }
        return when (val selection = BaseApkSelector.select(metas)) {
            is BaseApkSelector.Selection.Selected ->
                metas.getOrNull(selection.index)?.takeIf { it.parsed }?.packageName

            is BaseApkSelector.Selection.Error -> null
        }
    }

    private fun previewForGroup(group: SelectionGroup): InstallPreview {
        val apks = group.apks
        val obbBytes = group.obbs.sumOf { it.file.length() }
        val obbSupported = obbCopySupported()
        val metadata = apks.map { readMetadata(it) }
        val selection = BaseApkSelector.select(metadata)

        if (selection is BaseApkSelector.Selection.Error) {
            return InstallPreview(
                appName = apks.firstOrNull()?.let { defaultAppName(it) } ?: "Application",
                packageName = null,
                versionName = null,
                versionCode = 0L,
                totalBytes = apks.sumOf { it.file.length() },
                apkCount = apks.size,
                splitCount = (apks.size - 1).coerceAtLeast(0),
                permissions = emptyList(),
                blockedReason = selection.message,
                obbCount = group.obbs.size,
                obbBytes = obbBytes,
                obbCopySupported = obbSupported
            )
        }

        val baseIndex = (selection as BaseApkSelector.Selection.Selected).index
        val baseMeta = metadata[baseIndex]
        val appName = baseMeta.label?.takeIf { it.isNotBlank() } ?: defaultAppName(apks[baseIndex])
        val totalBytes = apks.sumOf { it.file.length() }

        val blockedReason = buildList {
            if (baseMeta.parsed && baseMeta.packageName != null) {
                val preflight = preflightAgainstInstalled(baseMeta.packageName, baseMeta)
                if (preflight is InstallOutcome.Rejected) add(preflight.reason)
            }
            if (totalBytes <= 0L) {
                add("Selected APK files are empty")
            } else if (context.cacheDir.usableSpace < totalBytes + obbBytes + MIN_FREE_BYTES) {
                add("Not enough free storage space to install $appName")
            }
        }.firstOrNull()

        return InstallPreview(
            appName = appName,
            packageName = baseMeta.packageName,
            versionName = baseMeta.versionName,
            versionCode = baseMeta.versionCode,
            totalBytes = totalBytes,
            apkCount = apks.size,
            splitCount = apks.size - 1,
            permissions = baseMeta.permissions.distinct().sorted(),
            blockedReason = blockedReason,
            obbCount = group.obbs.size,
            obbBytes = obbBytes,
            obbCopySupported = obbSupported
        )
    }

    private fun installApks(
        apks: List<StagedApk>,
        obbs: List<StagedFile>,
        fallbackName: String?,
        copyObb: Boolean
    ): InstallOutcome {
        if (apks.isEmpty()) return InstallOutcome.Rejected("No APK files found")
        if (apks.size > MAX_APK_COUNT) {
            return InstallOutcome.Rejected("Too many APK files (${apks.size}); limit is $MAX_APK_COUNT")
        }

        val metadata = apks.map { readMetadata(it) }
        val selection = BaseApkSelector.select(metadata)
        if (selection is BaseApkSelector.Selection.Error) {
            return InstallOutcome.Rejected(selection.message)
        }
        val baseIndex = (selection as BaseApkSelector.Selection.Selected).index
        val baseMeta = metadata[baseIndex]

        val appName = baseMeta.label?.takeIf { it.isNotBlank() }
            ?: fallbackName?.takeIf { it.isNotBlank() }
            ?: defaultAppName(apks[baseIndex])
        val packageName = baseMeta.packageName

        val totalBytes = apks.sumOf { it.file.length() }
        val obbBytes = obbs.sumOf { it.file.length() }
        if (totalBytes <= 0L) return InstallOutcome.Rejected("Selected APK files are empty")
        if (context.cacheDir.usableSpace < totalBytes + obbBytes + MIN_FREE_BYTES) {
            return InstallOutcome.Rejected("Not enough free storage space to install $appName")
        }

        if (packageName != null && baseMeta.parsed) {
            preflightAgainstInstalled(packageName, baseMeta)?.let { return it }
        }

        val warning = if (copyObb && obbs.isNotEmpty()) {
            copyObbFiles(obbs, packageName)
        } else {
            null
        }
        return startSession(apks, baseIndex, appName, packageName, warning)
    }

    /**
     * Copies OBB expansion files extracted from a .xapk into Android/obb/<package>/.
     * Android 11+ blocks regular apps from creating files there, so this only runs on
     * Android 10 and below and returns a user-facing warning on failure.
     */
    @Suppress("DEPRECATION")
    private fun copyObbFiles(obbs: List<StagedFile>, packageName: String?): String? {
        if (packageName.isNullOrBlank()) {
            return "OBB files were not copied: package name could not be read"
        }
        if (!obbCopySupported()) {
            return "OBB files were not copied: Android 11+ blocks apps from writing to Android/obb"
        }
        val targetDir = File(Environment.getExternalStorageDirectory(), "Android/obb/$packageName")
        return try {
            if (!targetDir.exists() && !targetDir.mkdirs()) {
                return "OBB files were not copied: cannot create Android/obb/$packageName"
            }
            obbs.forEach { obb ->
                val target = File(targetDir, obb.displayName)
                FileInputStream(obb.file).use { input ->
                    target.outputStream().use { output ->
                        input.copyTo(output, BUFFER_SIZE)
                    }
                }
            }
            null
        } catch (e: Exception) {
            "OBB files were not copied: ${e.localizedMessage ?: "write failed"}"
        }
    }

    private fun obbCopySupported(): Boolean = Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q

    /**
     * Blocks installs that PackageInstaller would reject anyway so users get a clear
     * reason: downgrades and signing-certificate mismatches.
     */
    private fun preflightAgainstInstalled(
        packageName: String,
        incoming: ApkMetadata
    ): InstallOutcome? {
        val installed = getInstalledPackageInfo(packageName) ?: return null
        val installedCode = versionCodeOf(installed)
        if (incoming.versionCode > 0 && installedCode > 0 && incoming.versionCode < installedCode) {
            return InstallOutcome.Rejected(
                "Installed $packageName (${installed.versionName}, version code $installedCode) is newer than the selected APK " +
                    "(version code ${incoming.versionCode}). Uninstall the current app first to downgrade."
            )
        }
        val installedCerts = extractSigningHashes(installed)
        val incomingCerts = incoming.signingCertHashes
        if (installedCerts.isNotEmpty() && incomingCerts.isNotEmpty() && !installedCerts.containsAll(incomingCerts)) {
            return InstallOutcome.Rejected(
                "Signature mismatch: the selected APK is signed with a different certificate than the installed " +
                    "$packageName. Uninstall the current app first."
            )
        }
        return null
    }

    private fun startSession(
        apks: List<StagedApk>,
        baseIndex: Int,
        appName: String,
        packageName: String?,
        warning: String?
    ): InstallOutcome {
        val installer = packageManager.packageInstaller
        var session: PackageInstaller.Session? = null
        try {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
            }
            val sessionId = installer.createSession(params)
            val opened = installer.openSession(sessionId)
            session = opened

            apks.forEachIndexed { index, apk ->
                val entryName = if (index == baseIndex) "base.apk" else "split_$index.apk"
                FileInputStream(apk.file).use { input ->
                    opened.openWrite(entryName, 0, apk.file.length()).use { output ->
                        input.copyTo(output, BUFFER_SIZE)
                        opened.fsync(output)
                    }
                }
            }

            val callbackIntent = Intent(context, InstallReceiver::class.java).apply {
                action = INSTALL_COMPLETE_ACTION
                putExtra(EXTRA_APP_NAME, appName)
                packageName?.let { putExtra(EXTRA_PACKAGE_NAME, it) }
            }
            val pendingIntent = android.app.PendingIntent.getBroadcast(
                context,
                sessionId,
                callbackIntent,
                android.app.PendingIntent.FLAG_MUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
            )

            opened.commit(pendingIntent.intentSender)
            opened.close()
            session = null
            return InstallOutcome.Started(appName = appName, packageName = packageName, warning = warning)
        } catch (e: Exception) {
            try {
                session?.abandon()
            } catch (_: Exception) {
            }
            try {
                session?.close()
            } catch (_: Exception) {
            }
            return InstallOutcome.Failed(e.localizedMessage ?: "Install failed")
        }
    }

    private fun readMetadata(apk: StagedApk): ApkMetadata {
        val flags = signingFlags() or PackageManager.GET_PERMISSIONS
        val info = try {
            getPackageArchiveInfo(packageManager, apk.file.absolutePath, flags)
        } catch (_: Exception) {
            null
        } ?: return ApkMetadata(originName = apk.originName)

        val label = try {
            val appInfo = info.applicationInfo
            if (appInfo != null) {
                appInfo.sourceDir = apk.file.absolutePath
                appInfo.publicSourceDir = apk.file.absolutePath
                appInfo.loadLabel(packageManager)?.toString()
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }

        return ApkMetadata(
            originName = apk.originName,
            parsed = true,
            packageName = info.packageName,
            versionCode = versionCodeOf(info),
            versionName = info.versionName,
            splitNames = info.splitNames?.filterNotNull()?.toList() ?: emptyList(),
            signingCertHashes = extractSigningHashes(info),
            label = label,
            permissions = info.requestedPermissions?.filterNotNull() ?: emptyList()
        )
    }

    private fun getInstalledPackageInfo(packageName: String): PackageInfo? {
        val flags = signingFlags()
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, flags)
            }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun getPackageArchiveInfo(pm: PackageManager, path: String, flags: Int): PackageInfo? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(path, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(path, flags)
        }

    @Suppress("DEPRECATION")
    private fun signingFlags(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }

    @Suppress("DEPRECATION")
    private fun versionCodeOf(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            info.versionCode.toLong()
        }

    @Suppress("DEPRECATION")
    private fun extractSigningHashes(info: PackageInfo): Set<String> {
        val signatures: Array<Signature>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo
            if (signingInfo != null) {
                if (signingInfo.hasMultipleSigners()) {
                    signingInfo.apkContentsSigners
                } else {
                    // History includes the current signer plus past certs for key rotation.
                    signingInfo.signingCertificateHistory ?: signingInfo.apkContentsSigners
                }
            } else {
                info.signatures
            }
        } else {
            info.signatures
        }
        return signatures
            ?.filterNotNull()
            ?.map { sha256Hex(it.toByteArray()) }
            ?.toSet()
            ?: emptySet()
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
    }

    private fun canInstallPackages(): Boolean =
        context.packageManager.canRequestPackageInstalls()

    private fun createStagingDir(): File {
        val root = File(context.cacheDir, STAGING_DIR).apply { mkdirs() }
        // Sweep staging directories left behind by an interrupted install.
        val cutoff = System.currentTimeMillis() - STALE_STAGING_MS
        try {
            root.listFiles()?.forEach { stale ->
                if (stale.lastModified() < cutoff) stale.deleteRecursively()
            }
        } catch (_: Exception) {
        }
        return File(root, "staging_${UUID.randomUUID()}").apply { mkdirs() }
    }

    private fun stageUri(
        uri: Uri,
        workDir: File,
        preferredName: String? = null,
        index: Int = 0
    ): StagedFile {
        val displayName = sanitizeFileName(
            preferredName ?: queryDisplayName(uri) ?: "install_$index.bin",
            "install_$index.bin"
        )
        val outFile = File(workDir, "${index}_$displayName")
        val input = try {
            context.contentResolver.openInputStream(uri)
        } catch (e: Exception) {
            throw InstallException("Cannot open ${displayName}: ${e.localizedMessage}")
        } ?: throw InstallException("Cannot open $displayName")

        var total = 0L
        try {
            input.use { source ->
                outFile.outputStream().use { target ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        val read = source.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_ARCHIVE_BYTES) {
                            throw InstallException("$displayName exceeds the ${MAX_ARCHIVE_BYTES / (1024 * 1024)} MB size limit")
                        }
                        target.write(buffer, 0, read)
                    }
                }
            }
        } catch (e: InstallException) {
            outFile.delete()
            throw e
        } catch (e: Exception) {
            outFile.delete()
            throw InstallException("Failed to read $displayName: ${e.localizedMessage}")
        }
        if (total <= 0L) {
            outFile.delete()
            throw InstallException("$displayName is empty")
        }
        return StagedFile(outFile, displayName)
    }

    private fun queryDisplayName(uri: Uri): String? {
        if (uri.scheme == "file") return uri.lastPathSegment
        return try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) cursor.getString(index) else null
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        } ?: uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun sanitizeFileName(name: String, fallback: String): String {
        val leaf = name.substringAfterLast('/').substringAfterLast('\\')
        val cleaned = leaf.replace(Regex("[^A-Za-z0-9._-]"), "_").take(100)
        return if (cleaned.isBlank() || cleaned == "." || cleaned == "..") fallback else cleaned
    }

    private fun isBundleFileName(name: String): Boolean {
        val lower = name.lowercase()
        return lower.endsWith(".apks") ||
            lower.endsWith(".xapk") ||
            lower.endsWith(".apkm") ||
            lower.endsWith(".zip")
    }

    private fun inspectArchive(file: File): ArchiveKind {
        val lower = file.name.lowercase()
        if (lower.endsWith(".apk")) return ArchiveKind.APK
        if (isBundleFileName(lower)) return ArchiveKind.BUNDLE
        return try {
            ZipFile(file).use { zip ->
                if (zip.getEntry("AndroidManifest.xml") != null) {
                    ArchiveKind.APK
                } else {
                    val enumeration = zip.entries()
                    var hasApkEntry = false
                    while (enumeration.hasMoreElements()) {
                        val entry = enumeration.nextElement()
                        if (!entry.isDirectory && BundleEntries.isApkEntry(entry.name)) {
                            hasApkEntry = true
                            break
                        }
                    }
                    if (hasApkEntry) ArchiveKind.BUNDLE else ArchiveKind.UNKNOWN
                }
            }
        } catch (_: Exception) {
            ArchiveKind.UNKNOWN
        }
    }

    private fun unpackBundle(archive: File, workDir: File): Unpacked {
        val extractDir = File(workDir, "extracted_${UUID.randomUUID()}").apply { mkdirs() }
        try {
            ZipFile(archive).use { zip ->
                val apkEntries = ArrayList<Pair<String, ZipEntry>>()
                val obbEntries = ArrayList<Pair<String, ZipEntry>>()
                val enumeration = zip.entries()
                while (enumeration.hasMoreElements()) {
                    val entry = enumeration.nextElement()
                    if (entry.isDirectory) continue
                    when {
                        BundleEntries.isApkEntry(entry.name) -> apkEntries.add(entry.name to entry)
                        BundleEntries.isObbEntry(entry.name) -> obbEntries.add(entry.name to entry)
                    }
                }
                if (apkEntries.isEmpty()) {
                    throw InstallException("No APK files found in ${archive.name}")
                }
                if (apkEntries.size > MAX_APK_COUNT) {
                    throw InstallException("Archive contains too many APKs (${apkEntries.size}); limit is $MAX_APK_COUNT")
                }
                apkEntries.sortBy { it.first }
                obbEntries.sortBy { it.first }

                var total = 0L
                val apks = ArrayList<StagedApk>(apkEntries.size)
                apkEntries.forEachIndexed { index, (entryName, entry) ->
                    val outFile = File(extractDir, "entry_$index.apk")
                    zip.getInputStream(entry).use { input ->
                        outFile.outputStream().use { output ->
                            total += copyLimited(input, output, MAX_ARCHIVE_BYTES - total, archive.name)
                        }
                    }
                    apks.add(StagedApk(outFile, entryName))
                }

                val obbs = ArrayList<StagedFile>(obbEntries.size)
                obbEntries.forEachIndexed { index, (entryName, entry) ->
                    val leaf = sanitizeFileName(BundleEntries.leafName(entryName), "obb_$index.obb")
                    val outFile = File(extractDir, "obb_$index.obb")
                    zip.getInputStream(entry).use { input ->
                        outFile.outputStream().use { output ->
                            total += copyLimited(input, output, MAX_ARCHIVE_BYTES - total, archive.name)
                        }
                    }
                    obbs.add(StagedFile(outFile, leaf))
                }
                return Unpacked(apks, obbs)
            }
        } catch (e: InstallException) {
            throw e
        } catch (e: Exception) {
            throw InstallException("Could not read archive ${archive.name}: ${e.localizedMessage}")
        }
    }

    private fun copyLimited(
        input: InputStream,
        output: OutputStream,
        maxBytes: Long,
        label: String
    ): Long {
        if (maxBytes <= 0L) throw InstallException("$label exceeds the size limit")
        var total = 0L
        val buffer = ByteArray(BUFFER_SIZE)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) {
                throw InstallException("$label exceeds the ${MAX_ARCHIVE_BYTES / (1024 * 1024)} MB size limit")
            }
            output.write(buffer, 0, read)
        }
        return total
    }

    private fun defaultAppName(apk: StagedApk): String {
        val leaf = apk.originName.substringAfterLast('/').substringAfterLast('\\')
        val withoutSuffix = leaf.removeSuffix(".apk").removeSuffix(".APK")
        return withoutSuffix.ifBlank { "Application" }
    }

    companion object {
        const val INSTALL_COMPLETE_ACTION = "com.psadi.apkswissknife.INSTALL_COMPLETE"
        const val EXTRA_APP_NAME = "appName"
        const val EXTRA_PACKAGE_NAME = "packageName"

        const val MAX_ARCHIVE_BYTES = 1024L * 1024 * 1024
        const val MAX_APK_COUNT = 64

        private const val STAGING_DIR = "install_staging"
        private const val MIN_FREE_BYTES = 32L * 1024 * 1024
        private const val STALE_STAGING_MS = 24L * 60 * 60 * 1000
        private const val BUFFER_SIZE = 64 * 1024
    }
}
