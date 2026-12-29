package io.github.abhisekparichha.canm.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppClassifierTest {

    private val classifier = AppClassifier(
        listOf(
            CuratedAppMetadata("com.whatsapp", DefaultCategories.PEOPLE_CALLS, notificationDriven = true),
            CuratedAppMetadata("com.phonepe.app", DefaultCategories.MONEY_SECURITY, notificationDriven = false),
            CuratedAppMetadata("com.zeptoconsumerapp", DefaultCategories.SHOPPING_ORDERS, notificationDriven = false)
        )
    )

    @Test
    fun `core category count is capped at 7`() {
        val core = DefaultCategories.all.filterNot { it.isSmart || it.id == DefaultCategories.OTHER }
        assertEquals(DefaultCategories.MAX_CORE_CATEGORIES, core.size)
        assertEquals(7, core.size)
    }

    @Test
    fun `user override always wins`() {
        val result = classifier.classify(
            AppSignals("com.whatsapp", "WhatsApp", handlesSms = true, systemCategory = SystemAppCategory.SOCIAL),
            userOverrideCategoryId = DefaultCategories.EMAIL_WORK
        )
        assertEquals(DefaultCategories.EMAIL_WORK, result.categoryId)
        assertEquals(CategorySource.USER, result.source)
    }

    @Test
    fun `curated map wins over capability and system category`() {
        val phonePe = classifier.classify(AppSignals("com.phonepe.app", "PhonePe", systemCategory = SystemAppCategory.PRODUCTIVITY))
        assertEquals(DefaultCategories.MONEY_SECURITY, phonePe.categoryId)
        assertEquals(CategorySource.CURATED, phonePe.source)

        val whatsapp = classifier.classify(AppSignals("com.whatsapp", "WhatsApp"))
        assertEquals(DefaultCategories.PEOPLE_CALLS, whatsapp.categoryId)
        assertTrue(whatsapp.curatedNotificationDriven)
    }

    @Test
    fun `capability signals detect upi sms dial and mailto`() {
        assertEquals(DefaultCategories.MONEY_SECURITY, classifier.classify(AppSignals("in.example.newapp", "PayApp", handlesUpi = true)).categoryId)
        assertEquals(DefaultCategories.PEOPLE_CALLS, classifier.classify(AppSignals("com.example.sms", "SMS", isDefaultSms = true)).categoryId)
        assertEquals(DefaultCategories.PEOPLE_CALLS, classifier.classify(AppSignals("com.example.dial", "Dial", handlesDial = true)).categoryId)
        assertEquals(DefaultCategories.EMAIL_WORK, classifier.classify(AppSignals("com.example.mail", "Mail", handlesMailto = true)).categoryId)
    }

    @Test
    fun `system category and keyword fallback work in order`() {
        val sys = classifier.classify(AppSignals("com.example.foo", "Foo", systemCategory = SystemAppCategory.GAME))
        assertEquals(DefaultCategories.GAMES, sys.categoryId)
        assertEquals(CategorySource.SYSTEM, sys.source)

        val kw = classifier.classify(AppSignals("com.example.quickcart", "QuickCart"))
        assertEquals(DefaultCategories.SHOPPING_ORDERS, kw.categoryId)
        assertEquals(CategorySource.KEYWORD, kw.source)

        val fallback = classifier.classify(AppSignals("com.example.mystery", "Mystery"))
        assertEquals(DefaultCategories.OTHER, fallback.categoryId)
        assertEquals(CategorySource.FALLBACK, fallback.source)
    }

    @Test
    fun `ambiguous substrings do not falsely escalate into protected categories`() {
        assertEquals(DefaultCategories.OTHER, classifier.classify(AppSignals("com.example.recall", "Recall")).categoryId)
        assertEquals(DefaultCategories.OTHER, classifier.classify(AppSignals("com.example.investigate", "Investigate")).categoryId)
        assertEquals(DefaultCategories.OTHER, classifier.classify(AppSignals("com.example.chatterbox", "Chatterbox")).categoryId)
        assertEquals(DefaultCategories.MONEY_SECURITY, classifier.classify(AppSignals("com.example.pay", "Pay")).categoryId)
        assertEquals(DefaultCategories.PEOPLE_CALLS, classifier.classify(AppSignals("com.example.chat", "Chat")).categoryId)
    }
}
