package io.github.abhisekparichha.canm.core.platform

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService

/**
 * Re-requests NotificationListenerService binding after device reboot (PLAN.md §2, §8b g).
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) return

        val enabled = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ) ?: return
        val component = ComponentName(context, CanmNotificationListener::class.java)
        if (enabled.split(":").any { it.equals(component.flattenToString(), ignoreCase = true) }) {
            runCatching { NotificationListenerService.requestRebind(component) }
        }
    }
}
