package io.github.abhisekparichha.canm.feature.notifications

import android.content.Context
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.abhisekparichha.canm.core.data.db.CanmDatabase
import io.github.abhisekparichha.canm.core.data.prefs.SettingsRepository
import io.github.abhisekparichha.canm.core.designsystem.FlatProgressBar
import io.github.abhisekparichha.canm.core.designsystem.FlatSectionCard
import io.github.abhisekparichha.canm.core.designsystem.GroupedListItem
import io.github.abhisekparichha.canm.core.designsystem.MetricStat
import io.github.abhisekparichha.canm.core.designsystem.PlainDivider
import io.github.abhisekparichha.canm.core.designsystem.RuleModeControl
import io.github.abhisekparichha.canm.core.designsystem.SectionLabel
import io.github.abhisekparichha.canm.core.model.AppNoiseStats
import io.github.abhisekparichha.canm.core.model.HeldNotification
import io.github.abhisekparichha.canm.core.model.NoisyOverride
import io.github.abhisekparichha.canm.core.model.RuleMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject

data class HeldAppGroup(
    val packageName: String,
    val label: String,
    val items: List<HeldNotification>
) {
    val latestMillis: Long get() = items.maxOfOrNull { it.postedAtMillis } ?: 0L
}

data class NoisyUiState(
    val noisyApps: List<Pair<String, AppNoiseStats>> = emptyList(),
    val protectedApps: List<Pair<String, AppNoiseStats>> = emptyList(),
    val heldGroups: List<HeldAppGroup> = emptyList(),
    val appModes: Map<String, RuleMode> = emptyMap(),
    val totalHeld: Int = 0,
    val storeHeldText: Boolean = false,
    val noisyMode: RuleMode = RuleMode.INHERIT
)

@HiltViewModel
class NoisyViewModel @Inject constructor(
    private val database: CanmDatabase,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    val uiState: StateFlow<NoisyUiState> = combine(
        database.appDao().observeAll(),
        database.noiseStatsDao().observeNoisy(),
        database.noiseStatsDao().observeProtected(),
        database.heldNotificationDao().observeSince(System.currentTimeMillis() - 7 * DAY_MILLIS),
        settingsRepository.globalState
    ) { apps, noisy, protectedList, held, global ->
        val labels = apps.associate { it.packageName to it.label }
        val modes = apps.associate { it.packageName to it.toDomain().notifMode }
        val domainHeld = held.map { it.toDomain() }
        val grouped = domainHeld
            .groupBy { it.packageName }
            .map { (pkg, items) ->
                HeldAppGroup(
                    packageName = pkg,
                    label = labels[pkg] ?: pkg,
                    items = items.sortedByDescending { it.postedAtMillis }
                )
            }
            .sortedByDescending { it.latestMillis }

        NoisyUiState(
            noisyApps = noisy.map { (labels[it.packageName] ?: it.packageName) to it.toDomain() },
            protectedApps = protectedList.map { (labels[it.packageName] ?: it.packageName) to it.toDomain() },
            heldGroups = grouped,
            appModes = modes,
            totalHeld = domainHeld.size,
            storeHeldText = global.storeHeldText,
            noisyMode = global.noisyMode
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NoisyUiState())

    fun keepNotNoisy(packageName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            database.appDao().setNoisyOverride(packageName, NoisyOverride.NEVER.name)
        }
    }

    fun applyNoisyAction(mode: RuleMode) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.setNoisyMode(mode)
        }
    }

    fun setAppRule(packageName: String, mode: RuleMode) {
        viewModelScope.launch(Dispatchers.IO) {
            database.appDao().updateMode(packageName, mode.name)
        }
    }

    fun setStoreHeldText(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.setStoreHeldText(enabled)
        }
    }

    fun launchSourceApp(context: Context, packageName: String) {
        markHeldItemsRead(packageName)
        runCatching {
            val intent = context.packageManager.getLaunchIntentForPackage(packageName)
            if (intent != null) context.startActivity(intent)
        }
    }

    fun markHeldItemsRead(packageName: String) {
        val idsToPurge = uiState.value.heldGroups
            .firstOrNull { it.packageName == packageName }
            ?.items
            ?.filter { it.title != null || it.text != null }
            ?.map { it.id }
            .orEmpty()
        if (idsToPurge.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            idsToPurge.forEach { id ->
                database.heldNotificationDao().purgeTextAndMarkReleased(id)
            }
        }
    }

    private companion object {
        const val DAY_MILLIS = 24 * 60 * 60 * 1000L
    }
}

/**
 * Noisy Apps screen (UX.md J4 & J5):
 * Real 7-day figures + clean proportional bar visual (Tide Guide ADA 2026 inspired).
 * NEVER displays an invented /100 score.
 */
@Composable
fun NoisyAppsScreen(
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: NoisyViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var lastRuleUpdate by remember { mutableStateOf<String?>(null) }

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
                    Text("Loudest apps", style = MaterialTheme.typography.headlineSmall)
                }
                Text(
                    text = "Apps that send frequent alerts you rarely open. Messaging, calling, and banking apps are always excluded.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                lastRuleUpdate?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }
        }

        if (state.noisyApps.isEmpty()) {
            item {
                FlatSectionCard {
                    Text(
                        text = "No noisy apps flagged yet.",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Needs at least 3 days of alert counts before suggesting any app. Apps you rescue stay excluded permanently.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            item {
                Column(modifier = Modifier.padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val activeLabel = when (state.noisyMode) {
                        RuleMode.BLOCK -> "Current group rule: Muted"
                        RuleMode.DIGEST -> "Current group rule: Digest"
                        else -> "Current group rule: Allowed until you choose"
                    }
                    Text(
                        text = activeLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (state.noisyMode == RuleMode.INHERIT || state.noisyMode == RuleMode.ALLOW) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (state.noisyMode == RuleMode.BLOCK) {
                            Button(onClick = { viewModel.applyNoisyAction(RuleMode.BLOCK) }) {
                                Text("Muted (${state.noisyApps.size})")
                            }
                        } else {
                            OutlinedButton(onClick = { viewModel.applyNoisyAction(RuleMode.BLOCK) }) {
                                Text("Mute all ${state.noisyApps.size}")
                            }
                        }
                        if (state.noisyMode == RuleMode.DIGEST) {
                            Button(onClick = { viewModel.applyNoisyAction(RuleMode.DIGEST) }) {
                                Text("Digest active")
                            }
                        } else {
                            OutlinedButton(onClick = { viewModel.applyNoisyAction(RuleMode.DIGEST) }) {
                                Text("Digest all")
                            }
                        }
                    }
                    if (state.noisyMode == RuleMode.BLOCK || state.noisyMode == RuleMode.DIGEST) {
                        TextButton(onClick = { viewModel.applyNoisyAction(RuleMode.INHERIT) }) {
                            Text("Reset group rule to Allow")
                        }
                    }
                }
            }
            itemsIndexed(state.noisyApps, key = { _, pair -> pair.second.packageName }) { index, (label, stats) ->
                val promoPct = (stats.promoShare * 100).toInt()
                val currentMode = state.appModes[stats.packageName] ?: RuleMode.INHERIT
                GroupedListItem(index = index, count = state.noisyApps.size) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(label, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${"%.0f".format(stats.perDay)}/day",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Opened ${(stats.openRate * 100).toInt()}% · $promoPct% promotional · ${(stats.offHoursShare * 100).toInt()}% after 22:00",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FlatProgressBar(
                        fraction = stats.promoShare.toFloat(),
                        barColor = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    RuleModeControl(
                        label = label,
                        mode = currentMode,
                        inheritedMode = state.noisyMode,
                        onModeSelected = { mode ->
                            viewModel.setAppRule(stats.packageName, mode)
                            val modeLabel = when (mode) {
                                RuleMode.BLOCK -> "Mute"
                                RuleMode.DIGEST -> "Digest"
                                else -> "Allow"
                            }
                            lastRuleUpdate = "$label set to $modeLabel"
                        }
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "$promoPct% promotional alerts",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(onClick = { viewModel.keepNotNoisy(stats.packageName) }) {
                            Text("Keep, not noisy")
                        }
                    }
                }
            }
        }

        if (state.protectedApps.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(10.dp))
                SectionLabel("Never flagged as noisy")
                FlatSectionCard {
                    state.protectedApps.forEachIndexed { idx, (label, stats) ->
                        Text(
                            text = "$label · ${"%.0f".format(stats.perDay)}/day · ${stats.protectionReason ?: "Protected"}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                        if (idx < state.protectedApps.lastIndex) PlainDivider()
                    }
                }
            }
        }
    }
}

/**
 * Grouped held notifications inbox (UX.md J6):
 * - Summary header with tabular totals and honest trade-off note
 * - Grouped by app with expandable timestamps/text (animateContentSize)
 * - Direct "Open app" action launching the source app
 */
@Composable
fun HeldInboxScreen(
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: NoisyViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val timeFormatter = remember { DateTimeFormatter.ofPattern("HH:mm") }
    var expandedPkg by remember { mutableStateOf<String?>(null) }
    var lastRuleUpdate by remember { mutableStateOf<String?>(null) }
    val readPackages = remember { mutableSetOf<String>() }

    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose {
            readPackages.forEach { pkg -> viewModel.markHeldItemsRead(pkg) }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        item {
            Column(modifier = Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                    Text("Silenced", style = MaterialTheme.typography.headlineSmall)
                }
                lastRuleUpdate?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
                FlatSectionCard {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        MetricStat("${state.totalHeld}", "Silenced (7 days)")
                        MetricStat("${state.heldGroups.size}", "Apps")
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (state.storeHeldText) {
                            "On: Read silenced messages here. Auto-deletes once read or in 7 days."
                        } else {
                            "Off: Max privacy — saves app & time only, never message text."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(onClick = { viewModel.setStoreHeldText(!state.storeHeldText) }) {
                        Text(if (state.storeHeldText) "Stop saving text" else "Preview silenced messages")
                    }
                }
            }
        }

        if (state.heldGroups.isEmpty()) {
            item {
                FlatSectionCard {
                    Text(
                        text = "No alerts silenced right now.",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Alerts filtered by Digest or Mute appear here grouped by app. Calls, alarms, and OTPs always bypass this inbox.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            item { SectionLabel("Grouped by app") }
            itemsIndexed(state.heldGroups, key = { _, g -> g.packageName }) { index, group ->
                val isExpanded = expandedPkg == group.packageName
                val latestTime = Instant.ofEpochMilli(group.latestMillis)
                    .atZone(ZoneId.systemDefault())
                    .format(timeFormatter)
                val safeLabel = io.github.abhisekparichha.canm.core.model.NotificationTextSanitizer
                    .sanitizeLabel(group.label, group.packageName)
                val currentMode = state.appModes[group.packageName] ?: RuleMode.INHERIT

                GroupedListItem(
                    index = index,
                    count = state.heldGroups.size,
                    modifier = Modifier
                        .animateContentSize()
                        .clickable {
                            val previous = expandedPkg
                            if (isExpanded) {
                                expandedPkg = null
                                viewModel.markHeldItemsRead(group.packageName)
                                readPackages.remove(group.packageName)
                            } else {
                                if (previous != null) {
                                    viewModel.markHeldItemsRead(previous)
                                    readPackages.remove(previous)
                                }
                                expandedPkg = group.packageName
                                readPackages.add(group.packageName)
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(safeLabel, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                            Text(
                                text = "${group.items.size} silenced · latest $latestTime · tap for details",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = { viewModel.launchSourceApp(context, group.packageName) }) {
                            Text("Open app")
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    RuleModeControl(
                        label = safeLabel,
                        mode = currentMode,
                        onModeSelected = { mode ->
                            viewModel.setAppRule(group.packageName, mode)
                            val modeLabel = when (mode) {
                                RuleMode.BLOCK -> "Mute"
                                RuleMode.DIGEST -> "Digest"
                                else -> "Allow"
                            }
                            lastRuleUpdate = "$safeLabel set to $modeLabel"
                        }
                    )
                    if (isExpanded) {
                        Spacer(modifier = Modifier.height(6.dp))
                        PlainDivider()
                        group.items.take(10).forEach { held ->
                            val t = Instant.ofEpochMilli(held.postedAtMillis)
                                .atZone(ZoneId.systemDefault())
                                .format(timeFormatter)
                            val safeTitle = io.github.abhisekparichha.canm.core.model.NotificationTextSanitizer
                                .sanitizeSingleLine(held.title)
                            val safeText = io.github.abhisekparichha.canm.core.model.NotificationTextSanitizer
                                .sanitizeText(held.text)
                            val body = if (safeTitle != null || safeText != null) {
                                listOfNotNull(safeTitle, safeText).joinToString(" — ")
                            } else {
                                "App name & time only — text not saved"
                            }
                            Text(
                                text = "$t · $body",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 6,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
