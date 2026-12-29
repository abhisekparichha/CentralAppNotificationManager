package io.github.abhisekparichha.canm.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationTextSanitizerTest {

    @Test
    fun `strips bidi override and control characters`() {
        val evil = "Alert\u202Etxt.exe\u2066\u200F\u0007\u0000!"
        val cleaned = NotificationTextSanitizer.sanitizeSingleLine(evil)
        assertEquals("Alerttxt.exe!", cleaned)
        assertFalse(cleaned!!.contains('\u202E'))
        assertFalse(cleaned.contains('\u2066'))
        assertFalse(cleaned.contains('\u0007'))
    }

    @Test
    fun `truncates oversized payloads and collapses excessive newlines`() {
        val huge = "A\n\n\n\n" + "x".repeat(2_000)
        val cleaned = NotificationTextSanitizer.sanitizeText(huge)!!
        assertEquals(NotificationTextSanitizer.MAX_TEXT_LENGTH, cleaned.length)
        assertTrue(cleaned.startsWith("A\n\nx"))
        assertNull(NotificationTextSanitizer.sanitizeText("\u202E  \n\u0000 "))
        assertEquals(NotificationTextSanitizer.MAX_KEY_LENGTH, NotificationTextSanitizer.sanitizeKey("k".repeat(999)).length)
        assertEquals("fallback", NotificationTextSanitizer.sanitizeLabel("   \u202E ", "fallback"))
    }
}
