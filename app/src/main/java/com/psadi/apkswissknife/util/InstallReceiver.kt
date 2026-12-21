package com.psadi.apkswissknife.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.widget.Toast

class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        val appName = intent.getStringExtra("appName") ?: "Application"

        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirmIntent != null) {
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    val options = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        android.app.ActivityOptions.makeBasic().apply {
                            setPendingIntentBackgroundActivityStartMode(
                                android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                            )
                        }.toBundle()
                    } else {
                        null
                    }
                    context.startActivity(confirmIntent, options)
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                Toast.makeText(context, "$appName installed successfully!", Toast.LENGTH_LONG).show()
                try {
                    val refreshIntent = Intent("com.psadi.apkswissknife.REFRESH_APPS").apply {
                        setPackage(context.packageName)
                    }
                    context.sendBroadcast(refreshIntent)
                } catch (_: Exception) {}
            }
            else -> {
                val errorMsg = message ?: "Status code $status"
                Toast.makeText(context, "Installation failed for $appName: $errorMsg", Toast.LENGTH_LONG).show()
            }
        }

        // Let the in-app install queue know a session reached a terminal state so the
        // next queued app can start.
        try {
            val resultIntent = Intent(ACTION_INSTALL_RESULT).apply {
                setPackage(context.packageName)
                putExtra(EXTRA_STATUS, status)
                putExtra("appName", appName)
            }
            context.sendBroadcast(resultIntent)
        } catch (_: Exception) {}
    }

    companion object {
        const val ACTION_INSTALL_RESULT = "com.psadi.apkswissknife.INSTALL_RESULT"
        const val EXTRA_STATUS = "status"
    }
}
