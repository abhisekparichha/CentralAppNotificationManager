package io.github.abhisekparichha.canm

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsPaused
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.abhisekparichha.canm.core.designsystem.FlatSectionCard
import io.github.abhisekparichha.canm.core.designsystem.GroupedListItem
import io.github.abhisekparichha.canm.core.designsystem.KeyValueRow
import io.github.abhisekparichha.canm.core.designsystem.MetricStat
import io.github.abhisekparichha.canm.core.designsystem.PlainDivider
import io.github.abhisekparichha.canm.core.designsystem.ProofChip
import io.github.abhisekparichha.canm.core.designsystem.SectionLabel
import io.github.abhisekparichha.canm.core.model.MasterMode
import io.github.abhisekparichha.canm.core.model.PermissionKind
import io.github.abhisekparichha.canm.core.model.PrivacyLogFormatter
import io.github.abhisekparichha.canm.core.model.ThemePreference

/**
 * Home tab upgraded with 2024–2026 award-inspired patterns:
 * - Material 3 Expressive tonal hierarchy & grouped-item radii (UX Design Award | Product 2026)
 * - Measure-to-Proof structural privacy chips (Wiha × Sparkify, UX Design Award 2026)
 * - Emphasized tabular-nums glanceable metrics (Tide Guide, Apple Design Award 2026)
 * - Calm, non-punitive language (Gentler Streak, Apple Design Award 2024)
 */
@Composable
fun HomeScreen(
    state: HomeUiState,
    onToggleMasterBlockAll: (Boolean) -> Unit,
    onFocusPauseFor: (Long) -> Unit = {},
    onOpenNoisy: () -> Unit,
    onOpenHeld: () -> Unit,
    onOpenWhatCanSee: () -> Unit,
    onOpenPrivacyLog: () -> Unit,
    onFixPermission: (PermissionKind) -> Unit,
    modifier: Modifier = Modifier
) {
    val blockAll = state.globalState.masterMode == MasterMode.BLOCK_ALL
    val masterBg by animateColorAsState(
        targetValue = if (blockAll) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "masterBg"
    )
    val masterTitleColor = if (blockAll) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    val masterSubColor = if (blockAll) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
    val allowedToday = (state.notificationsToday - state.heldToday).coerceAtLeast(0)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Icon(
                        painter = androidx.compose.ui.res.painterResource(
                            id = io.github.abhisekparichha.canm.core.designsystem.R.drawable.ic_zen_buddha
                        ),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Notification Manager",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Text("Your quiet shield", style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = "Promos & noise filtered. Calls, OTPs & chats stay live.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(2.dp))
                // Unclipped single-row proof strip directly opening Proof, not promises
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ProofChip(
                        text = "No internet",
                        iconRes = io.github.abhisekparichha.canm.core.designsystem.R.drawable.ic_zen_lotus_shield,
                        onClick = onOpenWhatCanSee
                    )
                    ProofChip(
                        text = if (state.globalState.storeHeldText) "Text 7d" else "Text not saved",
                        iconRes = io.github.abhisekparichha.canm.core.designsystem.R.drawable.ic_zen_leaf_eye,
                        onClick = onOpenWhatCanSee
                    )
                    ProofChip(
                        text = "Encrypted",
                        icon = Icons.Outlined.Lock,
                        onClick = onOpenWhatCanSee
                    )
                }
            }
        }

        if (state.monitoringStoppedWarning) {
            item {
                FlatSectionCard(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text(
                        text = "Notification filtering is paused",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Turn on Android notification access so this filter can silence or batch incoming alerts. Screen time works without it.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.88f)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onFixPermission(PermissionKind.NOTIFICATION_ACCESS) }) {
                            Text("Turn it on")
                        }
                        OutlinedButton(onClick = { onFixPermission(PermissionKind.BATTERY_EXEMPTION) }) {
                            Text("Battery settings")
                        }
                    }
                }
            }
        }

        // Glanceable Hero Metrics (outcome-first with subtle Buddha watermark)
        item {
            androidx.compose.material3.Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenHeld),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp
            ) {
                androidx.compose.foundation.layout.Box {
                    Icon(
                        painter = androidx.compose.ui.res.painterResource(
                            id = io.github.abhisekparichha.canm.core.designsystem.R.drawable.ic_zen_buddha
                        ),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.06f),
                        modifier = Modifier
                            .size(92.dp)
                            .align(Alignment.TopEnd)
                            .padding(top = 8.dp, end = 8.dp)
                    )
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Today", style = MaterialTheme.typography.titleMedium)
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                contentDescription = "Open held notifications",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            MetricStat(
                                value = "${state.heldToday}",
                                label = "Silenced",
                                valueColor = if (state.heldToday > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            MetricStat(
                                value = "$allowedToday",
                                label = "Allowed",
                                modifier = Modifier.weight(1f)
                            )
                            MetricStat(
                                value = if (state.noisyCount > 0) "${state.noisyCount}" else "Day 1/3",
                                label = if (state.noisyCount > 0) "Noisy apps" else "Scanning",
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (state.heldToday > 0) {
                            Spacer(modifier = Modifier.height(10.dp))
                            PlainDivider()
                            Spacer(modifier = Modifier.height(8.dp))
                            val noun = if (state.heldToday == 1) "interruption" else "interruptions"
                            Text(
                                text = "${state.heldToday} $noun kept out of your pocket today.",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }

        // Emphasized Focus pause control with real duration chips
        item {
            FlatSectionCard(containerColor = masterBg) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = androidx.compose.ui.res.painterResource(
                                id = io.github.abhisekparichha.canm.core.designsystem.R.drawable.ic_zen_crescent_lotus
                            ),
                            contentDescription = null,
                            tint = if (blockAll) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = if (blockAll) "Focus pause is ON" else "Focus pause",
                                style = MaterialTheme.typography.titleMedium,
                                color = masterTitleColor
                            )
                            Text(
                                text = if (blockAll) {
                                    "Your phone is quiet. Calls, OTPs & chats still ring."
                                } else {
                                    "Silence everything except calls, OTPs & chats."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = masterSubColor
                            )
                        }
                    }
                    Switch(
                        checked = blockAll,
                        onCheckedChange = onToggleMasterBlockAll
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ProofChip(text = "30m", onClick = { onFocusPauseFor(30L * 60_000L) })
                    ProofChip(text = "1h", onClick = { onFocusPauseFor(60L * 60_000L) })
                    ProofChip(
                        text = "Until morning",
                        onClick = {
                            val now = java.time.ZonedDateTime.now()
                            var nextMorning = now.toLocalDate().atTime(7, 0).atZone(now.zone)
                            if (!nextMorning.isAfter(now)) nextMorning = nextMorning.plusDays(1)
                            val delay = java.time.Duration.between(now, nextMorning).toMillis()
                                .coerceAtLeast(30L * 60_000L)
                            onFocusPauseFor(delay)
                        }
                    )
                }
            }
        }

        // Grouped Review & audit actions with Zen monoline icons
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SectionLabel("Review & audit")
                Spacer(modifier = Modifier.height(2.dp))
                GroupedListItem(
                    index = 0,
                    count = 2,
                    modifier = Modifier.clickable(onClick = onOpenNoisy)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                painter = androidx.compose.ui.res.painterResource(
                                    id = io.github.abhisekparichha.canm.core.designsystem.R.drawable.ic_zen_ripple
                                ),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = if (state.noisyCount == 0) {
                                        "Loudest apps · Scanning (Day 1 of 3)"
                                    } else {
                                        "Loudest apps (${state.noisyCount})"
                                    },
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "Spots apps you ignore — mute in 1 tap.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Icon(
                            Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                GroupedListItem(
                    index = 1,
                    count = 2,
                    modifier = Modifier.clickable(onClick = onOpenWhatCanSee)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                painter = androidx.compose.ui.res.painterResource(
                                    id = io.github.abhisekparichha.canm.core.designsystem.R.drawable.ic_zen_lotus_shield
                                ),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text("Proof, not promises", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Permissions, offline check & privacy log.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Icon(
                            Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun WhatAppCanSeeScreen(
    state: HomeUiState,
    onBack: () -> Unit = {},
    onOpenSettings: (PermissionKind) -> Unit,
    onOpenPrivacyLog: () -> Unit,
    onDeleteAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    var confirmDelete by remember { mutableStateOf(false) }
    val visiblePermissions = remember(state.permissionHealth) {
        state.permissionHealth.filter { it.kind != PermissionKind.OVERLAY }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        item {
            Column(modifier = Modifier.padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                    Text("Proof, not promises", style = MaterialTheme.typography.headlineSmall)
                }
                Text(
                    text = "No internet permission means your data physically cannot leave this phone. Ever.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }

        itemsIndexed(visiblePermissions, key = { _, item -> item.kind.name }) { index, health ->
            val (title, reads) = when (health.kind) {
                PermissionKind.NOTIFICATION_ACCESS -> "Notification access" to "Checks which app posted an alert, its channel, category, and time. Message text is not saved by default (auto-deleted after 30 days)."
                PermissionKind.USAGE_ACCESS -> "Usage access" to "Optional: reads app open/close times and unlock counts for screen time (auto-deleted after 90 days)."
                PermissionKind.DND_ACCESS -> "Do Not Disturb access" to "Optional: runs one named quiet rule during pauses so muted alerts never make a brief sound."
                PermissionKind.POST_NOTIFICATIONS -> "Post notifications" to "Lets this app send the quiet digest summaries or reminders you turn on."
                PermissionKind.OVERLAY -> "Display over other apps" to "Not used in this build."
                PermissionKind.BATTERY_EXEMPTION -> "Keep running in background" to "Optional: stops phone battery settings from silently pausing notification filtering."
            }
            GroupedListItem(index = index, count = visiblePermissions.size) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(title, style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(reads, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedButton(onClick = { onOpenSettings(health.kind) }) {
                        Text(if (health.granted) "Manage" else "Turn on")
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                val status = when {
                    health.kind == PermissionKind.NOTIFICATION_ACCESS && health.granted && health.listenerBound == false -> "Allowed — paused by Android"
                    health.granted -> "Active"
                    else -> "Off"
                }
                Text(
                    text = status,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (health.granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onOpenPrivacyLog) {
                    Text("View privacy log")
                }
                OutlinedButton(onClick = { confirmDelete = true }) {
                    Text("Delete all data", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete all local data?") },
            text = { Text("Clears all alert logs, held items, usage sessions, stats, and preferences on this phone. There is no server copy.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDeleteAll()
                }) { Text("Delete all", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun PrivacyLogScreen(
    state: HomeUiState,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        item {
            Column(modifier = Modifier.padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                    Text("Privacy log", style = MaterialTheme.typography.headlineSmall)
                }
                Text(
                    text = PrivacyLogFormatter.networkAuditDetail(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
        if (state.privacyLog.isEmpty()) {
            item {
                FlatSectionCard {
                    Text(
                        text = "No actions logged yet. Held alerts, muted alerts, and auto cleanups appear here in plain text.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            itemsIndexed(state.privacyLog, key = { _, entry -> entry.id }) { index, entry ->
                val safeLine = io.github.abhisekparichha.canm.core.model.NotificationTextSanitizer
                    .sanitizeSingleLine(PrivacyLogFormatter.formatLine(entry), 300)
                    .orEmpty()
                GroupedListItem(index = index, count = state.privacyLog.size) {
                    Text(
                        text = safeLine,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 4
                    )
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(
    state: HomeUiState,
    onThemeSelected: (ThemePreference) -> Unit,
    onToggleDigestEnabled: (Boolean) -> Unit,
    onToggleStoreHeldText: (Boolean) -> Unit,
    onToggleWeeklyInsight: (Boolean) -> Unit,
    onOpenWhatCanSee: () -> Unit,
    onOpenPrivacyLog: () -> Unit,
    onOpenFirstLaunch: () -> Unit,
    onFixPermission: (PermissionKind) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val digestTimesLabel = remember(state.globalState.digestTimesMinutes) {
        io.github.abhisekparichha.canm.core.model.DigestSummaryFormatter.formatTimesLabel(
            state.globalState.digestTimesMinutes
        )
    }
    val canPostNotifs = state.permissionHealth
        .firstOrNull { it.kind == PermissionKind.POST_NOTIFICATIONS }
        ?.granted != false

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Settings", style = MaterialTheme.typography.headlineSmall)
        }
        item {
            FlatSectionCard {
                Text("Theme", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(10.dp))
                val themes = listOf(
                    ThemePreference.SYSTEM to "System",
                    ThemePreference.LIGHT to "Light",
                    ThemePreference.DARK to "Dark",
                    ThemePreference.BLACK to "Black"
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    themes.forEachIndexed { idx, (pref, label) ->
                        SegmentedButton(
                            selected = state.globalState.themePreference == pref,
                            onClick = { onThemeSelected(pref) },
                            shape = SegmentedButtonDefaults.itemShape(idx, themes.size),
                            label = { Text(label, style = MaterialTheme.typography.labelMedium) }
                        )
                    }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SectionLabel("Digest & privacy")
                GroupedListItem(index = 0, count = 2) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("Calm digest (2×/day)", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Replace constant buzzing with two quiet check-ins at $digestTimesLabel.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.globalState.digestEnabled,
                            onCheckedChange = onToggleDigestEnabled
                        )
                    }
                    if (state.globalState.digestEnabled && !canPostNotifs) {
                        Spacer(modifier = Modifier.height(6.dp))
                        TextButton(onClick = { onFixPermission(PermissionKind.POST_NOTIFICATIONS) }) {
                            Text("Allow notifications to receive digests")
                        }
                    }
                }
                GroupedListItem(index = 1, count = 2) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("Save held message text", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Off by default. Deleted once read or after 7 days.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.globalState.storeHeldText,
                            onCheckedChange = onToggleStoreHeldText
                        )
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onOpenWhatCanSee) { Text("What this app can see") }
                OutlinedButton(onClick = onOpenPrivacyLog) { Text("Privacy log") }
            }
        }
        item {
            FlatSectionCard {
                Text("About", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(6.dp))
                KeyValueRow("Version", BuildConfig.VERSION_NAME)
                PlainDivider()
                KeyValueRow("License", "GPL-3.0")
                PlainDivider()
                KeyValueRow("Internet access", "None")
                PlainDivider()
                KeyValueRow("Package", context.packageName)
                Spacer(modifier = Modifier.height(4.dp))
                TextButton(onClick = onOpenFirstLaunch) {
                    Text("View how filtering works")
                }
            }
        }
    }
}
