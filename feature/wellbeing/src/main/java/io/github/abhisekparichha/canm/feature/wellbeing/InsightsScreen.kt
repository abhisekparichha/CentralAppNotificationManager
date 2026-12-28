package io.github.abhisekparichha.canm.feature.wellbeing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.abhisekparichha.canm.core.data.db.CanmDatabase
import io.github.abhisekparichha.canm.core.designsystem.FlatSectionCard
import io.github.abhisekparichha.canm.core.designsystem.MetricStat
import io.github.abhisekparichha.canm.core.platform.PermissionStatusProvider
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

data class InsightsUiState(
    val usageAccessGranted: Boolean = false,
    val totalMinutesToday: Long = 0L,
    val notificationsToday: Int = 0,
    val gapCount: Int = 0
)

@HiltViewModel
class InsightsViewModel @Inject constructor(
    database: CanmDatabase,
    private val permissionStatusProvider: PermissionStatusProvider
) : ViewModel() {

    private val startOfTodayMillis: Long = Instant.now()
        .atZone(ZoneId.systemDefault())
        .toLocalDate()
        .atStartOfDay(ZoneId.systemDefault())
        .toInstant()
        .toEpochMilli()

    val uiState: StateFlow<InsightsUiState> = combine(
        database.usageSessionDao().observeSince(startOfTodayMillis),
        database.notificationEventDao().observeCountSince(startOfTodayMillis),
        database.trackingGapDao().observeRecent()
    ) { sessions, notifCount, gaps ->
        val totalMin = sessions.sumOf { (it.endMillis - it.startMillis).coerceAtLeast(0L) } / 60_000L
        InsightsUiState(
            usageAccessGranted = permissionStatusProvider.isUsageAccessGranted(),
            totalMinutesToday = totalMin,
            notificationsToday = notifCount,
            gapCount = gaps.size
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InsightsUiState())
}

/**
 * Insights tab upgraded with Tide Guide (ADA 2026) tabular numeral hierarchy
 * and explicit partial-data honesty.
 */
@Composable
fun InsightsScreen(
    onOpenWhatCanSee: () -> Unit = {},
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
                    text = "Real counts from this phone — see how push alerts compare with screen time. No invented scores.",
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
                        text = "Turn on Usage access if you want to compare incoming alerts against time spent in apps. Notification filtering works without it.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    androidx.compose.material3.OutlinedButton(onClick = onOpenWhatCanSee) {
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
                    horizontalArrangement = Arrangement.spacedBy(24.dp)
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
                }
            }
        }
    }
}
