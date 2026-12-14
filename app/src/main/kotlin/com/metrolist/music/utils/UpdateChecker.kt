/**
 * MuSicX Project (C) 2026
 * Credits to Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.music.utils

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.metrolist.music.BuildConfig
import com.metrolist.music.R
import com.metrolist.music.constants.DismissedKmpUpdateKey
import com.metrolist.music.constants.DismissedStandaloneUpdateKey
import com.metrolist.music.constants.UpdateNotificationsEnabledKey
import com.metrolist.music.innertube.models.ReleaseInfo
import kotlinx.coroutines.flow.first
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences

data class AvailableUpdate(
    val release: ReleaseInfo,
    val downloadUrl: String,
    val isKmp: Boolean,
) {
    val dismissalKey = if (isKmp) DismissedKmpUpdateKey else DismissedStandaloneUpdateKey
}

/**
 * Handles update checking and notification posting.
 * Extracted from MainActivity to reduce its size.
 */
object UpdateChecker {

    /**
     * Check for available updates and return the update if one is available and not dismissed.
     * Also posts a notification if notifications are enabled and permission granted.
     *
     * @param context Android context for notifications and resources
     * @param dataStore DataStore for preferences (dismissal keys, notification settings)
     * @param onLatestVersionNameChange Callback to update version name in UI
     * @return AvailableUpdate if an update is available and not dismissed, null otherwise
     */
    suspend fun checkForUpdate(
        context: Context,
        dataStore: DataStore<Preferences>,
        onLatestVersionNameChange: (String) -> Unit,
    ): AvailableUpdate? {
        val preferences = dataStore.data.first()
        val notificationsEnabled = preferences[UpdateNotificationsEnabledKey] ?: true
        val (releaseInfo, hasUpdate) = Updater.checkForUpdate().getOrNull() ?: (null to false)
        releaseInfo?.let { onLatestVersionNameChange(it.versionName) }

        val standaloneUpdate =
            releaseInfo
                ?.takeIf { hasUpdate }
                ?.let { release ->
                    Updater.getDownloadUrlForCurrentVariant(release)?.let { downloadUrl ->
                        AvailableUpdate(release, downloadUrl, isKmp = false)
                    }
                }
        val kmpUpdate =
            Updater.getLatestKmpRelease().getOrNull()?.let { release ->
                release.assets.firstOrNull()?.let { asset ->
                    AvailableUpdate(release, asset.downloadUrl, isKmp = true)
                }
            }
        val update = kmpUpdate ?: standaloneUpdate
        val availableUpdate = update?.takeUnless {
            it.release.tagName == preferences[it.dismissalKey]
        }

        if (update != null && notificationsEnabled) {
            postUpdateNotification(context, update)
        }

        return availableUpdate
    }

    /**
     * Post a notification for an available update.
     */
    private fun postUpdateNotification(
        context: Context,
        update: AvailableUpdate,
    ) {
        val intent = Intent(Intent.ACTION_VIEW, update.downloadUrl.toUri())
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pending = PendingIntent.getActivity(context, 1001, intent, flags)
        val notificationText =
            if (update.isKmp) {
                context.getString(R.string.kmp_upgrade_warning)
            } else {
                update.release.versionName
            }
        val notification =
            NotificationCompat
                .Builder(context, "updates")
                .setSmallIcon(R.drawable.update)
                .setContentTitle(
                    if (update.isKmp) {
                        context.getString(R.string.kmp_upgrade_title, update.release.versionName)
                    } else {
                        context.getString(R.string.update_available_title)
                    },
                )
                .setContentText(notificationText)
                .apply {
                    if (update.isKmp) {
                        setStyle(NotificationCompat.BigTextStyle().bigText(notificationText))
                    }
                }
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            NotificationManagerCompat.from(context).notify(1001, notification)
        }
    }

    /**
     * Reset version name to base when update checking is disabled.
     */
    fun resetVersionName(onLatestVersionNameChange: (String) -> Unit) {
        onLatestVersionNameChange(BuildConfig.BASE_VERSION_NAME)
    }
}
