package cx.aswin.boxlore.core.catalog.campaign

import java.util.Locale

/**
 * Listener-facing campaign text by BCP-47 language tag (lowercased), always with `en`. Values are
 * already stripped of control and bidi-override characters and within their limit; they are drawn as
 * plain text, never HTML or Markdown.
 */
data class CampaignText(val byLanguage: Map<String, String>) {
    /**
     * The text for [languageTag] (the App language; null means English): the exact tag, then its bare
     * language (`pt-BR` falls back to `pt`), then `en`.
     */
    fun resolve(languageTag: String?): String {
        val tag = languageTag?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (tag.isNotEmpty()) {
            byLanguage[tag]?.let { return it }
            byLanguage[tag.substringBefore('-')]?.let { return it }
        }
        return byLanguage.getValue(ENGLISH)
    }

    companion object {
        const val ENGLISH = "en"

        private val LANGUAGE_TAG = Regex("^[a-z]{2,3}(-[a-z0-9]{2,8})*$")

        /** Line breaks, bidi overrides and isolates, and marks that reorder text. */
        private val STRIPPED_FORMAT_CHARS: Set<Int> =
            setOf(0x061C, 0x200E, 0x200F, 0x2028, 0x2029) + (0x202A..0x202E) + (0x2066..0x2069)

        /** Whether [tag] (lowercased) is a plausible BCP-47 language tag. */
        internal fun isLanguageTag(tag: String): Boolean = LANGUAGE_TAG.matches(tag)

        /** [raw] without control characters and bidi controls, trimmed. */
        internal fun sanitize(raw: String): String =
            buildString {
                raw.codePoints().forEach { codePoint ->
                    val control = Character.getType(codePoint) == Character.CONTROL.toInt()
                    if (!control && codePoint !in STRIPPED_FORMAT_CHARS) appendCodePoint(codePoint)
                }
            }.trim()

        /** Length in characters as people count them (code points). */
        internal fun length(text: String): Int = text.codePointCount(0, text.length)
    }
}
