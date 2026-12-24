package cx.aswin.boxlore.core.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import cx.aswin.boxlore.core.model.ContentRegions
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

val Context.userPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(name = "user_preferences")

internal fun sanitizeNavigationStyle(value: String?): String = if (value?.trim()?.lowercase() == "classic") "classic" else "floating"

/** Cold-start landing: `home` (default), `subscriptions`, or `downloads`. */
object OpenAppTo {
    const val HOME = "home"
    const val SUBSCRIPTIONS = "subscriptions"
    const val DOWNLOADS = "downloads"
}

data class PendingPodcastIdRepair(val oldPodcastId: String, val newPodcastId: String,)

internal fun sanitizeOpenAppTo(value: String?): String = when (value?.trim()?.lowercase()) {
    OpenAppTo.SUBSCRIPTIONS -> OpenAppTo.SUBSCRIPTIONS
    OpenAppTo.DOWNLOADS -> OpenAppTo.DOWNLOADS
    else -> OpenAppTo.HOME
}

class UserPreferencesRepository(context: Context,) {
    private val autoDownloadBackground = AutoDownloadBackgroundPreferences(context)
    val autoDownloadBackgroundSettingsStream = autoDownloadBackground.settings

    suspend fun setAutoDownloadBackgroundChecksEnabled(enabled: Boolean) = autoDownloadBackground.setEnabled(enabled)
    suspend fun setAutoDownloadBackgroundWifiOnly(wifiOnly: Boolean) = autoDownloadBackground.setWifiOnly(wifiOnly)
    suspend fun setAutoDownloadBackgroundChargingOnly(chargingOnly: Boolean) = autoDownloadBackground.setChargingOnly(chargingOnly)

    private val dataStore = context.userPreferencesDataStore
    private val appearance = AppearancePreferences(
        dataStore,
        PrefsFileMigrator.open(
            context,
            newName = PrefsFileMigrator.Files.THEME_FAST_CACHE,
            oldName = PrefsFileMigrator.LegacyFiles.THEME_FAST_CACHE,
        ),
    )
    private val library = LibraryPreferences(dataStore)
    private val subscriptionsLayout = SubscriptionsLayoutPreferences(dataStore)
    private val showPage = ShowPagePreferences(dataStore)
    private val engagement = EngagementPreferences(dataStore)
    private val tips = TooltipPreferences(dataStore)
    private val reviews = ReviewPromptPreferences(dataStore)
    private val announcements = AnnouncementPreferences(dataStore)
    private val discoverySections = DiscoverySectionPreferences(
        dataStore,
        context.getSharedPreferences(PrefsFileMigrator.Files.THEME_FAST_CACHE, Context.MODE_PRIVATE),
    )
    val cachedThemeConfig: String
        get() = appearance.cachedThemeConfig

    val cachedSurfaceStyle: String
        get() = appearance.cachedSurfaceStyle

    val cachedFontRoundness: String
        get() = appearance.cachedFontRoundness

    val cachedNavigationStyle: String
        get() = appearance.cachedNavigationStyle

    val cachedOpenAppTo: String
        get() = appearance.cachedOpenAppTo

    val cachedExploreDefaultTab: String
        get() = appearance.cachedExploreDefaultTab

    val cachedSubscriptionsDefaultTab: String
        get() = appearance.cachedSubscriptionsDefaultTab

    val cachedSubscriptionsTabStyle: String
        get() = appearance.cachedSubscriptionsTabStyle

    val cachedFullPlayerStyle: String
        get() = appearance.fullPlayer.cachedStyle

    val fullPlayerStyleStream: Flow<String> = appearance.fullPlayer.style

    suspend fun setFullPlayerStyle(style: String) = appearance.fullPlayer.setStyle(style)

    val cachedThemeBrand: String
        get() = appearance.cachedThemeBrand

    val cachedUseDynamicColor: Boolean
        get() = appearance.cachedUseDynamicColor

    val cachedArtworkColorsEnabled: Boolean
        get() = appearance.cachedArtworkColorsEnabled

    val cachedCustomTheme: ThemeSelection?
        get() = appearance.cachedCustomTheme

    val artworkColorsEnabledStream: Flow<Boolean> = appearance.artworkColorsEnabledStream

    suspend fun setArtworkColorsEnabled(enabled: Boolean) = appearance.setArtworkColorsEnabled(enabled)

    /** How strongly the page blurs behind the floating navigation bar ([NavigationBlurLevel]); soft by default. */
    val cachedNavigationBlurLevel: String
        get() = appearance.navigationBlur.cachedLevel

    val navigationBlurLevelStream: Flow<String> = appearance.navigationBlur.level

    suspend fun setNavigationBlurLevel(level: String) = appearance.navigationBlur.setLevel(level)

    /** Home hero card presentation ([HeroCardStyle]); Block by default. */
    val cachedHeroCardStyle: String
        get() = appearance.heroCard.cachedStyle

    val heroCardStyleStream: Flow<String> = appearance.heroCard.style

    suspend fun setHeroCardStyle(style: String) = appearance.heroCard.setStyle(style)

    /** The hero cards' colours ([HeroCoverShade]); [HeroCoverShade.UNSET] until picked. Read it with [HeroCoverShade.forStyle]. */
    val cachedHeroCoverShade: String
        get() = appearance.heroCard.cachedCoverShade

    val heroCoverShadeStream: Flow<String> = appearance.heroCard.coverShade

    suspend fun setHeroCoverShade(shade: String) = appearance.heroCard.setCoverShade(shade)

    /** The ring round Tide's Play disc ([HeroTideProgress]); wavy by default. */
    val cachedHeroTideProgress: String
        get() = appearance.heroCard.cachedTideProgress

    val heroTideProgressStream: Flow<String> = appearance.heroCard.tideProgress

    suspend fun setHeroTideProgress(shape: String) = appearance.heroCard.setTideProgress(shape)

    val customThemeStream: Flow<ThemeSelection?> = appearance.customThemeStream

    suspend fun setThemeSelection(selection: ThemeSelection, customThemeToRemember: ThemeSelection? = null) = appearance.setThemeSelection(selection, customThemeToRemember)

    val cachedWidgetAppearance: String
        get() = appearance.cachedWidgetAppearance

    private fun normalizeRegionCode(region: String): String = ContentRegions.canonicalize(region)

    val regionStream: Flow<String> =
        dataStore.data
            .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
            .map { prefs -> prefs[Keys.REGION]?.let(::normalizeRegionCode) ?: ContentRegions.localeDefaultRegion(deviceCountry()) }
            .distinctUntilChanged()

    val contentLanguagesStream: Flow<List<String>> =
        dataStore.data
            .catch { exception ->
                if (exception is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw exception
                }
            }.map { preferences ->
                val region = regionOf(preferences)
                val stored = ContentRegions.decodeLanguages(preferences[Keys.CONTENT_LANGUAGES])
                // Without English when the listener switched it off and the picks allow it; every
                // request then carries englishOff (EnglishOffInterceptor in :core:network).
                ContentRegions.normalizeLanguages(stored, region, preferences[Keys.CONTENT_ENGLISH_OFF] == true)
            }.distinctUntilChanged()

    /** The listener's "Include English" choice, inverted: true when they switched English off (the picks may still keep it on). */
    val contentEnglishOffStream: Flow<Boolean> =
        dataStore.data
            .catch { exception ->
                if (exception is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw exception
                }
            }.map { preferences -> preferences[Keys.CONTENT_ENGLISH_OFF] == true }
            .distinctUntilChanged()

    /** Switches English off or on. Off is kept only while the picked languages allow it ([ContentRegions.canSwitchEnglishOff]). */
    suspend fun setContentEnglishOff(englishOff: Boolean) {
        dataStore.edit { preferences ->
            // The picks as the sheet shows them: a listener who never picked has the country's set,
            // which is saved here so the choice holds.
            val picks = ContentRegions.normalizeLanguages(ContentRegions.decodeLanguages(preferences[Keys.CONTENT_LANGUAGES]), regionOf(preferences))
            if (preferences[Keys.CONTENT_LANGUAGES].isNullOrBlank()) preferences[Keys.CONTENT_LANGUAGES] = ContentRegions.encodeLanguages(picks)
            preferences[Keys.CONTENT_ENGLISH_OFF] = englishOff && ContentRegions.canSwitchEnglishOff(picks)
        }
    }

    /** The stored chart country, else the device locale's. */
    private fun regionOf(preferences: Preferences): String = preferences[Keys.REGION]?.let { normalizeRegionCode(it) }
        ?: ContentRegions.localeDefaultRegion(deviceCountry())

    /**
     * The phone's own country, lowercase. Read from the system configuration because an App language
     * picked on Android 13+ (a bare tag such as "es") replaces [java.util.Locale.getDefault] and drops
     * its country; falls back to the default locale where system resources aren't available.
     */
    private fun deviceCountry(): String {
        val system =
            runCatching {
                android.content.res.Resources
                    .getSystem()
                    .configuration.locales
                    .get(0)
                    ?.country
            }.getOrNull()
        return (system?.takeIf { it.isNotEmpty() } ?: java.util.Locale.getDefault().country).lowercase()
    }

    /**
     * Changes the chart country. The listener's languages and English choice stay as they are; a
     * listener who never picked languages gets the new country's recommended set.
     */
    suspend fun setRegion(region: String) {
        val normalized = normalizeRegionCode(region)
        val recommended = ContentRegions.recommendedLanguages(normalized)
        dataStore.edit { preferences ->
            preferences[Keys.REGION] = normalized
            if (ContentRegions.decodeLanguages(preferences[Keys.CONTENT_LANGUAGES]).isEmpty()) {
                preferences[Keys.CONTENT_LANGUAGES] = ContentRegions.encodeLanguages(recommended)
            }
            preferences[Keys.HAS_DISMISSED_REGION_NUDGE] = true
        }
    }

    /**
     * Saves the picked languages. With English switched off they are saved without it (its slot
     * free for a pick); picks that no longer allow English off switch it back on. [englishOff]
     * sets the English choice in the same write (a restore); null keeps the stored one.
     */
    suspend fun setContentLanguages(languages: List<String>, englishOff: Boolean? = null) {
        val region = regionStream.first()
        dataStore.edit { preferences ->
            val wantsEnglishOff = englishOff ?: (preferences[Keys.CONTENT_ENGLISH_OFF] == true)
            val englishOff = wantsEnglishOff && ContentRegions.canSwitchEnglishOff(languages)
            val normalized = ContentRegions.normalizeLanguages(languages, region, englishOff)
            preferences[Keys.CONTENT_LANGUAGES] = ContentRegions.encodeLanguages(normalized)
            preferences[Keys.CONTENT_ENGLISH_OFF] = englishOff
        }
    }

    val hasDismissedRegionNudgeStream: Flow<Boolean> =
        dataStore.data
            .catch { exception ->
                if (exception is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw exception
                }
            }.map { preferences ->
                preferences[Keys.HAS_DISMISSED_REGION_NUDGE] ?: false
            }.distinctUntilChanged()

    suspend fun dismissRegionNudge() {
        dataStore.edit { preferences ->
            preferences[Keys.HAS_DISMISSED_REGION_NUDGE] = true
        }
    }

    val hasDismissedExploreRegionNudgeStream: Flow<Boolean> =
        dataStore.data
            .catch { exception ->
                if (exception is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw exception
                }
            }.map { preferences ->
                preferences[Keys.HAS_DISMISSED_EXPLORE_REGION_NUDGE] ?: false
            }.distinctUntilChanged()

    suspend fun dismissExploreRegionNudge() {
        dataStore.edit { preferences ->
            preferences[Keys.HAS_DISMISSED_EXPLORE_REGION_NUDGE] = true
        }
    }

    val hasDismissedHomeImportBannerStream: Flow<Boolean> =
        dataStore.data
            .catch { exception ->
                if (exception is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw exception
                }
            }.map { preferences ->
                preferences[Keys.HAS_DISMISSED_HOME_IMPORT_BANNER] ?: false
            }.distinctUntilChanged()

    suspend fun dismissHomeImportBanner() {
        dataStore.edit { preferences ->
            preferences[Keys.HAS_DISMISSED_HOME_IMPORT_BANNER] = true
        }
    }

    val briefingDefaultEdition: Flow<String> = dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }.map { BriefingEdition.sanitize(it[Keys.BRIEFING_DEFAULT_EDITION]) }
        .distinctUntilChanged()

    suspend fun setBriefingDefaultEdition(edition: String) {
        dataStore.edit { it[Keys.BRIEFING_DEFAULT_EDITION] = BriefingEdition.sanitize(edition) }
    }

    val briefingDismissedDate: Flow<String> =
        dataStore.data
            .catch { exception ->
                if (exception is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw exception
                }
            }.map { preferences ->
                preferences[Keys.BRIEFING_DISMISSED_DATE] ?: ""
            }.distinctUntilChanged()

    suspend fun dismissBriefing(date: String) {
        dataStore.edit { preferences ->
            preferences[Keys.BRIEFING_DISMISSED_DATE] = date
        }
    }

    val briefingDismissedForever: Flow<Boolean> =
        dataStore.data
            .catch { exception ->
                if (exception is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw exception
                }
            }.map { preferences ->
                preferences[Keys.BRIEFING_DISMISSED_FOREVER] ?: false
            }.distinctUntilChanged()

    suspend fun dismissBriefingForever() {
        dataStore.edit { preferences ->
            preferences[Keys.BRIEFING_DISMISSED_FOREVER] = true
        }
    }

    val wasInitialRegionMatchStream: Flow<Boolean?> =
        dataStore.data
            .catch { exception ->
                if (exception is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw exception
                }
            }.map { preferences ->
                preferences[Keys.WAS_INITIAL_REGION_MATCH]
            }.distinctUntilChanged()

    suspend fun setWasInitialRegionMatch(match: Boolean) {
        dataStore.edit { preferences ->
            if (preferences[Keys.WAS_INITIAL_REGION_MATCH] == null) {
                preferences[Keys.WAS_INITIAL_REGION_MATCH] = match
            }
        }
    }

    val themeConfigStream: Flow<String> = appearance.themeConfigStream

    suspend fun setThemeConfig(themeConfig: String) = appearance.setThemeConfig(themeConfig)

    val useDynamicColorStream: Flow<Boolean> = appearance.useDynamicColorStream

    suspend fun setUseDynamicColor(useDynamicColor: Boolean) = appearance.setUseDynamicColor(useDynamicColor)

    val themeBrandStream: Flow<String> = appearance.themeBrandStream

    suspend fun setThemeBrand(themeBrand: String) = appearance.setThemeBrand(themeBrand)

    suspend fun setThemePreset(presetKey: String) = appearance.setThemeSelection(ThemeSelection(presetKey, presetKey, false))

    val surfaceStyleStream: Flow<String> = appearance.surfaceStyleStream

    suspend fun setSurfaceStyle(surfaceStyle: String) = appearance.setSurfaceStyle(surfaceStyle)

    val fontRoundnessStream: Flow<String> = appearance.fontRoundnessStream

    suspend fun setFontRoundness(fontRoundness: String) = appearance.setFontRoundness(fontRoundness)

    val navigationStyleStream: Flow<String> = appearance.navigationStyleStream

    suspend fun setNavigationStyle(navigationStyle: String) = appearance.setNavigationStyle(navigationStyle)

    val openAppToStream: Flow<String> = appearance.openAppToStream

    suspend fun setOpenAppTo(openAppTo: String) = appearance.setOpenAppTo(openAppTo)

    val exploreDefaultTabStream: Flow<String> = appearance.exploreDefaultTabStream

    suspend fun setExploreDefaultTab(tab: String) = appearance.setExploreDefaultTab(tab)

    val subscriptionsDefaultTabStream: Flow<String> = appearance.subscriptionsDefaultTabStream

    suspend fun setSubscriptionsDefaultTab(tab: String) = appearance.setSubscriptionsDefaultTab(tab)

    val subscriptionsTabStyleStream: Flow<String> = appearance.subscriptionsTabStyleStream

    suspend fun setSubscriptionsTabStyle(style: String) = appearance.setSubscriptionsTabStyle(style)

    suspend fun hydrateMissingDataStoreFromFastCache() = appearance.hydrateMissingDataStoreFromFastCache()

    val subscriptionSortStream: Flow<String> = library.subscriptionSortStream

    suspend fun setSubscriptionSort(sort: String) = library.setSort(Keys.SUBSCRIPTION_SORT, sort)

    val subscriptionFolderSortStream: Flow<String> = library.subscriptionFolderSortStream

    suspend fun setSubscriptionFolderSort(sort: String) = library.setSort(Keys.SUBSCRIPTION_FOLDER_SORT, sort)

    val subscriptionIntraFolderSortStream: Flow<String> = library.subscriptionIntraFolderSortStream

    suspend fun setSubscriptionIntraFolderSort(sort: String) = library.setSort(Keys.SUBSCRIPTION_INTRA_FOLDER_SORT, sort)

    val subscriptionManualOrderStream: Flow<List<String>> = library.subscriptionManualOrderStream

    suspend fun setSubscriptionManualOrder(ids: List<String>) = library.setSubscriptionManualOrder(ids)

    val subscriptionFolderManualOrderStream: Flow<List<String>> = library.subscriptionFolderManualOrderStream

    suspend fun setSubscriptionFolderManualOrder(ids: List<String>) = library.setSubscriptionFolderManualOrder(ids)

    /** Which shows lead Library's Subscriptions covers after the pinned ones; a [LibraryShowOrder]. */
    val libraryShowOrderStream: Flow<String> = library.libraryShowOrderStream

    suspend fun setLibraryShowOrder(order: String) = library.setSort(Keys.LIBRARY_SHOW_ORDER, LibraryShowOrder.sanitize(order))

    val homePinnedPodcastIdsStream: Flow<List<String>> = library.homePinnedPodcastIdsStream

    suspend fun setHomePinnedPodcastIds(ids: List<String>) = library.setHomePinnedPodcastIds(ids)

    suspend fun toggleHomePinnedPodcastId(podcastId: String): HomePinnedShows.ToggleResult = library.toggleHomePinnedPodcastId(podcastId)

    suspend fun removePodcastIdFromManualOrderAndPins(podcastId: String) = library.removePodcastIdFromManualOrderAndPins(podcastId)

    /** The shows the listener hid everywhere; kept on an account switch. */
    val hiddenShows = HiddenShowsPreferences(dataStore)

    /** Home's tidy-up of unfinished episodes: the automatic clean-up setting and what the card and list remember. */
    val unfinishedTidyUp: UnfinishedTidyUpSettings = UnfinishedTidyUpPreferences(dataStore)

    suspend fun legacyRssRepairVersion(): Int = library.legacyRssRepairVersion()

    suspend fun markLegacyRssRepairVersion(version: Int) = library.markLegacyRssRepairVersion(version)

    suspend fun beginPodcastIdRepair(oldPodcastId: String, newPodcastId: String,) = library.beginPodcastIdRepair(oldPodcastId, newPodcastId)

    suspend fun pendingPodcastIdRepair(): PendingPodcastIdRepair? = library.pendingPodcastIdRepair()

    suspend fun finishPodcastIdRepair(oldPodcastId: String, newPodcastId: String,) = library.finishPodcastIdRepair(oldPodcastId, newPodcastId)

    suspend fun cancelPodcastIdRepair(oldPodcastId: String, newPodcastId: String,) = library.cancelPodcastIdRepair(oldPodcastId, newPodcastId)

    val latestEpisodesSortUseSmartStream: Flow<Boolean> =
        dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }.map { preferences ->
                preferences[Keys.LATEST_EPISODES_SORT_USE_SMART] ?: true
            }.distinctUntilChanged()

    suspend fun setLatestEpisodesSortUseSmart(useSmart: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.LATEST_EPISODES_SORT_USE_SMART] = useSmart
        }
    }

    /** Persisted playback speed — restored across app restarts. */
    val playbackSpeedStream: Flow<Float> =
        dataStore.data
            .map { preferences ->
                preferences[Keys.PLAYBACK_SPEED] ?: 1.0f
            }.catch { exception ->
                if (exception is IOException) emit(1.0f) else throw exception
            }.distinctUntilChanged()

    suspend fun setPlaybackSpeed(speed: Float) {
        dataStore.edit { preferences ->
            preferences[Keys.PLAYBACK_SPEED] = speed
        }
    }

    private val playbackAudio = PlaybackAudioPreferences(dataStore)

    /** Trim silence: skips long pauses in episodes. Off by default; a show can set its own. */
    val trimSilenceEnabledStream: Flow<Boolean> = playbackAudio.trimSilenceEnabled
    suspend fun setTrimSilenceEnabled(enabled: Boolean) = playbackAudio.setTrimSilenceEnabled(enabled)

    private val playbackDurations = PlaybackDurationPreferences(dataStore)

    val skipBeginningMsStream: Flow<Long> = playbackDurations.skipBeginningMs
    val skipEndingMsStream: Flow<Long> = playbackDurations.skipEndingMs
    val seekBackwardMsStream: Flow<Long> = playbackDurations.seekBackwardMs
    val seekForwardMsStream: Flow<Long> = playbackDurations.seekForwardMs

    /** Rewind on resume: the most a resume steps back, in 5-second steps; 0 is off. 30 seconds by default. */
    val rewindOnResumeMsStream: Flow<Long> = playbackDurations.rewindOnResumeMs

    suspend fun setSkipBeginningMs(valueMs: Long) = playbackDurations.setSkipBeginningMs(valueMs)
    suspend fun setSkipEndingMs(valueMs: Long) = playbackDurations.setSkipEndingMs(valueMs)
    suspend fun setSeekBackwardMs(valueMs: Long) = playbackDurations.setSeekBackwardMs(valueMs)
    suspend fun setSeekForwardMs(valueMs: Long) = playbackDurations.setSeekForwardMs(valueMs)
    suspend fun setRewindOnResumeMs(valueMs: Long) = playbackDurations.setRewindOnResumeMs(valueMs)

    /** Extra mini-player transport controls are opt-in; full-player seeking is always available. */
    val miniPlayerSeekButtonsEnabledStream: Flow<Boolean> = dataStore.data
        .map { preferences -> preferences[Keys.MINI_PLAYER_SEEK_BUTTONS_ENABLED] ?: false }
        .catch { exception ->
            if (exception is IOException) emit(false) else throw exception
        }.distinctUntilChanged()

    suspend fun setMiniPlayerSeekButtonsEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.MINI_PLAYER_SEEK_BUTTONS_ENABLED] = enabled
        }
    }

    val skipBehaviorStream: Flow<String> =
        dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }.map { preferences ->
                preferences[Keys.SKIP_BEHAVIOR] ?: "just_skip"
            }.distinctUntilChanged()

    suspend fun setSkipBehavior(behavior: String) {
        dataStore.edit { preferences ->
            preferences[Keys.SKIP_BEHAVIOR] = behavior
        }
    }

    val hasSeenSwipeDismissTip: Flow<Boolean> = tips.hasSeenSwipeDismissTip

    val hasSeenTitleTapTip: Flow<Boolean> = tips.hasSeenTitleTapTip

    val hasSeenSwipeMinimizeTip: Flow<Boolean> = tips.hasSeenSwipeMinimizeTip

    suspend fun markSwipeDismissTipSeen() = tips.markSwipeDismissTipSeen()

    suspend fun markTitleTapTipSeen() = tips.markTitleTapTipSeen()

    suspend fun markSwipeMinimizeTipSeen() = tips.markSwipeMinimizeTipSeen()

    val hasSeenMarkPlayedTip: Flow<Boolean> = tips.hasSeenMarkPlayedTip

    suspend fun markMarkPlayedTipSeen() = tips.markMarkPlayedTipSeen()

    val hasSeenListeningHistoryTrackingNotice: Flow<Boolean> = tips.hasSeenListeningHistoryTrackingNotice

    suspend fun markListeningHistoryTrackingNoticeSeen() = tips.markListeningHistoryTrackingNoticeSeen()

    val hasLoggedFirstPlay: Flow<Boolean> = engagement.hasLoggedFirstPlay

    suspend fun markFirstPlayLogged() = engagement.markFirstPlayLogged()

    val dismissedFeatureVersion: Flow<String> = engagement.dismissedFeatureVersion

    suspend fun dismissFeatureAnnouncement(version: String) = engagement.dismissFeatureAnnouncement(version)

    data class Announcement(
        val title: String,
        val body: String,
        val route: String?,
        val imageUrl: String?,
        val actionLabel: String?,
        val showActionInApp: Boolean,
        val timestamp: Long,
        val category: String,
        val presentation: String = "compact",
        val tone: String = "primary",
        val imageStyle: String = "banner",
        val releaseAlert: Boolean? = null,
        val includePlay: Boolean = false,
        val testOnly: Boolean = false,
        val releaseVersionCode: Long = 0,
        val releaseUrl: String? = null,
        /** The message type the sender picked (`question`, `tip`, `important`, `update`, `general`); null derives it from [category]. */
        val style: String? = null,
        /** Id, dates and show limit of a message sent with a `message_id`; null for the single slot ([AnnouncementQueue]). */
        val schedule: AnnouncementSchedule? = null,
        /** The question's ids and answers when this is a one-tap poll; its [title] is the question. */
        val poll: AnnouncementPoll? = null,
        /** The session the slot's message was set aside in; a message with an id keeps its own in [schedule]. */
        val slotAsideSession: String? = null,
    )

    /** The message sent without an id: the single slot older builds read. */
    val activeAnnouncementStream: Flow<Announcement?> = announcements.activeAnnouncementStream

    /** Every waiting in-app message in arrival order; [AnnouncementQueue.next] picks the one to show. */
    val announcementQueueStream: Flow<List<Announcement>> = announcements.queueStream

    suspend fun setAnnouncement(announcement: Announcement, nowMs: Long = System.currentTimeMillis()) = announcements.setAnnouncement(announcement, nowMs)

    suspend fun recordAnnouncementView(announcement: Announcement, session: String): Boolean = announcements.recordView(announcement, session)

    suspend fun finishAnnouncement(announcement: Announcement, outcome: AnnouncementOutcome = AnnouncementOutcome.Finished) = announcements.finish(announcement, outcome)

    suspend fun pruneAnnouncements(nowMs: Long, session: String) = announcements.prune(nowMs, session)

    /** What this phone has done with message [messageId]'s notification: none yet, posted, or its card finished. */
    suspend fun announcementPushState(messageId: String): AnnouncementPushState = announcements.pushState(messageId)

    suspend fun rememberAnnouncementNotified(messageId: String) = announcements.rememberNotified(messageId)

    val reviewHasReviewed: Flow<Boolean> = reviews.reviewHasReviewed

    suspend fun markReviewed() = reviews.markReviewed()

    suspend fun markReviewPromptShown() = reviews.markReviewPromptShown()

    suspend fun shouldShowReviewPrompt(isPlaying: Boolean, installedAtMs: Long, nowMs: Long = System.currentTimeMillis(),): Boolean =
        reviews.shouldShowReviewPrompt(isPlaying, installedAtMs, nowMs)

    suspend fun isInReviewQuietPeriod(installedAtMs: Long, nowMs: Long = System.currentTimeMillis(),): Boolean =
        reviews.isInReviewQuietPeriod(installedAtMs, nowMs)

    suspend fun markLibraryImported(nowMs: Long = System.currentTimeMillis()) = reviews.markLibraryImported(nowMs)

    suspend fun syncReviewMilestonePending(completedCount: Int) = reviews.syncReviewMilestonePending(completedCount)

    suspend fun reviewMilestonePending(): Int? = reviews.reviewMilestonePending()

    suspend fun clearReviewMilestonePending() = reviews.clearReviewMilestonePending()

    suspend fun hasReviewedSync(): Boolean = reviews.hasReviewedSync()

    suspend fun recordEngagementPromptShown() = engagement.recordEngagementPromptShown()

    suspend fun isEngagementCooldownElapsed(): Boolean = engagement.isEngagementCooldownElapsed()

    suspend fun clearEngagementCooldown() = engagement.clearEngagementCooldown()

    suspend fun setNpsLastScore(score: Int) = engagement.setNpsLastScore(score)

    suspend fun npsLastScore(): Int? = engagement.npsLastScore()

    suspend fun lastEngagementPromptAtMs(): Long? = engagement.lastEngagementPromptAtMs()

    suspend fun hasNpsSurveyFired(): Boolean = engagement.hasNpsSurveyFired()

    suspend fun markNpsSurveyFired() = engagement.markNpsSurveyFired()

    val hideCompletedInFeedsStream: Flow<Boolean> =
        dataStore.data
            .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
            .map { it[Keys.HIDE_COMPLETED_IN_FEEDS] ?: true }.distinctUntilChanged()

    suspend fun setHideCompletedInFeeds(hide: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.HIDE_COMPLETED_IN_FEEDS] = hide
        }
    }

    val hideCompletedInShowDetailsStream: Flow<Boolean> =
        dataStore.data
            .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
            .map { it[Keys.HIDE_COMPLETED_IN_SHOW_DETAILS] ?: false }.distinctUntilChanged()

    suspend fun setHideCompletedInShowDetails(hide: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.HIDE_COMPLETED_IN_SHOW_DETAILS] = hide
        }
    }

    /** Show pages list episodes by title only, without artwork, descriptions or the action row (off by default). */
    val episodeTitlesOnlyStream: Flow<Boolean> = showPage.episodeTitlesOnlyStream
    suspend fun setEpisodeTitlesOnly(enabled: Boolean) = showPage.setEpisodeTitlesOnly(enabled)

    val hideCompletedInHomeStream: Flow<Boolean> =
        dataStore.data
            .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
            .map { it[Keys.HIDE_COMPLETED_IN_HOME] ?: true }.distinctUntilChanged()

    suspend fun setHideCompletedInHome(hide: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.HIDE_COMPLETED_IN_HOME] = hide
        }
    }

    val hideCompletedInSubsStream: Flow<Boolean> =
        dataStore.data
            .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
            .map { it[Keys.HIDE_COMPLETED_IN_SUBS] ?: true }.distinctUntilChanged()

    suspend fun setHideCompletedInSubs(hide: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.HIDE_COMPLETED_IN_SUBS] = hide
        }
    }

    /** Subscriptions Shows tab layout: grid (default) or list, kept after the app is closed. */
    val subscriptionsGridViewStream: Flow<Boolean> = subscriptionsLayout.gridViewStream

    suspend fun setSubscriptionsGridView(gridView: Boolean) = subscriptionsLayout.setGridView(gridView)

    val autoOrganizeFoldersStream: Flow<Boolean> = subscriptionsLayout.autoOrganizeStream

    suspend fun setAutoOrganizeFolders(enabled: Boolean) = subscriptionsLayout.setAutoOrganize(enabled)

    /** Look auto-organize gives genre folders: a `FolderDisplaySize` name, or null to choose by size. */
    val autoOrganizeFolderSizeStream: Flow<String?> = subscriptionsLayout.autoOrganizeFolderSizeStream

    /** Whether auto-organize tile folders show four covers (default) or their icon. */
    val autoOrganizeTileCoversStream: Flow<Boolean> = subscriptionsLayout.autoOrganizeTileCoversStream

    suspend fun setAutoOrganizeLook(folderSizeName: String?, tileCovers: Boolean) =
        subscriptionsLayout.setAutoOrganizeLook(folderSizeName, tileCovers)

    /**
     * When true (default), implicit plays (queue / mixtape / Smart Queue / casual play) soft-expire
     * mid-episode seek after 7 days without playing. Explicit resume surfaces always seek.
     */
    val restartForgottenEpisodesStream: Flow<Boolean> =
        dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }.map { preferences ->
                preferences[Keys.RESTART_FORGOTTEN_EPISODES] ?: true
            }.distinctUntilChanged()

    suspend fun setRestartForgottenEpisodes(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.RESTART_FORGOTTEN_EPISODES] = enabled
        }
    }

    /**
     * When true, Smart Queue only continues the current show (newer/next episodes).
     * Other-show resume, subscription, rec, and trending fill stay off. Default false.
     */
    val sameShowQueueOnlyStream: Flow<Boolean> =
        dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }.map { preferences ->
                preferences[Keys.SAME_SHOW_QUEUE_ONLY] ?: false
            }.distinctUntilChanged()

    suspend fun setSameShowQueueOnly(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.SAME_SHOW_QUEUE_ONLY] = enabled
        }
    }

    /**
     * When true, the player closes itself, as if swiped away, once an episode ends with nothing left
     * to play. Default false: the finished episode stays in the miniplayer.
     */
    val closePlayerAtQueueEndStream: Flow<Boolean> =
        dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }.map { preferences ->
                preferences[Keys.CLOSE_PLAYER_AT_QUEUE_END] ?: false
            }.distinctUntilChanged()

    suspend fun setClosePlayerAtQueueEnd(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.CLOSE_PLAYER_AT_QUEUE_END] = enabled
        }
    }

    /**
     * When true, Home hides Settings and Feedback; those shortcuts sit on Library instead.
     * Default false so Home keeps the current top-bar icons.
     */
    val homeShortcutsInLibraryStream: Flow<Boolean> =
        dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }.map { preferences ->
                preferences[Keys.HOME_SHORTCUTS_IN_LIBRARY] ?: false
            }.distinctUntilChanged()

    suspend fun setHomeShortcutsInLibrary(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.HOME_SHORTCUTS_IN_LIBRARY] = enabled
        }
    }

    /** Which optional discovery sections show and load; all on by default ([DiscoverySections]). */
    val discoverySectionsStream: Flow<DiscoverySections> = discoverySections.sections

    /** Picked for you before DataStore loads; Explore uses it to pick its first tab. */
    val cachedPickedForYou: Boolean
        get() = discoverySections.cachedPickedForYou

    suspend fun setDiscoverySection(section: DiscoverySection, on: Boolean) = discoverySections.set(section, on)

    val widgetAppearanceStream: Flow<String> = appearance.widgetAppearanceStream

    suspend fun setWidgetAppearance(appearance: String) = this.appearance.setWidgetAppearance(appearance)

    val cachedWidgetShowsArtwork: String
        get() = appearance.widgetShowsArtwork.cachedStyle

    val widgetShowsArtworkStream: Flow<String> = appearance.widgetShowsArtwork.style

    suspend fun setWidgetShowsArtwork(style: String) = appearance.widgetShowsArtwork.setStyle(style)

    val overriddenRecPodcastIdStream: Flow<String?> = library.overriddenRecPodcastIdStream

    suspend fun setOverriddenRecPodcastId(podcastId: String?) = library.setOverriddenRecPodcastId(podcastId)

    val smartDownloadsEnabledStream: Flow<Boolean> =
        dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }.map { preferences ->
                preferences[Keys.SMART_DOWNLOADS_ENABLED] ?: false
            }.distinctUntilChanged()

    suspend fun setSmartDownloadsEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.SMART_DOWNLOADS_ENABLED] = enabled
        }
    }

    val smartDownloadsMaxEpisodesStream: Flow<Int> =
        dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }.map { preferences ->
                preferences[Keys.SMART_DOWNLOADS_MAX_EPISODES] ?: 10
            }.distinctUntilChanged()

    suspend fun setSmartDownloadsMaxEpisodes(maxEpisodes: Int) {
        dataStore.edit { preferences ->
            preferences[Keys.SMART_DOWNLOADS_MAX_EPISODES] = maxEpisodes
        }
    }

    val smartDownloadsStorageBudgetStream: Flow<Long> =
        dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }.map { preferences ->
                preferences[Keys.SMART_DOWNLOADS_STORAGE_BUDGET] ?: 1000L
            }.distinctUntilChanged()

    suspend fun setSmartDownloadsStorageBudget(budgetMb: Long) {
        dataStore.edit { preferences ->
            preferences[Keys.SMART_DOWNLOADS_STORAGE_BUDGET] = budgetMb
        }
    }

    val smartDownloadsWifiOnlyStream: Flow<Boolean> =
        dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }.map { preferences ->
                preferences[Keys.SMART_DOWNLOADS_WIFI_ONLY] ?: true
            }.distinctUntilChanged()

    suspend fun setSmartDownloadsWifiOnly(wifiOnly: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.SMART_DOWNLOADS_WIFI_ONLY] = wifiOnly
        }
    }

    val smartDownloadsChargingOnlyStream: Flow<Boolean> =
        dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }.map { preferences ->
                preferences[Keys.SMART_DOWNLOADS_CHARGING_ONLY] ?: false
            }.distinctUntilChanged()

    suspend fun setSmartDownloadsChargingOnly(chargingOnly: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.SMART_DOWNLOADS_CHARGING_ONLY] = chargingOnly
        }
    }

    val smartDownloadsCleanupRuleStream: Flow<String> =
        dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }.map { preferences ->
                preferences[Keys.SMART_DOWNLOADS_CLEANUP_RULE] ?: "after_24h"
            }.distinctUntilChanged()

    suspend fun setSmartDownloadsCleanupRule(rule: String) {
        dataStore.edit { preferences ->
            preferences[Keys.SMART_DOWNLOADS_CLEANUP_RULE] = rule
        }
    }

    val smartDownloadsLastSyncTimeStream: Flow<Long> =
        dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }.map { preferences ->
                preferences[Keys.SMART_DOWNLOADS_LAST_SYNC_TIME] ?: 0L
            }.distinctUntilChanged()

    suspend fun setSmartDownloadsLastSyncTime(lastSyncTime: Long) {
        dataStore.edit { preferences ->
            preferences[Keys.SMART_DOWNLOADS_LAST_SYNC_TIME] = lastSyncTime
        }
    }

    val autoDownloadWifiOnlyStream: Flow<Boolean> =
        dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }.map { preferences ->
                preferences[Keys.AUTO_DOWNLOAD_WIFI_ONLY] ?: true
            }.distinctUntilChanged()

    suspend fun setAutoDownloadWifiOnly(wifiOnly: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.AUTO_DOWNLOAD_WIFI_ONLY] = wifiOnly
        }
    }

    val autoDownloadMaxEpisodesStream: Flow<Int> =
        dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }.map { preferences ->
                preferences[Keys.AUTO_DOWNLOAD_MAX_EPISODES] ?: 2
            }.distinctUntilChanged()

    suspend fun setAutoDownloadMaxEpisodes(maxEpisodes: Int) {
        dataStore.edit { preferences ->
            preferences[Keys.AUTO_DOWNLOAD_MAX_EPISODES] = maxEpisodes
        }
    }

    val autoDownloadDeleteCompletedStream: Flow<Boolean> =
        dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }.map { preferences ->
                preferences[Keys.AUTO_DOWNLOAD_DELETE_COMPLETED] ?: true
            }.distinctUntilChanged()

    suspend fun setAutoDownloadDeleteCompleted(deleteCompleted: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.AUTO_DOWNLOAD_DELETE_COMPLETED] = deleteCompleted
        }
    }

    val lastSeenEpisodesStream: Flow<Map<String, String>> = library.lastSeenEpisodesStream

    suspend fun setLastSeenEpisodeId(podcastId: String, episodeId: String,) = library.setLastSeenEpisodeId(podcastId, episodeId)

    suspend fun removeLastSeenEpisodeId(podcastId: String) = library.setLastSeenEpisodeId(podcastId, null)

    /** The last monthly listening story opened ("2026-10"), so Listening history stops calling it New. */
    val seenListeningStoryStream: Flow<String?> =
        dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }.map { preferences -> preferences[Keys.SEEN_LISTENING_STORY] }
            .distinctUntilChanged()

    suspend fun setSeenListeningStory(month: String) {
        dataStore.edit { preferences -> preferences[Keys.SEEN_LISTENING_STORY] = month }
    }

    /** Last listener-selected Home mix: `daily` (default) or `offline`. */
    val homeMixModeStream: Flow<String> =
        dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }.map { preferences ->
                sanitizeHomeMixMode(preferences[Keys.HOME_MIX_MODE])
            }.distinctUntilChanged()

    suspend fun setHomeMixMode(mode: String) {
        dataStore.edit { preferences ->
            preferences[Keys.HOME_MIX_MODE] = sanitizeHomeMixMode(mode)
        }
    }

    private fun sanitizeHomeMixMode(mode: String?): String = if (mode == HOME_MIX_MODE_OFFLINE) mode else HOME_MIX_MODE_DAILY

    companion object {
        const val FONT_ROUNDNESS_CRISP = FontRoundnessAxis.CRISP
        const val FONT_ROUNDNESS_SOFT = FontRoundnessAxis.SOFT
        const val FONT_ROUNDNESS_ROUND = FontRoundnessAxis.ROUND
        private const val HOME_MIX_MODE_DAILY = "daily"
        private const val HOME_MIX_MODE_OFFLINE = "offline"
    }
}
