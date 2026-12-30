package io.github.abhisekparichha.canm.feature.wellbeing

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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.abhisekparichha.canm.core.data.db.CanmDatabase
import io.github.abhisekparichha.canm.core.designsystem.FlatProgressBar
import io.github.abhisekparichha.canm.core.designsystem.FlatSectionCard
import io.github.abhisekparichha.canm.core.designsystem.GroupedListItem
import io.github.abhisekparichha.canm.core.designsystem.MetricStat
import io.github.abhisekparichha.canm.core.designsystem.R
import io.github.abhisekparichha.canm.core.designsystem.SectionLabel
import io.github.abhisekparichha.canm.core.model.RuleMode
import io.github.abhisekparichha.canm.core.platform.PermissionStatusProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight

data class TopInterrupter(
    val packageName: String,
    val label: String,
    val countToday: Int,
    val currentMode: RuleMode
)

data class InsightsUiState(
    val usageAccessGranted: Boolean = false,
    val totalMinutesToday: Long = 0L,
    val notificationsToday: Int = 0,
    val heldToday: Int = 0,
    val afterHoursToday: Int = 0,
    val noisyCount: Int = 0,
    val topInterrupters: List<TopInterrupter> = emptyList(),
    val gapCount: Int = 0
)

@HiltViewModel
class InsightsViewModel @Inject constructor(
    private val database: CanmDatabase,
    private val permissionStatusProvider: PermissionStatusProvider
) : ViewModel() {

    private val zone: ZoneId = ZoneId.systemDefault()
    private val today = Instant.now().atZone(zone).toLocalDate()
    private val startOfTodayMillis: Long = today.atStartOfDay(zone).toInstant().toEpochMilli()
    private val todayEpochDay: Long = today.toEpochDay()

    val uiState: StateFlow<InsightsUiState> = combine(
        database.usageSessionDao().observeSince(startOfTodayMillis),
        database.notificationEventDao().observeCountSince(startOfTodayMillis),
        database.heldNotificationDao().observeCountSince(startOfTodayMillis),
        database.dailyStatDao().observeSince(todayEpochDay),
        database.appDao().observeAll(),
        database.trackingGapDao().observeRecent(),
        database.noiseStatsDao().observeNoisy()
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val sessions = values[0] as List<io.github.abhisekparichha.canm.core.data.db.UsageSessionEntity>
        val notifCount = values[1] as Int
        val heldCount = values[2] as Int
        @Suppress("UNCHECKED_CAST")
        val dailyStats = values[3] as List<io.github.abhisekparichha.canm.core.data.db.NotificationDailyStatEntity>
        @Suppress("UNCHECKED_CAST")
        val apps = values[4] as List<io.github.abhisekparichha.canm.core.data.db.AppEntity>
        @Suppress("UNCHECKED_CAST")
        val gaps = values[5] as List<Any>
        @Suppress("UNCHECKED_CAST")
        val noisy = values[6] as List<Any>

        val totalMin = sessions.sumOf { (it.endMillis - it.startMillis).coerceAtLeast(0L) } / 60_000L
        val appByPkg = apps.associateBy { it.packageName }
        val top = dailyStats
            .filter { it.epochDay == todayEpochDay && it.postedCount > 0 }
            .sortedByDescending { it.postedCount }
            .take(3)
            .map { stat ->
                val app = appByPkg[stat.packageName]
                TopInterrupter(
                    packageName = stat.packageName,
                    label = app?.label ?: stat.packageName,
                    countToday = stat.postedCount,
                    currentMode = app?.let { runCatching { RuleMode.valueOf(it.notifMode) }.getOrNull() } ?: RuleMode.INHERIT
                )
            }
        val afterHours = runCatching {
            database.notificationEventDao().getSince(startOfTodayMillis).count { it.offHours }
        }.getOrDefault(0)

        InsightsUiState(
            usageAccessGranted = permissionStatusProvider.isUsageAccessGranted(),
            totalMinutesToday = totalMin,
            notificationsToday = notifCount,
            heldToday = heldCount,
            afterHoursToday = afterHours,
            noisyCount = noisy.size,
            topInterrupters = top,
            gapCount = gaps.size
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InsightsUiState())

    fun setAppMode(packageName: String, mode: RuleMode) {
        viewModelScope.launch(Dispatchers.IO) {
            database.appDao().updateMode(packageName, mode.name)
        }
    }
}

/**
 * Insights tab acting as a calm "receipt of value" with real daily counts,
 * Top interrupters with 1-tap Digest/Mute actions, Loudest apps review, and After-hours count.
 */
@Composable
fun InsightsScreen(
    onOpenWhatCanSee: () -> Unit = {},
    onOpenNoisy: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: InsightsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Insights", style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = "No fake scores. Just what interrupted you — and what didn't.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (state.gapCount > 0) {
            item {
                FlatSectionCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
                    Text(
                        text = "Partial data: filtering was paused ${state.gapCount} time(s). Counts below may be lower than actual.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }

        if (!state.usageAccessGranted) {
            item {
                FlatSectionCard {
                    Text("Screen time is optional", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Turn on Usage access if you want to compare incoming alerts against screen time. Filtering works without it.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(onClick = onOpenWhatCanSee) {
                        Text("Review permissions")
                    }
                }
            }
        }

        item {
            FlatSectionCard {
                Text("Today", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    MetricStat(
                        value = if (state.usageAccessGranted) "${state.totalMinutesToday}m" else "—",
                        label = "Screen time",
                        modifier = Modifier.weight(1f)
                    )
                    MetricStat(
                        value = "${state.notificationsToday}",
                        label = "Alerts received",
                        modifier = Modifier.weight(1f)
                    )
                    MetricStat(
                        value = "${state.heldToday}",
                        label = "Silenced",
                        valueColor = if (state.heldToday > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            val fraction = if (state.notificationsToday > 0) {
                state.heldToday.toFloat() / state.notificationsToday.toFloat()
            } else {
                0f
            }
            FlatSectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_zen_lotus_shield),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Held before buzzing", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(modifier = Modifier.height(10.dp))
                FlatProgressBar(fraction = fraction, barColor = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "${state.notificationsToday} received · ${state.heldToday} held today",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (state.topInterrupters.isNotEmpty()) {
            item {
                val maxCount = state.topInterrupters.maxOf { it.countToday }.coerceAtLeast(1)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SectionLabel("Top interrupters today")
                    state.topInterrupters.forEachIndexed { idx, app ->
                        GroupedListItem(index = idx, count = state.topInterrupters.size) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                    Text(app.label, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                    Text(
                                        text = "${app.countToday} alerts today",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    FlatProgressBar(
                                        fraction = app.countToday.toFloat() / maxCount.toFloat(),
                                        barColor = MaterialTheme.colorScheme.primary
                                    )
                                }
                                val targetMode = if (app.currentMode == RuleMode.DIGEST) RuleMode.BLOCK else RuleMode.DIGEST
                                OutlinedButton(onClick = { viewModel.setAppMode(app.packageName, targetMode) }) {
                                    Text(if (targetMode == RuleMode.DIGEST) "Digest" else "Mute")
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SectionLabel("Loudest apps")
                GroupedListItem(
                    index = 0,
                    count = 1,
                    modifier = Modifier.clickable(onClick = onOpenNoisy)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_zen_ripple),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = if (state.noisyCount == 0) {
                                        "Loudest apps · Listening"
                                    } else {
                                        "Loudest apps (${state.noisyCount})"
                                    },
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "Spots apps you ignore — mute or digest in 1 tap.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Icon(
                            Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                            contentDescription = "Open loudest apps",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item {
            FlatSectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("After-hours alerts (22:00–07:00)", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Late-night pings you can quiet with Focus pause.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "${state.afterHoursToday}",
                        style = MaterialTheme.typography.displaySmall,
                        color = if (state.afterHoursToday > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}
