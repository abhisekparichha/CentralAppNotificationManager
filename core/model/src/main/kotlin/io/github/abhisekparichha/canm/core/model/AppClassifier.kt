package io.github.abhisekparichha.canm.core.model

import kotlinx.serialization.Serializable

/**
 * Curated bundled map entry loaded from assets/curated_apps.json.
 */
@Serializable
data class CuratedAppMetadata(
    val packageName: String,
    val categoryId: String,
    val notificationDriven: Boolean = false
)

/**
 * Mirrors Android ApplicationInfo.category constants without importing Android SDK.
 */
enum class SystemAppCategory {
    UNDEFINED,
    GAME,
    AUDIO,
    VIDEO,
    IMAGE,
    SOCIAL,
    NEWS,
    MAPS,
    PRODUCTIVITY
}

/**
 * Intent / role capability signals collected from PackageManager within <queries> visibility.
 */
data class AppSignals(
    val packageName: String,
    val label: String,
    val handlesUpi: Boolean = false,
    val handlesSms: Boolean = false,
    val isDefaultSms: Boolean = false,
    val handlesDial: Boolean = false,
    val isDefaultDialer: Boolean = false,
    val isCallScreening: Boolean = false,
    val isDefaultAlarm: Boolean = false,
    val handlesMailto: Boolean = false,
    val systemCategory: SystemAppCategory = SystemAppCategory.UNDEFINED
)

data class ClassificationResult(
    val categoryId: String,
    val source: CategorySource,
    val curatedNotificationDriven: Boolean = false,
    val roleProtected: Boolean = false
)

/**
 * 6-stage deterministic app classifier targeting the capped 7 behavior-based categories:
 * 1. User override
 * 2. Bundled curated map
 * 3. Capability signals & system roles
 * 4. ApplicationInfo.category (maps nearly 1:1 to our 7 buckets!)
 * 5. Package-name generic keywords
 * 6. Fallback -> Other
 */
class AppClassifier(
    curatedApps: List<CuratedAppMetadata> = emptyList()
) {
    private val curatedByPackage: Map<String, CuratedAppMetadata> =
        curatedApps.associateBy { it.packageName }

    fun classify(
        signals: AppSignals,
        userOverrideCategoryId: String? = null
    ): ClassificationResult {
        val curated = curatedByPackage[signals.packageName]
        val roleProtected = signals.isDefaultSms ||
            signals.isDefaultDialer ||
            signals.isCallScreening ||
            signals.isDefaultAlarm

        // 1. User override always wins.
        if (userOverrideCategoryId != null) {
            return ClassificationResult(
                categoryId = userOverrideCategoryId,
                source = CategorySource.USER,
                curatedNotificationDriven = curated?.notificationDriven ?: false,
                roleProtected = roleProtected
            )
        }

        // 2. Bundled curated map.
        if (curated != null) {
            return ClassificationResult(
                categoryId = curated.categoryId,
                source = CategorySource.CURATED,
                curatedNotificationDriven = curated.notificationDriven,
                roleProtected = roleProtected
            )
        }

        // 3. Capability signals & roles.
        val capabilityCategory = when {
            signals.isDefaultDialer || signals.handlesDial || signals.isCallScreening -> DefaultCategories.PEOPLE_CALLS
            signals.isDefaultSms || signals.handlesSms -> DefaultCategories.PEOPLE_CALLS
            signals.handlesUpi -> DefaultCategories.MONEY_SECURITY
            signals.handlesMailto -> DefaultCategories.EMAIL_WORK
            signals.isDefaultAlarm -> DefaultCategories.EMAIL_WORK
            else -> null
        }
        if (capabilityCategory != null) {
            return ClassificationResult(
                categoryId = capabilityCategory,
                source = CategorySource.CAPABILITY,
                roleProtected = roleProtected
            )
        }

        // 4. ApplicationInfo.category (maps cleanly into the 7 behavior-based buckets).
        val systemCategory = when (signals.systemCategory) {
            SystemAppCategory.SOCIAL,
            SystemAppCategory.VIDEO,
            SystemAppCategory.AUDIO -> DefaultCategories.SOCIAL_MEDIA
            SystemAppCategory.GAME -> DefaultCategories.GAMES
            SystemAppCategory.PRODUCTIVITY -> DefaultCategories.EMAIL_WORK
            SystemAppCategory.NEWS,
            SystemAppCategory.MAPS,
            SystemAppCategory.IMAGE -> DefaultCategories.NEWS_TOOLS
            SystemAppCategory.UNDEFINED -> null
        }
        if (systemCategory != null) {
            return ClassificationResult(
                categoryId = systemCategory,
                source = CategorySource.SYSTEM,
                roleProtected = roleProtected
            )
        }

        // 5. Generic package-name keywords (zero brand names).
        val pkgLower = signals.packageName.lowercase()
        val keywordCategory = when {
            PEOPLE_KEYWORDS.containsMatchIn(pkgLower) -> DefaultCategories.PEOPLE_CALLS
            MONEY_SECURITY_KEYWORDS.containsMatchIn(pkgLower) -> DefaultCategories.MONEY_SECURITY
            EMAIL_WORK_KEYWORDS.containsMatchIn(pkgLower) -> DefaultCategories.EMAIL_WORK
            SHOPPING_ORDERS_KEYWORDS.containsMatchIn(pkgLower) -> DefaultCategories.SHOPPING_ORDERS
            NEWS_TOOLS_KEYWORDS.containsMatchIn(pkgLower) -> DefaultCategories.NEWS_TOOLS
            else -> null
        }
        if (keywordCategory != null) {
            return ClassificationResult(
                categoryId = keywordCategory,
                source = CategorySource.KEYWORD,
                roleProtected = roleProtected
            )
        }

        // 6. Fallback to Other.
        return ClassificationResult(
            categoryId = DefaultCategories.OTHER,
            source = CategorySource.FALLBACK,
            roleProtected = roleProtected
        )
    }

    private companion object {
        val PEOPLE_KEYWORDS = Regex("((?:^|[._-])(chat|sms|call)(?:$|[._-])|messenger|dialer|phone)")
        val MONEY_SECURITY_KEYWORDS = Regex("((?:^|[._-])(pay|upi|loan|invest)(?:$|[._-])|bank|wallet|finance|insur|broking|stock|credit|authenticator|authy|bitwarden)")
        val EMAIL_WORK_KEYWORDS = Regex("(mail|calendar|(?:^|[._-])cal(?:$|[._-])|alarm|clock|deskclock|sleep)")
        val SHOPPING_ORDERS_KEYWORDS = Regex("(shop|mart|cart|store|grocery|bazaar|market|food|pizza|burger|biryani|meal|diner|delivery|kitchen|restaurant)")
        val NEWS_TOOLS_KEYWORDS = Regex("(news|train|rail|bus|flight|hotel|cab|ride|trip|travel|booking|metro|health|fitness|(?:^|[._-])fit(?:$|[._-])|pharma|meds|clinic|doctor|yoga|periodtracker|vpn|calc|speedtest|translate|files|locker|scanner|browser|lens)")
    }
}
