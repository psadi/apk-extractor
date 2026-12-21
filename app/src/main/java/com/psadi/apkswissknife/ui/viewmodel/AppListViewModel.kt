package com.psadi.apkswissknife.ui.viewmodel

import android.app.Application
import android.content.Context
import android.content.pm.PackageInstaller
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.psadi.apkswissknife.data.model.AppCategory
import com.psadi.apkswissknife.data.model.AppInfo
import com.psadi.apkswissknife.data.model.ExtractionState
import com.psadi.apkswissknife.data.model.ExtractedApk
import com.psadi.apkswissknife.data.`package`.AppPackageScanner
import com.psadi.apkswissknife.data.install.InstallOutcome
import com.psadi.apkswissknife.data.install.InstallerRepository
import com.psadi.apkswissknife.data.install.PreviewOutcome
import com.psadi.apkswissknife.data.info.AppDetails
import com.psadi.apkswissknife.data.info.AppDetailsExport
import com.psadi.apkswissknife.data.info.AppDetailsRepository
import com.psadi.apkswissknife.data.preferences.PreferencesManager
import com.psadi.apkswissknife.data.storage.StorageRepository
import com.psadi.apkswissknife.util.IntentUtil
import com.psadi.apkswissknife.util.SearchUtil
import com.psadi.apkswissknife.util.computeAlphabetIndexMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppListViewModel(application: Application) : AndroidViewModel(application) {

    private val packageScanner = AppPackageScanner(application)
    private val storageRepository = StorageRepository(application)
    private val installerRepository = InstallerRepository(application)
    private val preferencesManager = PreferencesManager(application)
    private val appDetailsRepository = AppDetailsRepository(application)

    private val _uiState = MutableStateFlow(AppListUiState())
    val uiState: StateFlow<AppListUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val savedCategory = preferencesManager.selectedCategory.first()
            val savedFolder = preferencesManager.customFolderUri.first()
            _uiState.update {
                it.copy(
                    selectedCategory = savedCategory,
                    customFolderUriString = savedFolder
                )
            }
            loadApps()
        }
    }

    fun loadApps(showLoading: Boolean = true) {
        viewModelScope.launch {
            if (showLoading) {
                _uiState.update { it.copy(isLoading = true) }
            }
            val customUri = _uiState.value.customFolderUriString?.let { Uri.parse(it) }
            val apps = packageScanner.getInstalledApps()
            val extracted = storageRepository.getExtractedApks(customUri)
            val userCount = apps.count { !it.isSystemApp }
            val systemCount = apps.count { it.isSystemApp }
            val extractedCount = extracted.size
            val allCount = apps.size

            _uiState.update { state ->
                val filtered = filterAndSortApps(apps, state.searchQuery, state.selectedCategory)
                val filteredExtracted = filterExtractedApps(extracted, state.searchQuery)
                val indexMap = computeAlphabetIndexMap(filtered)
                val trimmed = state.searchQuery.trim()
                val isSearching = trimmed.isNotEmpty()

                val matchUser = if (isSearching) apps.count { !it.isSystemApp && SearchUtil.matchesApp(it, trimmed) } else userCount
                val matchSystem = if (isSearching) apps.count { it.isSystemApp && SearchUtil.matchesApp(it, trimmed) } else systemCount
                val matchAll = if (isSearching) matchUser + matchSystem else allCount
                val matchExtracted = if (isSearching) extracted.count { SearchUtil.matchesExtracted(it, trimmed) } else extractedCount

                state.copy(
                    isLoading = false,
                    allApps = apps,
                    filteredApps = filtered,
                    allExtractedApps = extracted,
                    filteredExtractedApps = filteredExtracted,
                    allAppCount = allCount,
                    userAppCount = userCount,
                    systemAppCount = systemCount,
                    extractedAppCount = extractedCount,
                    searchMatchAllCount = matchAll,
                    searchMatchUserCount = matchUser,
                    searchMatchSystemCount = matchSystem,
                    searchMatchExtractedCount = matchExtracted,
                    alphabetIndexMap = indexMap
                )
            }
        }
    }

    fun loadExtractedApps() {
        viewModelScope.launch {
            val customUri = _uiState.value.customFolderUriString?.let { Uri.parse(it) }
            val extracted = storageRepository.getExtractedApks(customUri)
            _uiState.update { state ->
                val filteredExtracted = filterExtractedApps(extracted, state.searchQuery)
                val trimmed = state.searchQuery.trim()
                val matchExtracted = if (trimmed.isNotEmpty()) {
                    extracted.count { SearchUtil.matchesExtracted(it, trimmed) }
                } else {
                    extracted.size
                }
                state.copy(
                    allExtractedApps = extracted,
                    filteredExtractedApps = filteredExtracted,
                    extractedAppCount = extracted.size,
                    searchMatchExtractedCount = matchExtracted
                )
            }
        }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { state ->
            val filtered = filterAndSortApps(state.allApps, query, state.selectedCategory)
            val filteredExtracted = filterExtractedApps(state.allExtractedApps, query)
            val indexMap = computeAlphabetIndexMap(filtered)
            val trimmed = query.trim()
            val isSearching = trimmed.isNotEmpty()

            val matchUser = if (isSearching) state.allApps.count { !it.isSystemApp && SearchUtil.matchesApp(it, trimmed) } else state.userAppCount
            val matchSystem = if (isSearching) state.allApps.count { it.isSystemApp && SearchUtil.matchesApp(it, trimmed) } else state.systemAppCount
            val matchAll = if (isSearching) matchUser + matchSystem else state.allAppCount
            val matchExtracted = if (isSearching) state.allExtractedApps.count { SearchUtil.matchesExtracted(it, trimmed) } else state.extractedAppCount

            state.copy(
                searchQuery = query,
                filteredApps = filtered,
                filteredExtractedApps = filteredExtracted,
                searchMatchAllCount = matchAll,
                searchMatchUserCount = matchUser,
                searchMatchSystemCount = matchSystem,
                searchMatchExtractedCount = matchExtracted,
                alphabetIndexMap = indexMap
            )
        }
    }

    fun onCategorySelected(category: AppCategory) {
        viewModelScope.launch {
            preferencesManager.setSelectedCategory(category)
        }
        _uiState.update { state ->
            val filtered = filterAndSortApps(state.allApps, state.searchQuery, category)
            val filteredExtracted = filterExtractedApps(state.allExtractedApps, state.searchQuery)
            val indexMap = computeAlphabetIndexMap(filtered)
            state.copy(
                selectedCategory = category,
                filteredApps = filtered,
                filteredExtractedApps = filteredExtracted,
                alphabetIndexMap = indexMap
            )
        }
    }

    fun onAppClicked(appInfo: AppInfo) {
        extractApk(appInfo)
    }

    fun onAppActionRequested(appInfo: AppInfo) {
        _uiState.update { it.copy(selectedAppForSheet = appInfo) }
    }

    fun onDismissBottomSheet() {
        _uiState.update { it.copy(selectedAppForSheet = null) }
    }

    fun extractApk(appInfo: AppInfo) {
        viewModelScope.launch {
            val customUri = _uiState.value.customFolderUriString?.let { Uri.parse(it) }
            val exists = storageRepository.checkApkAlreadyExists(appInfo, customUri)
            if (exists) {
                _uiState.update {
                    it.copy(
                        activeExtractionState = ExtractionState.AlreadyExists(
                            appName = appInfo.appName,
                            fileName = appInfo.sanitizedBundleFileName,
                            appInfo = appInfo
                        )
                    )
                }
                return@launch
            }
            doExtractApk(appInfo)
        }
    }

    fun extractApkForce(appInfo: AppInfo) {
        viewModelScope.launch {
            doExtractApk(appInfo)
        }
    }

    private suspend fun doExtractApk(appInfo: AppInfo) {
        _uiState.update {
            it.copy(
                activeExtractionState = ExtractionState.Extracting(
                    packageName = appInfo.packageName,
                    appName = appInfo.appName,
                    progress = 0f
                )
            )
        }

        val customUri = _uiState.value.customFolderUriString?.let { Uri.parse(it) }

        val result = storageRepository.extractApk(
            appInfo = appInfo,
            customFolderUri = customUri,
            onProgress = { progress ->
                _uiState.update { state ->
                    if (state.activeExtractionState is ExtractionState.Extracting) {
                        state.copy(
                            activeExtractionState = state.activeExtractionState.copy(progress = progress)
                        )
                    } else {
                        state
                    }
                }
            }
        )

        result.fold(
            onSuccess = { extracted ->
                _uiState.update {
                    it.copy(
                        activeExtractionState = ExtractionState.Success(
                            appName = appInfo.appName,
                            fileName = extracted.fileName,
                            destinationPath = extracted.destinationDisplayName,
                            shareableUri = extracted.shareableUri,
                            destinationFolderUri = extracted.folderUri,
                            appInfo = appInfo
                        )
                    )
                }
                loadExtractedApps()
            },
            onFailure = { error ->
                _uiState.update {
                    it.copy(
                        activeExtractionState = ExtractionState.Error(
                            appName = appInfo.appName,
                            message = error.localizedMessage ?: "Unknown extraction error"
                        )
                    )
                }
            }
        )
    }

    fun shareApk(appInfo: AppInfo, context: Context) {
        viewModelScope.launch {
            val result = storageRepository.getShareableUriForApp(appInfo)
            result.fold(
                onSuccess = { uri ->
                    IntentUtil.shareApk(context, uri, appInfo.appName)
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            activeExtractionState = ExtractionState.Error(
                                appName = appInfo.appName,
                                message = "Cannot share APK: ${error.localizedMessage}"
                            )
                        )
                    }
                }
            )
        }
    }

    fun openAppInfo(appInfo: AppInfo, context: Context) {
        IntentUtil.openAppInfo(context, appInfo.packageName)
    }

    fun openFolder(folderUri: Uri?, context: Context) {
        IntentUtil.openFolder(context, folderUri)
    }

    fun setCustomFolderUri(uri: Uri?) {
        val uriString = uri?.toString()
        viewModelScope.launch {
            preferencesManager.setCustomFolderUri(uriString)
        }
        _uiState.update { it.copy(customFolderUriString = uriString) }
    }

    fun setSettingsDialogOpen(isOpen: Boolean) {
        _uiState.update { it.copy(isSettingsDialogOpen = isOpen) }
    }

    fun clearActiveExtraction() {
        _uiState.update { it.copy(activeExtractionState = ExtractionState.Idle) }
    }

    // ---- Install queue ----------------------------------------------------

    private sealed interface InstallJob {
        data class Uris(val uris: List<Uri>, val copyObb: Boolean) : InstallJob
        data class Extracted(val item: ExtractedApk) : InstallJob
        data class Installed(val appInfo: AppInfo) : InstallJob
    }

    private val installQueue = ArrayDeque<InstallJob>()
    private var installInFlight = false

    fun installExtractedApk(context: Context, item: ExtractedApk) {
        enqueueInstall(context, InstallJob.Extracted(item))
    }

    /** Installs the installed app's current APK (base + all splits) as a backup restore/reinstall. */
    fun installInstalledApp(context: Context, appInfo: AppInfo) {
        enqueueInstall(context, InstallJob.Installed(appInfo))
    }

    /** Queues a user-picked selection of .apk files or .apks/.xapk/.apkm bundles. */
    fun installFromUris(context: Context, uris: List<Uri>) {
        enqueueInstall(context, InstallJob.Uris(uris, copyObb = false))
    }

    private fun enqueueInstall(context: Context, job: InstallJob) {
        installQueue.addLast(job)
        _uiState.update { it.copy(pendingInstallQueue = installQueue.size) }
        pumpInstallQueue(context)
    }

    /**
     * Runs one queued install at a time. A session that started has to finish (user
     * confirmation + result broadcast) before the next app is offered, so the system
     * installer dialogs don't overlap.
     */
    private fun pumpInstallQueue(context: Context) {
        if (installInFlight) return
        val job = installQueue.removeFirstOrNull()
        if (job == null) {
            _uiState.update { it.copy(pendingInstallQueue = 0) }
            return
        }
        installInFlight = true
        _uiState.update { it.copy(pendingInstallQueue = installQueue.size) }
        val appContext = context.applicationContext
        viewModelScope.launch {
            val outcome = when (job) {
                is InstallJob.Uris -> installerRepository.installFromUris(job.uris, job.copyObb)
                is InstallJob.Extracted -> installerRepository.installExtractedApk(job.item)
                is InstallJob.Installed -> installerRepository.installInstalledApp(job.appInfo)
            }
            IntentUtil.showInstallOutcome(appContext, outcome)
            if (outcome !is InstallOutcome.Started) {
                installInFlight = false
                pumpInstallQueue(appContext)
            }
        }
    }

    /** Called from MainActivity when InstallReceiver reports a session result. */
    fun onInstallResult(status: Int) {
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) return
        if (!installInFlight) return
        installInFlight = false
        pumpInstallQueue(getApplication())
    }

    // ---- Install preview ------------------------------------------------

    /**
     * Inspects files picked from SAF or opened via "Open with" and opens the
     * pre-install confirmation sheet before any install session is created.
     */
    fun previewInstallFromUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isInspectingInstall = true, installPreviewError = null) }
            val outcome = installerRepository.inspectUris(uris)
            _uiState.update { state ->
                when (outcome) {
                    is PreviewOutcome.Ready -> state.copy(
                        isInspectingInstall = false,
                        installBatch = outcome.batch
                    )

                    is PreviewOutcome.Unavailable -> state.copy(
                        isInspectingInstall = false,
                        installPreviewError = outcome.message
                    )
                }
            }
        }
    }

    fun confirmPendingInstall(context: Context, copyObb: Boolean) {
        val batch = _uiState.value.installBatch ?: return
        if (!batch.canConfirm) return
        val jobs = batch.apps.mapIndexed { index, app ->
            InstallJob.Uris(
                uris = batch.sourceUris.getOrElse(index) { emptyList() },
                copyObb = copyObb && app.obbCount > 0 && app.obbCopySupported
            )
        }.filter { it.uris.isNotEmpty() }
        dismissInstallPreview()
        if (jobs.isEmpty()) return
        val appContext = context.applicationContext
        jobs.forEach { installQueue.addLast(it) }
        _uiState.update { it.copy(pendingInstallQueue = installQueue.size) }
        pumpInstallQueue(appContext)
    }

    fun dismissInstallPreview() {
        _uiState.update { it.copy(installBatch = null) }
    }

    fun clearInstallPreviewError() {
        _uiState.update { it.copy(installPreviewError = null) }
    }

    /** Opens the system uninstall confirmation dialog for an installed app. */
    fun uninstallApp(context: Context, appInfo: AppInfo) {
        IntentUtil.uninstallApp(context, appInfo.packageName)
    }

    fun showInstallError(message: String) {
        _uiState.update { it.copy(installPreviewError = message) }
    }

    fun shareExtractedApk(context: Context, item: ExtractedApk) {
        IntentUtil.shareApk(context, item.fileUri, item.appName)
    }

    // ---- App info hub --------------------------------------------------

    fun openAppHub(appInfo: AppInfo) {
        _uiState.update {
            it.copy(
                selectedAppForHub = appInfo,
                appDetails = null,
                isLoadingAppDetails = true,
                appDetailsError = null
            )
        }
        viewModelScope.launch {
            val details = appDetailsRepository.getDetails(appInfo.packageName)
            _uiState.update { state ->
                if (state.selectedAppForHub?.packageName != appInfo.packageName) {
                    state
                } else {
                    state.copy(
                        appDetails = details,
                        isLoadingAppDetails = false,
                        appDetailsError = if (details == null) {
                            "Could not read details for ${appInfo.packageName}"
                        } else {
                            null
                        }
                    )
                }
            }
        }
    }

    fun refreshAppHub() {
        _uiState.value.selectedAppForHub?.let { openAppHub(it) }
    }

    fun closeAppHub() {
        _uiState.update {
            it.copy(
                selectedAppForHub = null,
                appDetails = null,
                isLoadingAppDetails = false,
                appDetailsError = null
            )
        }
    }

    fun launchApp(context: Context, packageName: String) {
        IntentUtil.launchApp(context, packageName)
    }

    fun openPlayStore(context: Context, packageName: String) {
        IntentUtil.openPlayStore(context, packageName)
    }

    fun copyText(context: Context, label: String, text: String) {
        IntentUtil.copyToClipboard(context, label, text)
    }

    fun exportAppDetails(context: Context, details: AppDetails, asJson: Boolean) {
        val text = if (asJson) AppDetailsExport.toJson(details) else AppDetailsExport.toText(details)
        IntentUtil.shareText(context, "${details.appName} app info", text)
    }

    fun openUsageAccessSettings(context: Context) {
        IntentUtil.openUsageAccessSettings(context)
    }

    fun deleteExtractedApk(item: ExtractedApk) {
        viewModelScope.launch {
            storageRepository.deleteExtractedApk(item)
            // Always reload extracted apps so UI updates to actual storage state
            loadExtractedApps()
        }
    }

    private fun filterExtractedApps(
        apps: List<ExtractedApk>,
        query: String
    ): List<ExtractedApk> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return apps
        return apps.filter { SearchUtil.matchesExtracted(it, trimmed) }
    }

    private fun filterAndSortApps(
        apps: List<AppInfo>,
        query: String,
        category: AppCategory
    ): List<AppInfo> {
        val trimmed = query.trim()
        return apps.filter { app ->
            val matchesCategory = when (category) {
                AppCategory.ALL -> true
                AppCategory.USER -> !app.isSystemApp
                AppCategory.SYSTEM -> app.isSystemApp
                AppCategory.EXTRACTED -> false
            }
            matchesCategory && SearchUtil.matchesApp(app, trimmed)
        }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.appName })
    }

}
