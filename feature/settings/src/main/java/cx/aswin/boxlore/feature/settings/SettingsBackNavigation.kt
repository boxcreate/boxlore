package cx.aswin.boxlore.feature.settings

/**
 * The page names `settings?page=` links and the app use. They are permanent: a name may gain a page but
 * never change which page it opens.
 */
private val settingsPageNames: Map<String, ProfileSettingsDestination> = buildMap {
    fun names(destination: ProfileSettingsDestination, vararg names: String) = names.forEach { put(it, destination) }
    names(ProfileSettingsDestination.Account, "account")
    names(ProfileSettingsDestination.SyncAndBackups, "sync", "sync_and_backups", "sync-and-backups", "backups")
    names(ProfileSettingsDestination.Library, "library")
    names(ProfileSettingsDestination.Recommendations, "recommendations")
    names(ProfileSettingsDestination.Appearance, "appearance")
    names(ProfileSettingsDestination.Theme, "theme")
    names(ProfileSettingsDestination.CustomTheme, "custom_theme")
    names(ProfileSettingsDestination.AppearanceHome, "home")
    names(ProfileSettingsDestination.AppearanceShowPages, "show_pages")
    names(ProfileSettingsDestination.AppearancePlayer, "player_style")
    names(ProfileSettingsDestination.AppearanceNavigation, "navigation")
    names(ProfileSettingsDestination.AppearanceText, "text")
    names(ProfileSettingsDestination.AppearanceWidgets, "widgets")
    names(ProfileSettingsDestination.AppearanceLanguage, "language")
    names(ProfileSettingsDestination.Playback, "playback")
    names(ProfileSettingsDestination.Downloads, "downloads")
    names(ProfileSettingsDestination.WearOs, "wear", "wear_os", "wear-os", "watch")
    names(ProfileSettingsDestination.Privacy, "privacy")
    names(ProfileSettingsDestination.About, "about")
    names(ProfileSettingsDestination.Support, "support", "support_us", "support-us", "donate", "tips")
}

/** The page a `page` name opens; an unknown or missing name opens the hub. */
internal fun String?.toSettingsDestination(): ProfileSettingsDestination =
    settingsPageNames[this?.trim()?.lowercase()] ?: ProfileSettingsDestination.Hub

internal sealed interface SettingsBackAction {
    data object NavigateBack : SettingsBackAction
    data class NavigateTo(val destination: ProfileSettingsDestination) : SettingsBackAction
}

/**
 * Back from [currentDestination]: an explicit previous page first, then its parent (Appearance's
 * pages return to Appearance), unless the page was opened directly as [initialPage], which leaves
 * Settings.
 */
internal fun resolveSettingsBackAction(
    isOnboarding: Boolean,
    previousDestination: ProfileSettingsDestination?,
    initialPage: String?,
    currentDestination: ProfileSettingsDestination? = null,
): SettingsBackAction {
    val parent = currentDestination?.parent
    val openedDirectly = initialPage != null && initialPage.toSettingsDestination() == currentDestination
    return when {
        isOnboarding -> SettingsBackAction.NavigateBack
        previousDestination != null -> SettingsBackAction.NavigateTo(previousDestination)
        parent != null && !openedDirectly -> SettingsBackAction.NavigateTo(parent)
        initialPage != null && initialPage != "hub" -> SettingsBackAction.NavigateBack
        else -> SettingsBackAction.NavigateTo(ProfileSettingsDestination.Hub)
    }
}

/**
 * The Settings page system Back from [currentDestination] opens, which Settings then shows under a swipe. Null
 * from the hub, from a page opened directly, and from a category in the [split] layout, whose list already
 * shows: Back leaves Settings there.
 */
internal fun settingsBackPreview(
    isOnboarding: Boolean,
    previousDestination: ProfileSettingsDestination?,
    initialPage: String?,
    currentDestination: ProfileSettingsDestination,
    split: Boolean,
): ProfileSettingsDestination? {
    if (currentDestination == ProfileSettingsDestination.Hub) return null
    if (split && previousDestination == null && currentDestination.parent == null) return null
    return (resolveSettingsBackAction(isOnboarding, previousDestination, initialPage, currentDestination) as? SettingsBackAction.NavigateTo)?.destination
}

/** Nested settings return toward their parent, matching the toolbar and system Back action. */
internal fun settingsDestinationMovesForward(from: ProfileSettingsDestination, to: ProfileSettingsDestination): Boolean = when {
    to == ProfileSettingsDestination.Hub -> false
    generateSequence(from.parent) { it.parent }.any { it == to } -> false
    from == ProfileSettingsDestination.Account && to == ProfileSettingsDestination.SyncAndBackups -> false
    from == ProfileSettingsDestination.Recommendations && to == ProfileSettingsDestination.AppearanceHome -> false
    else -> true
}
