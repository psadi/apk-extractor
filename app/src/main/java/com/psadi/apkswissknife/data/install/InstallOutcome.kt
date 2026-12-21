package com.psadi.apkswissknife.data.install

/**
 * Result of an install attempt through [InstallerRepository].
 *
 * [Started] means the PackageInstaller session was committed; the system may still
 * show a confirmation dialog before the app is actually installed. [warning] carries
 * a non-fatal problem such as optional OBB files that could not be copied.
 */
sealed interface InstallOutcome {
    data class Started(
        val appName: String,
        val packageName: String? = null,
        val warning: String? = null
    ) : InstallOutcome

    /** The app is missing the "install unknown apps" permission for this package. */
    data class NeedsPermission(val appName: String? = null) : InstallOutcome

    /** Pre-flight validation refused the install before any session was created. */
    data class Rejected(val reason: String) : InstallOutcome

    /** Session creation, streaming or commit failed. */
    data class Failed(val message: String) : InstallOutcome
}
