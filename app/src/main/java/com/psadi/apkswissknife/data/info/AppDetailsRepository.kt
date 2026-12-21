package com.psadi.apkswissknife.data.info

import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.os.storage.StorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.zip.ZipFile

/**
 * Collects the read-only facts shown in the info hub: requested permissions, installer
 * of record, signing certificates, splits/ABIs, components, and storage usage.
 * Every optional source degrades to null/empty instead of failing the whole view.
 */
class AppDetailsRepository(private val context: Context) {

    private val packageManager: PackageManager = context.packageManager

    suspend fun getDetails(packageName: String): AppDetails? = withContext(Dispatchers.IO) {
        val pkg = loadPackageInfo(packageName) ?: return@withContext null
        val appInfo = pkg.applicationInfo ?: return@withContext null

        val apkPath = appInfo.publicSourceDir ?: appInfo.sourceDir ?: ""
        val baseFile = File(apkPath)
        val splitApks = readSplitApks(appInfo)
        val baseSize = if (baseFile.exists()) baseFile.length() else 0L
        val installedSize = baseSize + splitApks.sumOf { it.sizeBytes }

        val appName = runCatching { packageManager.getApplicationLabel(appInfo).toString() }
            .getOrDefault(packageName)
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkg.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            pkg.versionCode.toLong()
        }
        val isPureSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        val isUpdatedSystem = (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        val installer = readInstaller(packageName)

        AppDetails(
            packageName = packageName,
            appName = appName,
            versionName = pkg.versionName ?: "—",
            versionCode = versionCode,
            minSdk = appInfo.minSdkVersion,
            targetSdk = appInfo.targetSdkVersion,
            apkPath = apkPath,
            installedSizeBytes = installedSize,
            firstInstallTime = pkg.firstInstallTime,
            lastUpdateTime = pkg.lastUpdateTime,
            isSystemApp = isPureSystem && !isUpdatedSystem,
            isUpdatedSystemApp = isUpdatedSystem,
            installerPackage = installer.first,
            installerLabel = installer.second,
            signing = readSigning(pkg),
            splitApks = splitApks,
            baseAbis = readZipAbis(apkPath),
            requestedPermissions = readPermissions(pkg),
            components = readComponents(pkg),
            storageUsage = readStorageUsage(packageName),
            launchable = runCatching { packageManager.getLaunchIntentForPackage(packageName) != null }
                .getOrDefault(false),
            playStoreUrl = "https://play.google.com/store/apps/details?id=$packageName"
        )
    }

    private fun loadPackageInfo(packageName: String): PackageInfo? {
        var flags = (PackageManager.GET_META_DATA
            or PackageManager.GET_PERMISSIONS
            or PackageManager.GET_ACTIVITIES
            or PackageManager.GET_SERVICES
            or PackageManager.GET_RECEIVERS
            or PackageManager.GET_PROVIDERS).toLong()
        flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            flags or PackageManager.GET_SIGNING_CERTIFICATES.toLong()
        } else {
            @Suppress("DEPRECATION")
            flags or PackageManager.GET_SIGNATURES.toLong()
        }
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, flags.toInt())
            }
        } catch (_: Exception) {
            null
        }
    }

    // ---- Splits & ABIs ---------------------------------------------------

    private fun readSplitApks(appInfo: ApplicationInfo): List<SplitApkDetail> {
        val dirs = (appInfo.splitPublicSourceDirs ?: appInfo.splitSourceDirs)
            ?.filter { it.isNotBlank() }
            ?: return emptyList()
        val names = appInfo.splitNames ?: emptyArray()
        return dirs.mapIndexed { index, path ->
            val file = File(path)
            val name = names.getOrNull(index) ?: file.nameWithoutExtension
            SplitApkDetail(
                name = name,
                sizeBytes = if (file.exists()) file.length() else 0L,
                abi = InfoFormat.abiFromSplitName(name) ?: readZipAbis(path).firstOrNull()
            )
        }
    }

    private fun readZipAbis(apkPath: String): List<String> {
        if (apkPath.isBlank()) return emptyList()
        return try {
            ZipFile(apkPath).use { zip ->
                InfoFormat.abisFromZipEntries(zip.entries().toList().map { it.name })
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    // ---- Installer of record --------------------------------------------

    private fun readInstaller(packageName: String): Pair<String?, String> {
        val installerPkg = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                packageManager.getInstallSourceInfo(packageName).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                packageManager.getInstallerPackageName(packageName)
            }
        } catch (_: Exception) {
            null
        }
        val label = when {
            installerPkg.isNullOrBlank() -> "Unknown (sideloaded or not reported)"
            else -> runCatching {
                packageManager.getApplicationLabel(getApplicationInfoCompat(installerPkg)).toString()
            }.getOrDefault(installerPkg)
        }
        return installerPkg to label
    }

    private fun getApplicationInfoCompat(packageName: String): ApplicationInfo {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getApplicationInfo(packageName, 0)
        }
    }

    // ---- Signing certificates -------------------------------------------

    private fun readSigning(pkg: PackageInfo): SigningDetails? {
        return try {
            val encodings: List<ByteArray>
            val source: String
            val multiple: Boolean
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pkg.signingInfo ?: return null
                val signers = info.apkContentsSigners
                val chosen = if (!signers.isNullOrEmpty()) signers else info.signingCertificateHistory
                if (chosen.isNullOrEmpty()) return null
                encodings = chosen.map { it.toByteArray() }
                source = if (!signers.isNullOrEmpty()) {
                    "APK contents signers"
                } else {
                    "Signing certificate history"
                }
                multiple = info.hasMultipleSigners()
            } else {
                @Suppress("DEPRECATION")
                val signatures = pkg.signatures
                if (signatures.isNullOrEmpty()) return null
                encodings = signatures.map { it.toByteArray() }
                source = "Legacy APK signatures (API 26–27)"
                multiple = signatures.size > 1
            }

            val factory = CertificateFactory.getInstance("X.509")
            val certs = encodings.mapNotNull { der ->
                try {
                    val cert = factory.generateCertificate(ByteArrayInputStream(der)) as? X509Certificate
                        ?: return@mapNotNull null
                    SigningCertificate(
                        sha256 = InfoFormat.sha256Fingerprint(der),
                        subject = cert.subjectDN.name,
                        issuer = cert.issuerDN.name,
                        validFromMillis = cert.notBefore.time,
                        validUntilMillis = cert.notAfter.time
                    )
                } catch (_: Exception) {
                    null
                }
            }
            if (certs.isEmpty()) null else SigningDetails(
                source = source,
                hasMultipleSigners = multiple,
                certificates = certs
            )
        } catch (_: Exception) {
            null
        }
    }

    // ---- Requested permissions ------------------------------------------

    private fun readPermissions(pkg: PackageInfo): List<PermissionDetail> {
        val requested = pkg.requestedPermissions ?: return emptyList()
        val flags = pkg.requestedPermissionsFlags
        return requested.mapIndexed { index, name ->
            val permInfo = try {
                packageManager.getPermissionInfo(name, 0)
            } catch (_: Exception) {
                null
            }
            val label = try {
                permInfo?.loadLabel(packageManager)?.toString()
                    ?.takeIf { it.isNotBlank() && it != name }
            } catch (_: Exception) {
                null
            } ?: name.substringAfterLast('.')
            PermissionDetail(
                name = name,
                label = label,
                protection = InfoFormat.protectionLabel(permInfo?.protectionLevel ?: -1),
                granted = ((flags?.getOrNull(index) ?: 0) and
                    PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
            )
        }
    }

    // ---- Components ------------------------------------------------------

    private fun readComponents(pkg: PackageInfo): ComponentSummary {
        val exported = ArrayList<String>()
        pkg.activities?.forEach { if (it.exported) exported.add("Activity: ${it.name}") }
        pkg.services?.forEach { if (it.exported) exported.add("Service: ${it.name}") }
        pkg.receivers?.forEach { if (it.exported) exported.add("Receiver: ${it.name}") }
        pkg.providers?.forEach { if (it.exported) exported.add("Provider: ${it.name}") }
        return ComponentSummary(
            activityCount = pkg.activities?.size ?: 0,
            serviceCount = pkg.services?.size ?: 0,
            receiverCount = pkg.receivers?.size ?: 0,
            providerCount = pkg.providers?.size ?: 0,
            exported = exported
        )
    }

    // ---- Storage usage (best effort, requires Usage access) -------------

    private fun readStorageUsage(packageName: String): StorageUsage? {
        return try {
            val statsManager = context.getSystemService(Context.STORAGE_STATS_SERVICE)
                as? StorageStatsManager ?: return null
            val stats = statsManager.queryStatsForPackage(
                StorageManager.UUID_DEFAULT,
                packageName,
                Process.myUserHandle()
            )
            StorageUsage(dataBytes = stats.dataBytes, cacheBytes = stats.cacheBytes)
        } catch (_: Exception) {
            null
        }
    }
}
