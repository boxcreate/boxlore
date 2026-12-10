package cx.aswin.boxlore.core.catalog.content

import androidx.annotation.StringRes

/**
 * The app's own wording for the row title keys Home's section answer sends, shared by Home's rows
 * and Explore's For you chips. An explicit table, never a lookup by resource name, so release
 * builds that shrink resources keep every string it names.
 *
 * The keys are `mood_<vibe>_title`, the translated title of each curated mood (`strings_moods.xml`
 * in every app language). A row title the server sends that isn't here (a later schedule's row)
 * shows the answer's English fallback until an app release adds its key, its translations and an
 * entry here.
 */
object SectionRowStrings {
    val byKey: Map<String, Int> = CuratedMoods.all.associate { mood -> "mood_${mood.id}_title" to mood.titleRes }

    /** The string for [titleKey], or null when the app has none. */
    @StringRes
    fun forKey(titleKey: String?): Int? = titleKey?.let(byKey::get)
}
