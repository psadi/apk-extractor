package com.psadi.apkswissknife.ui.viewmodel

import com.psadi.apkswissknife.data.install.InstallBatch
import com.psadi.apkswissknife.data.info.AppDetails
import com.psadi.apkswissknife.data.model.AppCategory
import com.psadi.apkswissknife.data.model.AppInfo
import com.psadi.apkswissknife.data.model.ExtractionState
import com.psadi.apkswissknife.data.model.ExtractedApk

data class AppListUiState(
    val isLoading: Boolean = true,
    val allApps: List<AppInfo> = emptyList(),
    val filteredApps: List<AppInfo> = emptyList(),
    val allExtractedApps: List<ExtractedApk> = emptyList(),
    val filteredExtractedApps: List<ExtractedApk> = emptyList(),
    val searchQuery: String = "",
    val selectedCategory: AppCategory = AppCategory.ALL,
    val allAppCount: Int = 0,
    val userAppCount: Int = 0,
    val systemAppCount: Int = 0,
    val extractedAppCount: Int = 0,
    val searchMatchAllCount: Int = 0,
    val searchMatchUserCount: Int = 0,
    val searchMatchSystemCount: Int = 0,
    val searchMatchExtractedCount: Int = 0,
    val alphabetIndexMap: Map<Char, Int> = emptyMap(),
    val activeExtractionState: ExtractionState = ExtractionState.Idle,
    val selectedAppForSheet: AppInfo? = null,
    val customFolderUriString: String? = null,
    val isSettingsDialogOpen: Boolean = false,
    val installBatch: InstallBatch? = null,
    val pendingInstallQueue: Int = 0,
    val isInspectingInstall: Boolean = false,
    val installPreviewError: String? = null,
    val selectedAppForHub: AppInfo? = null,
    val appDetails: AppDetails? = null,
    val isLoadingAppDetails: Boolean = false,
    val appDetailsError: String? = null
)
