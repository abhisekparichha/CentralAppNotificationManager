package io.github.abhisekparichha.canm.core.data

import io.github.abhisekparichha.canm.core.model.CuratedAppMetadata
import io.github.abhisekparichha.canm.core.model.DefaultCategories
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CuratedAppsAssetTest {

    @Test
    fun `curated_apps asset parses cleanly with valid categories, no duplicates, and protected SMS & messengers`() {
        val candidates = listOf(
            File("src/main/assets/curated_apps.json"),
            File("core/data/src/main/assets/curated_apps.json")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate curated_apps.json from ${File(".").absolutePath}")
        val entries: List<CuratedAppMetadata> = Json.decodeFromString(file.readText())

        assertTrue("Expected at least 300 curated apps", entries.size >= 300)
        assertEquals(
            "Duplicate packageNames found in curated_apps.json",
            entries.size,
            entries.map { it.packageName }.toSet().size
        )

        val validCoreIds = DefaultCategories.all
            .filterNot { it.isSmart || it.id == DefaultCategories.OTHER }
            .map { it.id }
            .toSet()
        assertTrue(entries.all { it.categoryId in validCoreIds })

        val byPkg = entries.associateBy { it.packageName }
        val mustBeProtectedMessengers = listOf(
            "com.google.android.apps.messaging",
            "com.samsung.android.messaging",
            "com.microsoft.android.smsorganizer",
            "com.android.mms",
            "org.fossify.messages",
            "com.moez.QKSMS",
            "com.whatsapp",
            "com.whatsapp.w4b",
            "org.telegram.messenger",
            "org.thunderdog.challegram",
            "org.thoughtcrime.securesms",
            "com.facebook.orca",
            "com.facebook.mlite"
        )
        for (pkg in mustBeProtectedMessengers) {
            val meta = byPkg[pkg]
            assertTrue("Missing curated entry for $pkg", meta != null)
            assertEquals("$pkg should be in people_calls", DefaultCategories.PEOPLE_CALLS, meta!!.categoryId)
            assertTrue("$pkg should be notificationDriven", meta.notificationDriven)
        }
    }
}
