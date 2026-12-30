package io.github.abhisekparichha.canm.core.platform

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Telephony
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.abhisekparichha.canm.core.model.AppClassifier
import io.github.abhisekparichha.canm.core.model.AppEntry
import io.github.abhisekparichha.canm.core.model.AppSignals
import io.github.abhisekparichha.canm.core.model.ProtectionMode
import io.github.abhisekparichha.canm.core.model.SystemAppCategory
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Discovers launcher apps via <queries> (NO QUERY_ALL_PACKAGES) and classifies them
 * using the 6-stage pipeline from PLAN.md §4.1.
 */
@Singleton
class AppInventoryProvider @Inject constructor(
    @ApplicationContext private val context: Context,
    private val classifier: AppClassifier
) {
    fun scanInstalledApps(existingOverrides: Map<String, String> = emptyMap()): List<AppEntry> {
        val pm = context.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveInfos = queryIntentActivitiesCompat(pm, launcherIntent)

        val upiPackages = queryPackagesForUri(pm, Intent.ACTION_VIEW, "upi://pay")
        val smsPackages = queryPackagesForUri(pm, Intent.ACTION_SENDTO, "smsto:")
        val dialPackages = queryPackagesForUri(pm, Intent.ACTION_DIAL, "tel:")
        val mailPackages = queryPackagesForUri(pm, Intent.ACTION_SENDTO, "mailto:")

        val defaultSms = runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()
        val defaultDialer = runCatching {
            context.getSystemService(android.telecom.TelecomManager::class.java)?.defaultDialerPackage
        }.getOrNull()

        val seen = mutableSetOf<String>()
        return resolveInfos.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            if (pkg == context.packageName || !seen.add(pkg)) return@mapNotNull null

            val appInfo = info.activityInfo.applicationInfo
            val label = io.github.abhisekparichha.canm.core.model.NotificationTextSanitizer.sanitizeLabel(
                info.loadLabel(pm)?.toString(),
                pkg
            )
            val signals = AppSignals(
                packageName = pkg,
                label = label,
                handlesUpi = pkg in upiPackages,
                handlesSms = pkg in smsPackages,
                isDefaultSms = pkg == defaultSms,
                handlesDial = pkg in dialPackages,
                isDefaultDialer = pkg == defaultDialer,
                isCallScreening = false,
                isDefaultAlarm = false,
                handlesMailto = pkg in mailPackages,
                systemCategory = mapSystemCategory(appInfo.category)
            )
            val result = classifier.classify(signals, existingOverrides[pkg])
            AppEntry(
                packageName = pkg,
                label = label,
                categoryId = result.categoryId,
                source = result.source,
                protection = if (result.roleProtected) ProtectionMode.PROTECTED else ProtectionMode.AUTO,
                curatedNotificationDriven = result.curatedNotificationDriven
            )
        }.sortedBy { it.label.lowercase() }
    }

    @Volatile
    private var lastSyncAtMillis: Long = 0L

    /**
     * Seeds default categories (if missing) and scans installed apps into Room while preserving
     * existing user rules, category moves, limits, and noisy/protection overrides.
     */
    suspend fun syncIntoDatabase(
        database: io.github.abhisekparichha.canm.core.data.db.CanmDatabase,
        minIntervalMillis: Long = 0L
    ): Int {
        val now = System.currentTimeMillis()
        if (minIntervalMillis > 0L && now - lastSyncAtMillis < minIntervalMillis) {
            return 0
        }
        lastSyncAtMillis = now

        if (database.categoryDao().count() == 0) {
            database.categoryDao().upsertAll(
                io.github.abhisekparichha.canm.core.model.DefaultCategories.all.map(
                    io.github.abhisekparichha.canm.core.data.db.CategoryEntity::fromDomain
                )
            )
        }
        val existingByPkg = database.appDao().getAll().associateBy { it.packageName }
        val userCategoryOverrides = existingByPkg
            .filterValues { it.source == io.github.abhisekparichha.canm.core.model.CategorySource.USER.name }
            .mapValues { it.value.categoryId }

        val scanned = scanInstalledApps(userCategoryOverrides)
        if (scanned.isEmpty()) return 0

        val merged = scanned.map { fresh ->
            val existing = existingByPkg[fresh.packageName]?.toDomain()
            if (existing == null) {
                fresh
            } else {
                val preservedProtection = when (existing.protection) {
                    ProtectionMode.PROTECTED, ProtectionMode.UNPROTECTED -> existing.protection
                    ProtectionMode.AUTO -> fresh.protection
                }
                fresh.copy(
                    notifMode = existing.notifMode,
                    dailyLimitMin = existing.dailyLimitMin,
                    noisyOverride = existing.noisyOverride,
                    protection = preservedProtection
                )
            }
        }
        database.appDao().upsertAll(
            merged.map(io.github.abhisekparichha.canm.core.data.db.AppEntity::fromDomain)
        )
        return merged.size
    }

    private fun queryPackagesForUri(pm: PackageManager, action: String, uri: String): Set<String> {
        val intent = Intent(action, Uri.parse(uri))
        return queryIntentActivitiesCompat(pm, intent)
            .mapNotNull { it.activityInfo?.packageName }
            .toSet()
    }

    private fun queryIntentActivitiesCompat(pm: PackageManager, intent: Intent) =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

    private fun mapSystemCategory(category: Int): SystemAppCategory = when (category) {
        ApplicationInfo.CATEGORY_GAME -> SystemAppCategory.GAME
        ApplicationInfo.CATEGORY_AUDIO -> SystemAppCategory.AUDIO
        ApplicationInfo.CATEGORY_VIDEO -> SystemAppCategory.VIDEO
        ApplicationInfo.CATEGORY_IMAGE -> SystemAppCategory.IMAGE
        ApplicationInfo.CATEGORY_SOCIAL -> SystemAppCategory.SOCIAL
        ApplicationInfo.CATEGORY_NEWS -> SystemAppCategory.NEWS
        ApplicationInfo.CATEGORY_MAPS -> SystemAppCategory.MAPS
        ApplicationInfo.CATEGORY_PRODUCTIVITY -> SystemAppCategory.PRODUCTIVITY
        else -> SystemAppCategory.UNDEFINED
    }
}
