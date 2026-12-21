package com.psadi.apkswissknife.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.psadi.apkswissknife.data.info.AppDetails
import com.psadi.apkswissknife.data.info.InfoFormat
import com.psadi.apkswissknife.data.info.PermissionDetail
import com.psadi.apkswissknife.data.model.AppInfo
import com.psadi.apkswissknife.ui.components.AppIcon

/**
 * Full-screen info hub for an installed app: requested permissions, installer of
 * record, signing certificates, splits/ABIs, component inventory, storage usage and
 * quick actions. Everything optional degrades to an explicit "unavailable" note.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppInfoHubScreen(
    appInfo: AppInfo,
    details: AppDetails?,
    isLoading: Boolean,
    error: String?,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onLaunch: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onUninstall: () -> Unit,
    onOpenPlayStore: () -> Unit,
    onCopyPackage: () -> Unit,
    onExportText: () -> Unit,
    onExportJson: () -> Unit,
    onOpenUsageAccess: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = appInfo.appName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = appInfo.packageName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    if (details != null) {
                        IconButton(onClick = onExportText) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = "Share info"
                            )
                        }
                    }
                    IconButton(onClick = onRetry) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when {
                isLoading && details == null -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(modifier = Modifier.size(44.dp))
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Reading package details…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                details == null -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(32.dp)
                        ) {
                            Text(
                                text = error ?: "Details are unavailable for this app.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(onClick = onRetry) {
                                Text("Try again")
                            }
                        }
                    }
                }

                else -> {
                    DetailsContent(
                        details = details,
                        isRefreshing = isLoading,
                        onLaunch = onLaunch,
                        onOpenAppSettings = onOpenAppSettings,
                        onUninstall = onUninstall,
                        onOpenPlayStore = onOpenPlayStore,
                        onCopyPackage = onCopyPackage,
                        onExportText = onExportText,
                        onExportJson = onExportJson,
                        onOpenUsageAccess = onOpenUsageAccess
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailsContent(
    details: AppDetails,
    isRefreshing: Boolean,
    onLaunch: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onUninstall: () -> Unit,
    onOpenPlayStore: () -> Unit,
    onCopyPackage: () -> Unit,
    onExportText: () -> Unit,
    onExportJson: () -> Unit,
    onOpenUsageAccess: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            HeaderCard(details = details, isRefreshing = isRefreshing)
        }

        item { OverviewCard(details) }

        item { SigningCard(details) }

        item { SplitsCard(details) }

        item { PermissionsCard(details, key = details.packageName) }

        item { ComponentsCard(details, key = details.packageName) }

        item { StorageCard(details, onOpenUsageAccess) }

        item {
            QuickActionsCard(
                details = details,
                onLaunch = onLaunch,
                onOpenAppSettings = onOpenAppSettings,
                onUninstall = onUninstall,
                onOpenPlayStore = onOpenPlayStore,
                onCopyPackage = onCopyPackage,
                onExportText = onExportText,
                onExportJson = onExportJson
            )
        }

        item {
            Text(
                text = "Read from the package on this device — no network lookup. " +
                    "Requested permissions are what the app declares, not what it currently holds.",
                style = MaterialTheme.typography.bodySmall,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

@Composable
private fun HeaderCard(details: AppDetails, isRefreshing: Boolean) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIcon(packageName = details.packageName, modifier = Modifier.size(52.dp))
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = details.appName,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "v${details.versionName} (${details.versionCode})",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${details.packageName} · ${details.formattedSize}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isRefreshing) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            }
        }
    }
}

@Composable
private fun OverviewCard(details: AppDetails) {
    HubCard(title = "Overview") {
        InfoRow("Version", "${details.versionName} (code ${details.versionCode})")
        InfoRow("Installed", InfoFormat.formatTimestamp(details.firstInstallTime))
        InfoRow("Last updated", InfoFormat.formatTimestamp(details.lastUpdateTime))
        if (details.isUpdatedSystemApp) {
            InfoRow("System app", "Updated system app (replaced by an update)")
        } else {
            InfoRow("System app", if (details.isSystemApp) "Yes (preinstalled)" else "No")
        }
        InfoRow("Format", if (details.isSplit) {
            "Split APK (${details.totalSplitCount} components)"
        } else {
            "Universal standalone APK"
        })
        InfoRow(
            "Base ABIs",
            if (details.baseAbis.isEmpty()) "None reported" else details.baseAbis.joinToString(", ")
        )
        InfoRow("APK path", details.apkPath.ifBlank { "—" }, mono = true)
        InfoRow("Launchable", if (details.launchable) "Yes" else "No launcher activity")
        InfoRow("Installer of record", details.installerLabel + (details.installerPackage?.let { " ($it)" } ?: ""))
        InfoRow("Play Store", details.playStoreUrl, mono = true)
    }
}

@Composable
private fun SigningCard(details: AppDetails) {
    HubCard(title = "Signing certificates") {
        val signing = details.signing
        if (signing == null) {
            Text(
                text = "Signing information is unavailable on this device.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            InfoRow("Source", signing.source)
            InfoRow("Multiple signers", if (signing.hasMultipleSigners) "Yes" else "No")
            signing.certificates.forEachIndexed { index, cert ->
                if (index > 0) {
                    Spacer(modifier = Modifier.height(10.dp))
                }
                Text(
                    text = if (signing.certificates.size > 1) {
                        "Certificate ${index + 1} of ${signing.certificates.size}"
                    } else {
                        "Certificate"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                InfoRow("SHA-256", cert.sha256, mono = true)
                InfoRow("Subject", cert.subject)
                InfoRow("Issuer", cert.issuer)
                InfoRow(
                    "Validity",
                    "${InfoFormat.formatDate(cert.validFromMillis)} → ${InfoFormat.formatDate(cert.validUntilMillis)}"
                )
            }
        }
    }
}

@Composable
private fun SplitsCard(details: AppDetails) {
    HubCard(title = "Splits & ABIs") {
        if (details.splitApks.isEmpty()) {
            Text(
                text = "Universal standalone APK — no split APKs installed.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            details.splitApks.forEachIndexed { index, split ->
                if (index > 0) {
                    Spacer(modifier = Modifier.height(8.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = split.name,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = split.abi ?: "no native libraries",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = split.formattedSize,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Plus base APK — total ${details.formattedSize}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PermissionsCard(details: AppDetails, key: String) {
    var showAll by remember(key) { mutableStateOf(false) }
    val permissions = details.requestedPermissions
    val collapsedLimit = 6

    HubCard(title = "Requested permissions (${permissions.size})") {
        Text(
            text = "Declared in the app's manifest. Android decides what is actually granted — this is not a list of active grants.",
            style = MaterialTheme.typography.bodySmall,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(8.dp))
        if (permissions.isEmpty()) {
            Text(
                text = "The app requests no permissions.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            val visible = if (showAll) permissions else permissions.take(collapsedLimit)
            visible.forEachIndexed { index, perm ->
                if (index > 0) {
                    Spacer(modifier = Modifier.height(8.dp))
                }
                PermissionRow(perm)
            }
            if (permissions.size > collapsedLimit) {
                Spacer(modifier = Modifier.height(4.dp))
                TextButton(onClick = { showAll = !showAll }) {
                    Text(if (showAll) "Show fewer" else "Show all ${permissions.size}")
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(perm: PermissionDetail) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = perm.label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = perm.protection,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = perm.name,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = if (perm.granted) "Granted" else "Not granted",
            style = MaterialTheme.typography.labelSmall,
            color = if (perm.granted) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
    }
}

@Composable
private fun ComponentsCard(details: AppDetails, key: String) {
    var showAll by remember(key) { mutableStateOf(false) }
    val components = details.components
    val exportedLimit = 8

    HubCard(title = "Components (${components.totalCount})") {
        InfoRow("Activities", components.activityCount.toString())
        InfoRow("Services", components.serviceCount.toString())
        InfoRow("Receivers", components.receiverCount.toString())
        InfoRow("Providers", components.providerCount.toString())
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Exported components (${components.exported.size}) — reachable by other apps, filters permitting",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(4.dp))
        if (components.exported.isEmpty()) {
            Text(
                text = "None declared as exported.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            val visible = if (showAll) components.exported else components.exported.take(exportedLimit)
            visible.forEach { name ->
                Text(
                    text = name,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 2.dp)
                )
            }
            if (components.exported.size > exportedLimit) {
                TextButton(onClick = { showAll = !showAll }) {
                    Text(if (showAll) "Show fewer" else "Show all ${components.exported.size}")
                }
            }
        }
    }
}

@Composable
private fun StorageCard(details: AppDetails, onOpenUsageAccess: () -> Unit) {
    HubCard(title = "Storage usage") {
        InfoRow("APK on disk", details.formattedSize)
        val usage = details.storageUsage
        if (usage == null) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "App data and cache usage need the Usage access permission. " +
                    "Android does not expose them to unprivileged apps.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = onOpenUsageAccess) {
                Text("Open Usage access settings")
            }
        } else {
            InfoRow("App data", usage.formattedData)
            InfoRow("Cache", usage.formattedCache)
        }
    }
}

@Composable
private fun QuickActionsCard(
    details: AppDetails,
    onLaunch: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onUninstall: () -> Unit,
    onOpenPlayStore: () -> Unit,
    onCopyPackage: () -> Unit,
    onExportText: () -> Unit,
    onExportJson: () -> Unit
) {
    HubCard(title = "Quick actions") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onLaunch,
                enabled = details.launchable,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
            ) {
                Text(
                    text = if (details.launchable) "Launch" else "No launcher",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            OutlinedButton(
                onClick = onOpenPlayStore,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
            ) {
                Text("Play Store", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onCopyPackage,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
            ) {
                Text("Copy package", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(
                onClick = onOpenAppSettings,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
            ) {
                Text("App settings", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onExportText,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
            ) {
                Text("Export text", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(
                onClick = onExportJson,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
            ) {
                Text("Export JSON", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (!details.isSystemApp) {
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = onUninstall,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error
                )
            ) {
                Text("Uninstall app")
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
    }
}

@Composable
private fun HubCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String, mono: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(118.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = if (mono) FontFamily.Monospace else null,
            fontSize = if (mono) 10.sp else 12.sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}
