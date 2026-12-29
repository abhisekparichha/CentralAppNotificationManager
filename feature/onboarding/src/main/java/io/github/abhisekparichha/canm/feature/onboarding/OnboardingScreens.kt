package io.github.abhisekparichha.canm.feature.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import io.github.abhisekparichha.canm.core.designsystem.FlatSectionCard
import io.github.abhisekparichha.canm.core.designsystem.PlainDivider
import io.github.abhisekparichha.canm.core.designsystem.R as DesignR
import io.github.abhisekparichha.canm.core.model.PermissionKind

/**
 * First-launch screen (UX.md J1): asks for NOTHING on launch.
 * No carousel, no login, no animation — three plain features + structural privacy facts.
 */
@Composable
fun FirstLaunchScreen(
    onSetupFeature: (PermissionKind) -> Unit,
    onContinueToHome: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                painter = painterResource(id = DesignR.drawable.ic_zen_buddha),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
            Text(
                text = "Notification Manager",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Text(
            text = "Stop noisy alerts. Never miss an OTP or call.",
            style = MaterialTheme.typography.headlineSmall
        )
        Text(
            text = "Quiet every promo and distraction from one place — without touching other apps' settings. Nothing is requested until you choose a feature.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        FlatSectionCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
            Text(
                text = "Calls, SMS/OTPs, WhatsApp, Telegram & bank alerts stay Always Allowed.",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "One shield over your apps' push notifications. Urgent messages still ring through immediately.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
            )
        }

        FlatSectionCard {
            FeatureRow(
                title = "Filter push notifications (Allow · Digest · Mute)",
                description = "Uses Android notification access to catch noisy alerts as they arrive and silence or batch them into quiet check-ins.",
                onSetup = { onSetupFeature(PermissionKind.NOTIFICATION_ACCESS) }
            )
            PlainDivider()
            FeatureRow(
                title = "Compare alerts against screen time",
                description = "Uses Android usage access to count app time and unlocks. Works on its own even if notification access stays off.",
                onSetup = { onSetupFeature(PermissionKind.USAGE_ACCESS) }
            )
            PlainDivider()
            FeatureRow(
                title = "Keep quiet hours completely silent",
                description = "Uses Do Not Disturb access so muted alerts cannot make even a brief sound before being dismissed.",
                onSetup = { onSetupFeature(PermissionKind.DND_ACCESS) }
            )
        }

        FlatSectionCard {
            Text("Proof, not promises", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "No internet · No account · No ads · Open source (GPL-3). Message text is not saved unless you turn it on.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        TextButton(
            onClick = onContinueToHome,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Explore first")
        }
    }
}

@Composable
private fun FeatureRow(
    title: String,
    description: String,
    onSetup: () -> Unit
) {
    Column(modifier = Modifier.padding(vertical = 12.dp)) {
        Text(text = title, style = MaterialTheme.typography.titleMedium)
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            OutlinedButton(onClick = onSetup) {
                Text("Set up")
            }
        }
    }
}

/**
 * Plain pre-permission sheet explaining what is read, kept, and sent (UX.md J2).
 */
@Composable
fun PermissionRationaleSheet(
    kind: PermissionKind,
    onOpenSettings: () -> Unit,
    onNotNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val copy = when (kind) {
        PermissionKind.NOTIFICATION_ACCESS -> Triple(
            "Notification access",
            "Lets this app act as a filter over incoming push alerts. It checks which app posted an alert, its channel, category, and time — message text is not saved by default.",
            "Stays on this phone for 30 days. There is no internet permission, so nothing can leave your device."
        )
        PermissionKind.USAGE_ACCESS -> Triple(
            "Usage access",
            "Reads app open/close times and screen unlock counts to show screen time and long feed sessions.",
            "Stays on this phone for 90 days. Screen time works even if notification access stays off."
        )
        PermissionKind.DND_ACCESS -> Triple(
            "Do Not Disturb access",
            "Lets this app turn on one named quiet rule during pauses or Bedtime so muted alerts stay completely silent while calls and alarms still ring.",
            "Only used for quiet rules you enable. Turn it off any time in Android settings."
        )
        PermissionKind.POST_NOTIFICATIONS -> Triple(
            "Post notifications",
            "Lets this app deliver the quiet digest summaries or reminders you turn on.",
            "No promos, no streaks, and no unrequested alerts."
        )
        PermissionKind.OVERLAY -> Triple(
            "Display over other apps",
            "Optional: shows a brief reminder card when a feed-app session passes your chosen limit.",
            "Declining keeps ordinary notification reminders working normally."
        )
        PermissionKind.BATTERY_EXEMPTION -> Triple(
            "Keep running in the background",
            "Stops Android's battery saver from silently pausing notification filtering when your phone is idle.",
            "Optional. If Android ever pauses filtering, Home will tell you clearly."
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(copy.first, style = MaterialTheme.typography.titleLarge)
        Text("What this enables", style = MaterialTheme.typography.titleMedium)
        Text(copy.second, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Where your data stays", style = MaterialTheme.typography.titleMedium)
        Text(copy.third, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = "The next screen is Android's own system settings — not an app popup. You can turn it off any time, and other apps' own settings stay untouched.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(4.dp))
        Button(onClick = onOpenSettings, modifier = Modifier.fillMaxWidth()) {
            Text("Open Android settings")
        }
        OutlinedButton(onClick = onNotNow, modifier = Modifier.fillMaxWidth()) {
            Text("Not now")
        }
    }
}
