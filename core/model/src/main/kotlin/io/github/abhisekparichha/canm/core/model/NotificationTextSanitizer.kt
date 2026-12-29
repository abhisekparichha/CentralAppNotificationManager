package io.github.abhisekparichha.canm.core.model

/**
 * Bounds and sanitizes untrusted notification text and metadata before persistence or display.
 * Strips Unicode bidi-override characters (U+202A–U+202E, U+2066–U+2069, U+200E, U+200F, U+061C)
 * and non-printable control characters to prevent visual spoofing, DB bloat, and UI jank.
 */
object NotificationTextSanitizer {
    const val MAX_TITLE_LENGTH = 120
    const val MAX_TEXT_LENGTH = 500
    const val MAX_CHANNEL_ID_LENGTH = 128
    const val MAX_CATEGORY_LENGTH = 64
    const val MAX_KEY_LENGTH = 256
    const val MAX_LABEL_LENGTH = 80

    private val BIDI_AND_CONTROL_REGEX = Regex("[\\u202A-\\u202E\\u2066-\\u2069\\u200E\\u200F\\u061C\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\x7F]")
    private val EXCESS_NEWLINES_REGEX = Regex("\\n{3,}")

    fun sanitizeText(raw: String?, maxLength: Int = MAX_TEXT_LENGTH): String? {
        if (raw == null) return null
        val cleaned = raw
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace(BIDI_AND_CONTROL_REGEX, "")
            .replace(EXCESS_NEWLINES_REGEX, "\n\n")
            .trim()
        if (cleaned.isEmpty()) return null
        return if (cleaned.length <= maxLength) cleaned else cleaned.take(maxLength)
    }

    fun sanitizeSingleLine(raw: String?, maxLength: Int = MAX_TITLE_LENGTH): String? {
        if (raw == null) return null
        val cleaned = raw
            .replace(BIDI_AND_CONTROL_REGEX, "")
            .replace('\n', ' ')
            .replace('\r', ' ')
            .replace('\t', ' ')
            .replace(Regex("\\s{2,}"), " ")
            .trim()
        if (cleaned.isEmpty()) return null
        return if (cleaned.length <= maxLength) cleaned else cleaned.take(maxLength)
    }

    fun sanitizeKey(raw: String?): String =
        sanitizeSingleLine(raw, MAX_KEY_LENGTH) ?: ""

    fun sanitizeLabel(raw: String?, fallback: String): String =
        sanitizeSingleLine(raw, MAX_LABEL_LENGTH) ?: fallback.take(MAX_LABEL_LENGTH)
}
