package io.github.abhisekparichha.canm.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class DigestSummaryFormatterTest {

    private val catNames = DefaultCategories.all.associate { it.id to it.name }

    @Test
    fun `empty held list returns null so zero unrequested notifications fire`() {
        assertNull(DigestSummaryFormatter.buildSummary(emptyList(), emptyMap(), catNames))
    }

    @Test
    fun `summary ranks categories descending and rolls overflow into Other`() {
        val held = listOf(
            HeldNotification(1, "k1", "com.myntra.android", postedAtMillis = 1L),
            HeldNotification(2, "k2", "com.myntra.android", postedAtMillis = 2L),
            HeldNotification(3, "k3", "in.swiggy.android", postedAtMillis = 3L),
            HeldNotification(4, "k4", "com.instagram.android", postedAtMillis = 4L),
            HeldNotification(5, "k5", "com.pubg.imobile", postedAtMillis = 5L),
            HeldNotification(6, "k6", "com.nis.app", postedAtMillis = 6L),
            HeldNotification(7, "k7", "com.google.android.gm", postedAtMillis = 7L),
            HeldNotification(8, "k8", "com.unknown.app", postedAtMillis = 8L)
        )
        val catByPkg = mapOf(
            "com.myntra.android" to DefaultCategories.SHOPPING_ORDERS,
            "in.swiggy.android" to DefaultCategories.SHOPPING_ORDERS,
            "com.instagram.android" to DefaultCategories.SOCIAL_MEDIA,
            "com.pubg.imobile" to DefaultCategories.GAMES,
            "com.nis.app" to DefaultCategories.NEWS_TOOLS,
            "com.google.android.gm" to DefaultCategories.EMAIL_WORK
        )

        val summary = DigestSummaryFormatter.buildSummary(held, catByPkg, catNames, maxCategoriesInBody = 3)!!
        assertEquals(8, summary.totalHeld)
        assertEquals("8 notifications held", summary.title)
        assertEquals("Shopping & orders 3, Email & work 1, Games 1, Other 3", summary.body)
    }

    @Test
    fun `single held notification uses singular noun`() {
        val held = listOf(HeldNotification(1, "k1", "com.myntra.android", postedAtMillis = 1L))
        val summary = DigestSummaryFormatter.buildSummary(
            held,
            mapOf("com.myntra.android" to DefaultCategories.SHOPPING_ORDERS),
            catNames
        )!!
        assertEquals("1 notification held", summary.title)
        assertEquals("Shopping & orders 1", summary.body)
    }

    @Test
    fun `nextDelayMillis picks 13_00 then 20_00 then next day 13_00`() {
        val date = LocalDate.of(2026, 12, 28)
        val zone = ZoneOffset.UTC
        val t10am = date.atTime(10, 0).toInstant(zone).toEpochMilli()
        val t15pm = date.atTime(15, 0).toInstant(zone).toEpochMilli()
        val t21pm = date.atTime(21, 0).toInstant(zone).toEpochMilli()

        assertEquals(3 * 3600_000L, DigestSummaryFormatter.nextDelayMillis(t10am, zoneId = zone))
        assertEquals(5 * 3600_000L, DigestSummaryFormatter.nextDelayMillis(t15pm, zoneId = zone))
        assertEquals(16 * 3600_000L, DigestSummaryFormatter.nextDelayMillis(t21pm, zoneId = zone))
    }

    @Test
    fun `formatTimesLabel renders clean 24h schedule string`() {
        assertEquals("13:00 & 20:00", DigestSummaryFormatter.formatTimesLabel(listOf(20 * 60, 13 * 60)))
    }
}
