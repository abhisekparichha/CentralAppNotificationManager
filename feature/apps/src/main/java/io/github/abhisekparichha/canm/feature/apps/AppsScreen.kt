package io.github.abhisekparichha.canm.feature.apps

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.abhisekparichha.canm.core.data.db.AppDao
import io.github.abhisekparichha.canm.core.data.db.AppEntity
import io.github.abhisekparichha.canm.core.data.db.CanmDatabase
import io.github.abhisekparichha.canm.core.designsystem.CategoryDot
import io.github.abhisekparichha.canm.core.designsystem.FlatSectionCard
import io.github.abhisekparichha.canm.core.designsystem.GroupedListItem
import io.github.abhisekparichha.canm.core.designsystem.RuleModeControl
import io.github.abhisekparichha.canm.core.designsystem.SectionLabel
import io.github.abhisekparichha.canm.core.model.AppCategory
import io.github.abhisekparichha.canm.core.model.AppEntry
import io.github.abhisekparichha.canm.core.model.CategorySource
import io.github.abhisekparichha.canm.core.model.DefaultCategories
import io.github.abhisekparichha.canm.core.model.RuleMode
import io.github.abhisekparichha.canm.core.platform.AppInventoryProvider
import io.github.abhisekparichha.canm.core.platform.ZenRuleController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AppsUiState(
    val categories: List<AppCategory> = emptyList(),
    val apps: List<AppEntry> = emptyList(),
    val countsByCategory: Map<String, Int> = emptyMap(),
    val topAppsByCategory: Map<String, List<String>> = emptyMap()
)

@HiltViewModel
class AppsViewModel @Inject constructor(
    private val database: CanmDatabase,
    private val inventoryProvider: AppInventoryProvider,
    private val zenRuleController: ZenRuleController
) : ViewModel() {

    private val appDao: AppDao = database.appDao()
    private val weekAgoMillis: Long = System.currentTimeMillis() - 7L * 24L * 60L * 60L * 1000L
    private val weekAgoEpochDay: Long = java.time.Instant.now()
        .atZone(java.time.ZoneId.systemDefault())
        .toLocalDate()
        .minusDays(7)
        .toEpochDay()

    val uiState: StateFlow<AppsUiState> = combine(
        database.categoryDao().observeAll(),
        appDao.observeAll(),
        database.usageSessionDao().observeSince(weekAgoMillis),
        database.dailyStatDao().observeSince(weekAgoEpochDay)
    ) { cats, apps, sessions, dailyStats ->
        val domainApps = apps.map { it.toDomain() }
        val counts = domainApps.groupingBy { it.categoryId }.eachCount()

        val usageByPkg = HashMap<String, Long>()
        for (s in sessions) {
            usageByPkg[s.packageName] = (usageByPkg[s.packageName] ?: 0L) +
                (s.endMillis - s.startMillis).coerceAtLeast(0L)
        }
        val alertsByPkg = HashMap<String, Int>()
        for (stat in dailyStats) {
            alertsByPkg[stat.packageName] = (alertsByPkg[stat.packageName] ?: 0) + stat.postedCount
        }
        val topByCat = domainApps
            .groupBy { it.categoryId }
            .mapValues { (_, catApps) ->
                catApps.sortedWith(
                    compareByDescending<AppEntry> { usageByPkg[it.packageName] ?: 0L }
                        .thenByDescending { alertsByPkg[it.packageName] ?: 0 }
                        .thenBy { it.label.lowercase() }
                ).take(3).map { it.label }
            }

        val domainCats = cats.map { it.toDomain() }
            .ifEmpty { DefaultCategories.all }
            .filterNot { it.isSmart }
            .filter { it.id != DefaultCategories.OTHER || (counts[it.id] ?: 0) > 0 }
        AppsUiState(
            categories = domainCats,
            apps = domainApps,
            countsByCategory = counts,
            topAppsByCategory = topByCat
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppsUiState())

    init {
        refreshInventory(minIntervalMillis = 0L)
    }

    fun refreshInventory(minIntervalMillis: Long = 10_000L) {
        viewModelScope.launch(Dispatchers.IO) {
            inventoryProvider.syncIntoDatabase(database, minIntervalMillis = minIntervalMillis)
        }
    }

    fun setCategoryRule(categoryId: String, mode: RuleMode) {
        viewModelScope.launch(Dispatchers.IO) {
            database.categoryDao().updateMode(categoryId, mode.name)
        }
    }

    fun setAppRule(packageName: String, mode: RuleMode) {
        viewModelScope.launch(Dispatchers.IO) {
            appDao.updateMode(packageName, mode.name)
        }
    }

    fun applyCalmDefaults() {
        viewModelScope.launch(Dispatchers.IO) {
            val catDao = database.categoryDao()
            catDao.updateMode(DefaultCategories.EMAIL_WORK, RuleMode.DIGEST.name)
            catDao.updateMode(DefaultCategories.SOCIAL_MEDIA, RuleMode.DIGEST.name)
            catDao.updateMode(DefaultCategories.SHOPPING_ORDERS, RuleMode.BLOCK.name)
            catDao.updateMode(DefaultCategories.GAMES, RuleMode.BLOCK.name)
        }
    }

    fun openSystemNotificationSettings(packageName: String) {
        zenRuleController.openAppNotificationSettings(packageName)
    }
}

/**
 * Apps tab with 1-tap calm setup preset, active-first category ordering,
 * collapsible empty buckets, and serene Zen 3-state RuleModeControl.
 */
@Composable
fun AppsScreen(
    modifier: Modifier = Modifier,
    viewModel: AppsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                viewModel.refreshInventory(minIntervalMillis = 10_000L)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var query by remember { mutableStateOf("") }
    var selectedCategoryId by remember { mutableStateOf<String?>(null) }
    var showEmptyCategories by remember { mutableStateOf(false) }

    val categoriesById = remember(state.categories) {
        state.categories.associateBy { it.id }
    }
    val selectedCategory = remember(categoriesById, selectedCategoryId) {
        selectedCategoryId?.let { categoriesById[it] }
    }

    if (selectedCategory != null) {
        val catApps = remember(state.apps, selectedCategory.id) {
            state.apps.filter { it.categoryId == selectedCategory.id }
        }
        val effectiveCatMode = effectiveCategoryRule(selectedCategory.notifMode)
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            item {
                Column(modifier = Modifier.padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { selectedCategoryId = null }) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back to categories")
                        }
                        CategoryDot(colorHex = selectedCategory.colorHex)
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(selectedCategory.name, style = MaterialTheme.typography.titleLarge)
                            val ruleText = if (selectedCategory.isProtected) {
                                "Always allowed"
                            } else {
                                "Category rule: ${ruleModeLabel(effectiveCatMode)}"
                            }
                            Text(
                                text = "${catApps.size} apps · $ruleText",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (!selectedCategory.isProtected) {
                        Text(
                            text = "Following category rule. Tap Digest or Mute to customize just this app.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                }
            }
            if (catApps.isEmpty()) {
                item {
                    FlatSectionCard {
                        Text(
                            text = "No apps classified in this category yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                itemsIndexed(catApps, key = { _, app -> app.packageName }) { index, app ->
                    GroupedListItem(index = index, count = catApps.size) {
                        AppRuleRow(
                            app = app,
                            category = selectedCategory,
                            onModeSelected = { mode -> viewModel.setAppRule(app.packageName, mode) },
                            onResetToCategory = { viewModel.setAppRule(app.packageName, RuleMode.INHERIT) },
                            onOpenSystemSettings = { viewModel.openSystemNotificationSettings(app.packageName) }
                        )
                    }
                }
            }
        }
        return
    }

    val filteredApps = remember(state.apps, query) {
        if (query.isBlank()) {
            emptyList()
        } else {
            state.apps.filter {
                it.label.contains(query, ignoreCase = true) ||
                    it.packageName.contains(query, ignoreCase = true)
            }
        }
    }
    val activeCategories = remember(state.categories, state.countsByCategory) {
        state.categories.filter { (state.countsByCategory[it.id] ?: 0) > 0 }
    }
    val emptyCategories = remember(state.categories, state.countsByCategory) {
        state.categories.filter { (state.countsByCategory[it.id] ?: 0) == 0 }
    }
    val displayedCategories = if (activeCategories.isEmpty()) state.categories else activeCategories

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        item {
            Column(modifier = Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Apps", style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = "Set a rule once. Keep what matters, batch the rest.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    placeholder = { Text("Search apps") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) }
                )
            }
        }

        if (query.isNotBlank()) {
            if (filteredApps.isEmpty()) {
                item {
                    FlatSectionCard {
                        Text(
                            text = "No installed apps match \"$query\".",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                itemsIndexed(filteredApps, key = { _, app -> app.packageName }) { index, app ->
                    GroupedListItem(index = index, count = filteredApps.size) {
                        AppRuleRow(
                            app = app,
                            category = categoriesById[app.categoryId],
                            onModeSelected = { mode -> viewModel.setAppRule(app.packageName, mode) },
                            onResetToCategory = { viewModel.setAppRule(app.packageName, RuleMode.INHERIT) },
                            onOpenSystemSettings = { viewModel.openSystemNotificationSettings(app.packageName) }
                        )
                    }
                }
            }
        } else {
            item {
                FlatSectionCard(
                    modifier = Modifier.padding(bottom = 10.dp),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Text("Recommended calm setup", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "1 tap: Digest Email & Social · Mute Shopping & Games · Keep Calls, OTPs & Banks instant.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    androidx.compose.material3.Button(onClick = viewModel::applyCalmDefaults) {
                        Text("Apply calm defaults")
                    }
                }
            }
            item {
                SectionLabel(if (activeCategories.isNotEmpty()) "Active categories" else "Categories")
            }
            itemsIndexed(displayedCategories, key = { _, c -> c.id }) { index, category ->
                CategoryRuleCard(
                    index = index,
                    count = displayedCategories.size,
                    category = category,
                    appCount = state.countsByCategory[category.id] ?: 0,
                    topAppNames = state.topAppsByCategory[category.id].orEmpty(),
                    onOpen = { selectedCategoryId = category.id },
                    onModeSelected = { mode -> viewModel.setCategoryRule(category.id, mode) }
                )
            }
            if (activeCategories.isNotEmpty() && emptyCategories.isNotEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(8.dp))
                    FlatSectionCard(
                        modifier = Modifier.clickable { showEmptyCategories = !showEmptyCategories }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "More categories (${emptyCategories.size} empty)",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = if (showEmptyCategories) "Hide" else "Show",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
                if (showEmptyCategories) {
                    itemsIndexed(emptyCategories, key = { _, c -> c.id }) { index, category ->
                        CategoryRuleCard(
                            index = index,
                            count = emptyCategories.size,
                            category = category,
                            appCount = 0,
                            topAppNames = emptyList(),
                            onOpen = { selectedCategoryId = category.id },
                            onModeSelected = { mode -> viewModel.setCategoryRule(category.id, mode) }
                        )
                    }
                }
            }
            if (state.apps.isEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Installed apps will appear here once scanned on an Android device.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryRuleCard(
    index: Int,
    count: Int,
    category: AppCategory,
    appCount: Int,
    topAppNames: List<String>,
    onOpen: () -> Unit,
    onModeSelected: (RuleMode) -> Unit
) {
    GroupedListItem(index = index, count = count) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpen)
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CategoryDot(colorHex = category.colorHex)
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(category.name, style = MaterialTheme.typography.titleMedium)
                val subtitle = if (category.isProtected) {
                    val protectedCopy = if (category.id == DefaultCategories.MONEY_SECURITY) {
                        "Always breaks through — bank alerts, UPI & OTPs."
                    } else {
                        "Always breaks through — calls, SMS, WhatsApp & chats."
                    }
                    "$appCount apps · $protectedCopy"
                } else {
                    "$appCount apps · ${ruleModeLabel(effectiveCategoryRule(category.notifMode))}"
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (topAppNames.isNotEmpty()) {
                    Text(
                        text = "Top: ${topAppNames.joinToString(", ")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                        maxLines = 1
                    )
                }
            }
            Icon(
                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = "Open ${category.name}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (!category.isProtected) {
            Spacer(modifier = Modifier.height(10.dp))
            RuleModeControl(
                label = category.name,
                mode = category.notifMode,
                inheritedMode = RuleMode.ALLOW,
                onModeSelected = onModeSelected
            )
        }
    }
}

@Composable
private fun AppRuleRow(
    app: AppEntry,
    category: AppCategory?,
    onModeSelected: (RuleMode) -> Unit,
    onResetToCategory: () -> Unit,
    onOpenSystemSettings: () -> Unit
) {
    val isProtected = category?.isProtected == true
    val inheritedMode = effectiveCategoryRule(category?.notifMode ?: RuleMode.INHERIT)
    val isOverridden = app.notifMode != RuleMode.INHERIT

    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(app.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text(
                text = if (isProtected) {
                    "Protected"
                } else if (isOverridden) {
                    "Custom rule"
                } else {
                    "From category: ${ruleModeLabel(inheritedMode)}"
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (isOverridden) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val sourceHint = if (app.source == CategorySource.FALLBACK) {
            "Category guess — tap category to review"
        } else {
            category?.name ?: app.packageName
        }
        Text(
            text = sourceHint,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(8.dp))
        if (isProtected) {
            val copy = if (category?.id == DefaultCategories.MONEY_SECURITY) {
                "Always breaks through so you never miss bank alerts, UPI, or OTPs."
            } else {
                "Always breaks through so you never miss calls, SMS, or chats."
            }
            Text(
                text = copy,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            RuleModeControl(
                label = app.label,
                mode = app.notifMode,
                inheritedMode = inheritedMode,
                onModeSelected = onModeSelected
            )
            if (isOverridden || app.notifMode == RuleMode.BLOCK) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (app.notifMode == RuleMode.BLOCK) {
                        androidx.compose.material3.TextButton(onClick = onOpenSystemSettings) {
                            Text("Mute in Android settings", style = MaterialTheme.typography.labelMedium)
                        }
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }
                    if (isOverridden) {
                        androidx.compose.material3.TextButton(onClick = onResetToCategory) {
                            Text("Reset to category", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

private fun effectiveCategoryRule(mode: RuleMode): RuleMode =
    if (mode == RuleMode.INHERIT) RuleMode.ALLOW else mode

private fun ruleModeLabel(mode: RuleMode): String = when (mode) {
    RuleMode.ALLOW, RuleMode.INHERIT -> "Allowed"
    RuleMode.DIGEST -> "Digest"
    RuleMode.BLOCK -> "Muted"
}
