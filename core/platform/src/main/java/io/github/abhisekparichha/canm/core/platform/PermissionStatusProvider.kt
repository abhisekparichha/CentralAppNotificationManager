package io.github.abhisekparichha.canm.core.platform

import android.Manifest
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.abhisekparichha.canm.core.model.PermissionHealth
import io.github.abhisekparichha.canm.core.model.PermissionKind
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Inspects real runtime permission status and builds direct settings / revoke intents
 * so every permission can be granted or revoked honestly (UX.md J2, J10, J11).
 */
@Singleton
class PermissionStatusProvider @Inject constructor(
    @ApplicationContext private val context: Context
) {
    fun getAllHealth(): List<PermissionHealth> = listOf(
        PermissionHealth(
            kind = PermissionKind.NOTIFICATION_ACCESS,
            granted = isNotificationAccessGranted(),
            listenerBound = CanmNotificationListener.isConnected.value
        ),
        PermissionHealth(
            kind = PermissionKind.USAGE_ACCESS,
            granted = isUsageAccessGranted()
        ),
        PermissionHealth(
            kind = PermissionKind.DND_ACCESS,
            granted = isDndAccessGranted()
        ),
        PermissionHealth(
            kind = PermissionKind.POST_NOTIFICATIONS,
            granted = isPostNotificationsGranted()
        ),
        PermissionHealth(
            kind = PermissionKind.OVERLAY,
            granted = isOverlayGranted()
        ),
        PermissionHealth(
            kind = PermissionKind.BATTERY_EXEMPTION,
            granted = isIgnoringBatteryOptimizations()
        )
    )

    fun isNotificationAccessGranted(): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ) ?: return false
        val expected = ComponentName(context, CanmNotificationListener::class.java).flattenToString()
        return enabled.split(":").any { it.equals(expected, ignoreCase = true) }
    }

    fun isUsageAccessGranted(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun isDndAccessGranted(): Boolean {
        val nm = context.getSystemService(NotificationManager::class.java)
        return nm?.isNotificationPolicyAccessGranted == true
    }

    fun isPostNotificationsGranted(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun isOverlayGranted(): Boolean = Settings.canDrawOverlays(context)

    fun isIgnoringBatteryOptimizations(): Boolean {
        val pm = context.getSystemService(PowerManager::class.java)
        return pm?.isIgnoringBatteryOptimizations(context.packageName) == true
    }

    fun requestListenerRebind() {
        if (isNotificationAccessGranted()) {
            runCatching {
                NotificationListenerService.requestRebind(
                    ComponentName(context, CanmNotificationListener::class.java)
                )
            }
        }
    }

    fun settingsIntentFor(kind: PermissionKind): Intent = when (kind) {
        PermissionKind.NOTIFICATION_ACCESS ->
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        PermissionKind.USAGE_ACCESS ->
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        PermissionKind.DND_ACCESS ->
            Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
        PermissionKind.POST_NOTIFICATIONS ->
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        PermissionKind.OVERLAY ->
            Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
        PermissionKind.BATTERY_EXEMPTION ->
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
