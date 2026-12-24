package cx.aswin.boxlore.core.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UserPreferencesRepositoryTest {
    private lateinit var context: Context
    private lateinit var repository: UserPreferencesRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        runBlocking { context.userPreferencesDataStore.edit { it.clear() } }
        clearThemeCache()
        repository = UserPreferencesRepository(context)
    }

    @After
    fun tearDown() {
        runBlocking { context.userPreferencesDataStore.edit { it.clear() } }
        clearThemeCache()
    }

    private fun clearThemeCache() {
        context
            .getSharedPreferences(PrefsFileMigrator.Files.THEME_FAST_CACHE, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        context
            .getSharedPreferences(PrefsFileMigrator.LegacyFiles.THEME_FAST_CACHE, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun briefingDefaultIsIndependentAndSurvivesRepositoryRecreation() = runTest {
        assertEquals(BriefingEdition.FOLLOW_APP, repository.briefingDefaultEdition.first())
        repository.setRegion("us")
        repository.setBriefingDefaultEdition("global")
        assertEquals("global", UserPreferencesRepository(context).briefingDefaultEdition.first())
        assertEquals("us", repository.regionStream.first())
        repository.setRegion("in")
        assertEquals("global", repository.briefingDefaultEdition.first())
        assertEquals("gb", BriefingEdition.resolve(repository.briefingDefaultEdition.first(), "in", "uk"))
        assertEquals("global", repository.briefingDefaultEdition.first())
        repository.setBriefingDefaultEdition("follow_app")
        assertEquals("in", BriefingEdition.resolve(repository.briefingDefaultEdition.first(), repository.regionStream.first()))
    }

    // ---- Region ----

    @Test
    fun fullPlayerChoiceSurvivesRecreationAndDoesNotAlterTransportPreferences() = runTest {
        assertEquals(FullPlayerStyle.STANDARD, repository.fullPlayerStyleStream.first())
        repository.setMiniPlayerSeekButtonsEnabled(true)
        repository.setSeekBackwardMs(15_000L)
        repository.setFullPlayerStyle(" BUNPOD ")
        val restored = UserPreferencesRepository(context)
        assertEquals(FullPlayerStyle.BUNPOD, restored.fullPlayerStyleStream.first())
        assertEquals(FullPlayerStyle.BUNPOD, restored.cachedFullPlayerStyle)
        assertTrue(restored.miniPlayerSeekButtonsEnabledStream.first())
        assertEquals(15_000L, restored.seekBackwardMsStream.first())
        with(FullPlayerStyle) { listOf(SHAPES, STACK, HEADLINE, STAGE, WHEEL) }.forEach {
            restored.setFullPlayerStyle(it)
            assertEquals(it, UserPreferencesRepository(context).fullPlayerStyleStream.first())
        }
        restored.setFullPlayerStyle("unknown")
        assertEquals(FullPlayerStyle.STANDARD, restored.fullPlayerStyleStream.first())
    }

    @Test
    fun fullPlayerBackupCacheHydratesMissingValuesButCannotOverrideStoredChoice() = runTest {
        repository.setFullPlayerStyle(FullPlayerStyle.BUNPOD)
        context.userPreferencesDataStore.edit { it.remove(Keys.FULL_PLAYER_STYLE) }
        repository.hydrateMissingDataStoreFromFastCache()
        assertEquals(FullPlayerStyle.BUNPOD, repository.fullPlayerStyleStream.first())
        context.userPreferencesDataStore.edit { it[Keys.FULL_PLAYER_STYLE] = FullPlayerStyle.STANDARD }
        repository.hydrateMissingDataStoreFromFastCache()
        assertEquals(FullPlayerStyle.STANDARD, repository.fullPlayerStyleStream.first())
    }

    @Test
    fun regionDefaultsToUsForUnsupportedLocale() = runTest {
        assertEquals("us", repository.regionStream.first())
    }

    @Test
    @Config(qualifiers = "en-rIN")
    fun regionFollowsThePhoneCountryWhenABareAppLanguageReplacesTheDefaultLocale() = runTest {
        // Android 13+ applies a picked App language ("es") as the process default, without a country.
        val saved = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("es"))
            assertEquals("in", repository.regionStream.first())
        } finally {
            java.util.Locale.setDefault(saved)
        }
    }

    @Test
    fun setRegionNormalizesAliasesAndDismissesNudge() = runTest {
        repository.setRegion("IND")
        assertEquals("in", repository.regionStream.first())
        assertTrue(repository.hasDismissedRegionNudgeStream.first())

        repository.setRegion("UK")
        assertEquals("gb", repository.regionStream.first())
    }

    @Test
    fun dismissRegionNudgeSetsFlag() = runTest {
        assertFalse(repository.hasDismissedRegionNudgeStream.first())
        repository.dismissRegionNudge()
        assertTrue(repository.hasDismissedRegionNudgeStream.first())
    }

    @Test
    fun dismissExploreRegionNudgeSetsFlag() = runTest {
        assertFalse(repository.hasDismissedExploreRegionNudgeStream.first())
        repository.dismissExploreRegionNudge()
        assertTrue(repository.hasDismissedExploreRegionNudgeStream.first())
    }

    @Test
    fun dismissHomeImportBannerSetsFlag() = runTest {
        assertFalse(repository.hasDismissedHomeImportBannerStream.first())
        repository.dismissHomeImportBanner()
        assertTrue(repository.hasDismissedHomeImportBannerStream.first())
    }

    @Test
    fun wasInitialRegionMatchIsWriteOnce() = runTest {
        assertNull(repository.wasInitialRegionMatchStream.first())
        repository.setWasInitialRegionMatch(true)
        assertEquals(true, repository.wasInitialRegionMatchStream.first())
        // Second write is ignored because the value was already set.
        repository.setWasInitialRegionMatch(false)
        assertEquals(true, repository.wasInitialRegionMatchStream.first())
    }

    // ---- Briefing ----

    @Test
    fun briefingDismissDateRoundTrips() = runTest {
        assertEquals("", repository.briefingDismissedDate.first())
        repository.dismissBriefing("2026-07-19")
        assertEquals("2026-07-19", repository.briefingDismissedDate.first())
    }

    @Test
    fun briefingDismissForeverRoundTrips() = runTest {
        assertFalse(repository.briefingDismissedForever.first())
        repository.dismissBriefingForever()
        assertTrue(repository.briefingDismissedForever.first())
    }

    // ---- Theme ----

    @Test
    fun themeDefaultsMatchDocumentedValues() = runTest {
        assertEquals("system", repository.themeConfigStream.first())
        assertEquals(false, repository.useDynamicColorStream.first())
        assertEquals("violet", repository.themeBrandStream.first())
        assertEquals("classic_dynamic", repository.surfaceStyleStream.first())
    }

    @Test
    fun setThemeConfigUpdatesStreamAndSyncCache() = runTest {
        repository.setThemeConfig("dark")
        assertEquals("dark", repository.themeConfigStream.first())
        assertEquals("dark", repository.cachedThemeConfig)
    }

    @Test
    fun setUseDynamicColorUpdatesStreamAndCache() = runTest {
        repository.setUseDynamicColor(true)
        assertTrue(repository.useDynamicColorStream.first())
        assertTrue(repository.cachedUseDynamicColor)
    }

    @Test
    fun setThemeBrandAndSurfaceStyleUpdateCaches() = runTest {
        repository.setThemeBrand("emerald")
        repository.setSurfaceStyle("frosted")
        assertEquals("emerald", repository.themeBrandStream.first())
        assertEquals("emerald", repository.cachedThemeBrand)
        assertEquals("frosted", repository.surfaceStyleStream.first())
        assertEquals("frosted", repository.cachedSurfaceStyle)
    }

    @Test
    fun completeThemePresetSurvivesRecreationAndPreservesOtherChoices() = runTest {
        repository.setThemeConfig("light")
        repository.setUseDynamicColor(true)
        repository.setFontRoundness("soft")
        repository.setNavigationStyle("classic")

        repository.setThemePreset("preset:moss")

        val stored = context.userPreferencesDataStore.data.first()
        assertEquals("preset:moss", stored[Keys.SURFACE_STYLE])
        assertEquals("preset:moss", stored[Keys.THEME_BRAND])
        assertEquals(false, stored[Keys.USE_DYNAMIC_COLOR])
        val restored = UserPreferencesRepository(context)
        assertEquals("preset:moss", restored.surfaceStyleStream.first())
        assertEquals("preset:moss", restored.themeBrandStream.first())
        assertFalse(restored.useDynamicColorStream.first())
        assertEquals("preset:moss", restored.cachedSurfaceStyle)
        assertEquals("preset:moss", restored.cachedThemeBrand)
        assertFalse(restored.cachedUseDynamicColor)
        assertEquals("light", restored.themeConfigStream.first())
        assertEquals("soft", restored.fontRoundnessStream.first())
        assertEquals("classic", restored.navigationStyleStream.first())

        restored.setThemeBrand("emerald")
        assertEquals("preset:moss", restored.surfaceStyleStream.first())
        restored.setThemePreset("preset:ink")
        assertEquals("preset:ink", restored.themeBrandStream.first())
        assertEquals("preset:ink", restored.surfaceStyleStream.first())
    }

    @Test
    fun setFontRoundnessUpdatesStreamAndCache() = runTest {
        repository.setFontRoundness("round")
        assertEquals("round", repository.fontRoundnessStream.first())
        assertEquals("round", repository.cachedFontRoundness)

        repository.setFontRoundness("CRISP")
        assertEquals("crisp", repository.fontRoundnessStream.first())
        assertEquals("crisp", repository.cachedFontRoundness)

        repository.setFontRoundness("unknown")
        assertEquals("round", repository.fontRoundnessStream.first())
        assertEquals("round", repository.cachedFontRoundness)
    }

    @Test
    fun openAppToDefaultsToHomeAndMirrorsFastCache() = runTest {
        assertEquals(OpenAppTo.HOME, repository.openAppToStream.first())
        assertEquals(OpenAppTo.HOME, repository.cachedOpenAppTo)

        repository.setOpenAppTo(OpenAppTo.SUBSCRIPTIONS)
        assertEquals(OpenAppTo.SUBSCRIPTIONS, repository.openAppToStream.first())
        assertEquals(OpenAppTo.SUBSCRIPTIONS, repository.cachedOpenAppTo)

        repository.setOpenAppTo(OpenAppTo.DOWNLOADS)
        assertEquals(OpenAppTo.DOWNLOADS, repository.openAppToStream.first())
        assertEquals(OpenAppTo.DOWNLOADS, repository.cachedOpenAppTo)

        repository.setOpenAppTo("unsupported")
        assertEquals(OpenAppTo.HOME, repository.openAppToStream.first())
        assertEquals(OpenAppTo.HOME, repository.cachedOpenAppTo)
    }

    @Test
    fun exploreAndSubscriptionsDefaultTabsPersistAndSanitize() = runTest {
        assertEquals(ExploreDefaultTab.FOR_YOU, repository.exploreDefaultTabStream.first())
        assertEquals(SubscriptionsDefaultTab.SHOWS, repository.subscriptionsDefaultTabStream.first())

        repository.setExploreDefaultTab(ExploreDefaultTab.TOP)
        assertEquals(ExploreDefaultTab.TOP, repository.exploreDefaultTabStream.first())
        assertEquals(ExploreDefaultTab.TOP, repository.cachedExploreDefaultTab)
        repository.setExploreDefaultTab("unknown")
        assertEquals(ExploreDefaultTab.FOR_YOU, repository.exploreDefaultTabStream.first())

        repository.setSubscriptionsDefaultTab(SubscriptionsDefaultTab.NEW_EPISODES)
        assertEquals(SubscriptionsDefaultTab.NEW_EPISODES, repository.subscriptionsDefaultTabStream.first())
        assertEquals(SubscriptionsDefaultTab.NEW_EPISODES, repository.cachedSubscriptionsDefaultTab)
        repository.setSubscriptionsDefaultTab("unknown")
        assertEquals(SubscriptionsDefaultTab.SHOWS, repository.subscriptionsDefaultTabStream.first())

        assertEquals(SubscriptionsTabStyle.TOP, repository.subscriptionsTabStyleStream.first())
        repository.setSubscriptionsTabStyle(SubscriptionsTabStyle.FLOATING)
        assertEquals(SubscriptionsTabStyle.FLOATING, repository.subscriptionsTabStyleStream.first())
        assertEquals(SubscriptionsTabStyle.FLOATING, repository.cachedSubscriptionsTabStyle)
        repository.setSubscriptionsTabStyle("unknown")
        assertEquals(SubscriptionsTabStyle.TOP, repository.subscriptionsTabStyleStream.first())
    }

    @Test
    fun cachedGettersReturnDefaultsBeforeAnyWrite() {
        assertEquals("system", repository.cachedThemeConfig)
        assertEquals("classic_dynamic", repository.cachedSurfaceStyle)
        assertEquals("violet", repository.cachedThemeBrand)
        assertEquals("round", repository.cachedFontRoundness)
        assertEquals(OpenAppTo.HOME, repository.cachedOpenAppTo)
        assertEquals(ExploreDefaultTab.FOR_YOU, repository.cachedExploreDefaultTab)
        assertEquals(SubscriptionsDefaultTab.SHOWS, repository.cachedSubscriptionsDefaultTab)
        assertEquals(SubscriptionsTabStyle.TOP, repository.cachedSubscriptionsTabStyle)
        assertFalse(repository.cachedUseDynamicColor)
    }

    // ---- Sorting ----

    @Test
    fun subscriptionSortDefaultsToSmartRank() = runTest {
        assertEquals("SmartRank", repository.subscriptionSortStream.first())
        repository.setSubscriptionSort("Alphabetical")
        assertEquals("Alphabetical", repository.subscriptionSortStream.first())
    }

    @Test
    fun libraryShowOrderDefaultsToSmartAndIgnoresUnknownValues() = runTest {
        assertEquals(LibraryShowOrder.SMART, repository.libraryShowOrderStream.first())
        repository.setLibraryShowOrder(LibraryShowOrder.LATEST)
        assertEquals(LibraryShowOrder.LATEST, repository.libraryShowOrderStream.first())
        // Another setting: the Subscriptions page keeps its own sort.
        assertEquals("SmartRank", repository.subscriptionSortStream.first())
        repository.setLibraryShowOrder("from-a-newer-version")
        assertEquals(LibraryShowOrder.SMART, repository.libraryShowOrderStream.first())
    }

    @Test
    fun subscriptionManualOrderAndPinsRoundTrip() = runTest {
        assertEquals(emptyList<String>(), repository.subscriptionManualOrderStream.first())
        assertEquals(emptyList<String>(), repository.homePinnedPodcastIdsStream.first())

        repository.setSubscriptionManualOrder(listOf("a", "rss:https://feeds.example/x.xml"))
        repository.setHomePinnedPodcastIds(listOf("p1", "p2", "p3", "p4", "p5", "p6"))

        assertEquals(
            listOf("a", "rss:https://feeds.example/x.xml"),
            repository.subscriptionManualOrderStream.first(),
        )
        assertEquals(listOf("p1", "p2", "p3", "p4", "p5"), repository.homePinnedPodcastIdsStream.first())
    }

    @Test
    fun subscriptionFolderManualOrderRoundTrip() = runTest {
        assertEquals(emptyList<String>(), repository.subscriptionFolderManualOrderStream.first())

        repository.setSubscriptionFolderManualOrder(listOf("folder-1", "folder-2", "folder-3"))
        assertEquals(
            listOf("folder-1", "folder-2", "folder-3"),
            repository.subscriptionFolderManualOrderStream.first(),
        )
    }

    @Test
    fun homeMixModeDefaultsPersistsAndSanitizes() = runTest {
        assertEquals("daily", repository.homeMixModeStream.first())

        repository.setHomeMixMode("offline")
        assertEquals("offline", repository.homeMixModeStream.first())

        repository.setHomeMixMode("unsupported")
        assertEquals("daily", repository.homeMixModeStream.first())
    }

    @Test
    fun removePodcastIdFromManualOrderAndPinsDropsMatchingIds() = runTest {
        repository.setSubscriptionManualOrder(listOf("keep", "gone"))
        repository.setHomePinnedPodcastIds(listOf("gone", "pin"))

        repository.removePodcastIdFromManualOrderAndPins("gone")

        assertEquals(listOf("keep"), repository.subscriptionManualOrderStream.first())
        assertEquals(listOf("pin"), repository.homePinnedPodcastIdsStream.first())
    }

    @Test
    fun podcastIdRepairJournalsAndAtomicallyMovesIdKeyedPreferences() = runTest {
        val oldId = "rss:old"
        val newId = "42"
        repository.setSubscriptionManualOrder(listOf("keep", oldId, newId))
        repository.setHomePinnedPodcastIds(listOf(oldId, "pin"))
        repository.setOverriddenRecPodcastId(oldId)
        repository.setLastSeenEpisodeId(oldId, "-9")

        repository.beginPodcastIdRepair(oldId, newId)
        assertEquals(PendingPodcastIdRepair(oldId, newId), repository.pendingPodcastIdRepair())

        repository.finishPodcastIdRepair(oldId, newId)

        assertEquals(listOf("keep", newId), repository.subscriptionManualOrderStream.first())
        assertEquals(listOf(newId, "pin"), repository.homePinnedPodcastIdsStream.first())
        assertEquals(newId, repository.overriddenRecPodcastIdStream.first())
        assertEquals(mapOf(newId to "-9"), repository.lastSeenEpisodesStream.first())
        assertNull(repository.pendingPodcastIdRepair())
    }

    @Test
    fun finishPodcastIdRepairIgnoresMismatchedJournal() = runTest {
        val oldId = "rss:old"
        repository.setSubscriptionManualOrder(listOf(oldId, "keep"))
        repository.beginPodcastIdRepair(oldId, "42")

        repository.finishPodcastIdRepair(oldId, "99")

        assertEquals(listOf(oldId, "keep"), repository.subscriptionManualOrderStream.first())
        assertEquals(PendingPodcastIdRepair(oldId, "42"), repository.pendingPodcastIdRepair())
    }

    @Test
    fun cancelPodcastIdRepairClearsOnlyMatchingJournal() = runTest {
        val oldId = "rss:old"
        repository.beginPodcastIdRepair(oldId, "42")
        repository.cancelPodcastIdRepair(oldId, "99")
        assertEquals(PendingPodcastIdRepair(oldId, "42"), repository.pendingPodcastIdRepair())

        repository.cancelPodcastIdRepair(oldId, "42")
        assertNull(repository.pendingPodcastIdRepair())
    }

    @Test
    fun legacyRssRepairVersionOnlyMovesForward() = runTest {
        assertEquals(0, repository.legacyRssRepairVersion())
        repository.markLegacyRssRepairVersion(2)
        repository.markLegacyRssRepairVersion(1)
        assertEquals(2, repository.legacyRssRepairVersion())
    }

    @Test
    fun toggleHomePinnedPodcastIdPinsUnpinsAndLeavesListAtCapacity() = runTest {
        assertEquals(
            HomePinnedShows.ToggleResult.Pinned,
            repository.toggleHomePinnedPodcastId("a"),
        )
        assertEquals(listOf("a"), repository.homePinnedPodcastIdsStream.first())

        assertEquals(
            HomePinnedShows.ToggleResult.Unpinned,
            repository.toggleHomePinnedPodcastId("a"),
        )
        assertEquals(emptyList<String>(), repository.homePinnedPodcastIdsStream.first())

        repository.setHomePinnedPodcastIds(listOf("1", "2", "3", "4", "5"))
        assertEquals(
            HomePinnedShows.ToggleResult.AtCapacity,
            repository.toggleHomePinnedPodcastId("6"),
        )
        assertEquals(
            listOf("1", "2", "3", "4", "5"),
            repository.homePinnedPodcastIdsStream.first(),
        )
    }

    @Test
    fun latestEpisodesSortDefaultsToSmart() = runTest {
        assertTrue(repository.latestEpisodesSortUseSmartStream.first())
        repository.setLatestEpisodesSortUseSmart(false)
        assertFalse(repository.latestEpisodesSortUseSmartStream.first())
    }

    // ---- Playback speed & skip bounds ----

    @Test
    fun miniPlayerSeekButtonsAreOptInAndPersistAcrossRepositoryRecreation() = runTest {
        assertFalse(repository.miniPlayerSeekButtonsEnabledStream.first())
        repository.setMiniPlayerSeekButtonsEnabled(true)
        assertTrue(UserPreferencesRepository(context).miniPlayerSeekButtonsEnabledStream.first())
        repository.setMiniPlayerSeekButtonsEnabled(false)
        assertFalse(UserPreferencesRepository(context).miniPlayerSeekButtonsEnabledStream.first())
    }

    @Test
    fun hidingMiniPlayerSeekButtonsPreservesGlobalSeekDurations() = runTest {
        repository.setSeekBackwardMs(20_000L)
        repository.setSeekForwardMs(45_000L)
        repository.setMiniPlayerSeekButtonsEnabled(true)
        repository.setMiniPlayerSeekButtonsEnabled(false)
        assertEquals(20_000L, repository.seekBackwardMsStream.first())
        assertEquals(45_000L, repository.seekForwardMsStream.first())
    }

    @Test
    fun playbackSpeedDefaultsToOne() = runTest {
        assertEquals(1.0f, repository.playbackSpeedStream.first(), 0.0f)
        repository.setPlaybackSpeed(1.75f)
        assertEquals(1.75f, repository.playbackSpeedStream.first(), 0.0f)
    }

    @Test
    fun skipBoundsUseDefaultsAndSanitizeWrites() = runTest {
        assertEquals(PlaybackSkipBounds.DEFAULT_SKIP_BEGINNING_MS, repository.skipBeginningMsStream.first())
        assertEquals(PlaybackSkipBounds.DEFAULT_SKIP_ENDING_MS, repository.skipEndingMsStream.first())
        assertEquals(PlaybackSkipBounds.DEFAULT_SEEK_BACKWARD_MS, repository.seekBackwardMsStream.first())
        assertEquals(PlaybackSkipBounds.DEFAULT_SEEK_FORWARD_MS, repository.seekForwardMsStream.first())

        repository.setSkipBeginningMs(-5_000L)
        assertEquals(0L, repository.skipBeginningMsStream.first())

        repository.setSkipEndingMs(999_999_999L)
        assertEquals(PlaybackSkipBounds.MAX_TRIM_MS, repository.skipEndingMsStream.first())

        repository.setSeekBackwardMs(1L)
        assertEquals(PlaybackSkipBounds.MIN_SEEK_MS, repository.seekBackwardMsStream.first())

        repository.setSeekForwardMs(999_999_999L)
        assertEquals(PlaybackSkipBounds.MAX_SEEK_MS, repository.seekForwardMsStream.first())

        // Rewind on resume: 30 s by default, 0 turns it off, and writes snap to 5-second steps up to a minute.
        assertEquals(30_000L, repository.rewindOnResumeMsStream.first())
        repository.setRewindOnResumeMs(0L)
        assertEquals(0L, repository.rewindOnResumeMsStream.first())
        repository.setRewindOnResumeMs(13_000L)
        assertEquals(15_000L, repository.rewindOnResumeMsStream.first())
        repository.setRewindOnResumeMs(999_999L)
        assertEquals(60_000L, repository.rewindOnResumeMsStream.first())
        repository.setRewindOnResumeMs(-1L)
        assertEquals(0L, repository.rewindOnResumeMsStream.first())
    }

    @Test
    fun skipBehaviorDefaultsToJustSkip() = runTest {
        assertEquals("just_skip", repository.skipBehaviorStream.first())
        repository.setSkipBehavior("skip_silence")
        assertEquals("skip_silence", repository.skipBehaviorStream.first())
    }

    // ---- Tooltips & first-play ----

    @Test
    fun tooltipFlagsDefaultFalseAndMarkSeen() = runTest {
        assertFalse(repository.hasSeenSwipeDismissTip.first())
        assertFalse(repository.hasSeenTitleTapTip.first())
        assertFalse(repository.hasSeenSwipeMinimizeTip.first())
        assertFalse(repository.hasSeenMarkPlayedTip.first())
        assertFalse(repository.hasSeenListeningHistoryTrackingNotice.first())

        repository.markSwipeDismissTipSeen()
        repository.markTitleTapTipSeen()
        repository.markSwipeMinimizeTipSeen()
        repository.markMarkPlayedTipSeen()
        repository.markListeningHistoryTrackingNoticeSeen()

        assertTrue(repository.hasSeenSwipeDismissTip.first())
        assertTrue(repository.hasSeenTitleTapTip.first())
        assertTrue(repository.hasSeenSwipeMinimizeTip.first())
        assertTrue(repository.hasSeenMarkPlayedTip.first())
        assertTrue(repository.hasSeenListeningHistoryTrackingNotice.first())
    }

    @Test
    fun firstPlayLoggedFlag() = runTest {
        assertFalse(repository.hasLoggedFirstPlay.first())
        repository.markFirstPlayLogged()
        assertTrue(repository.hasLoggedFirstPlay.first())
    }

    @Test
    fun dismissedFeatureVersionRoundTrips() = runTest {
        assertEquals("", repository.dismissedFeatureVersion.first())
        repository.dismissFeatureAnnouncement("2.5.0")
        assertEquals("2.5.0", repository.dismissedFeatureVersion.first())
    }

    @Test
    fun engagementCooldownElapsedByDefaultThenResets() = runTest {
        assertTrue(repository.isEngagementCooldownElapsed())
        repository.recordEngagementPromptShown()
        assertFalse(repository.isEngagementCooldownElapsed())
    }

    @Test
    fun npsScoreRoundTrips() = runTest {
        assertNull(repository.npsLastScore())
        repository.setNpsLastScore(9)
        assertEquals(9, repository.npsLastScore())
    }

    // ---- NPS survey ----

    @Test
    fun npsSurveyFiredLifecycle() = runTest {
        assertFalse(repository.hasNpsSurveyFired())
        repository.markNpsSurveyFired()
        assertTrue(repository.hasNpsSurveyFired())
    }

    // ---- Hide-completed toggles ----

    @Test
    fun hideCompletedDefaults() = runTest {
        assertTrue(repository.hideCompletedInFeedsStream.first())
        assertFalse(repository.hideCompletedInShowDetailsStream.first())
        assertTrue(repository.hideCompletedInHomeStream.first())
        assertTrue(repository.hideCompletedInSubsStream.first())

        repository.setHideCompletedInFeeds(false)
        repository.setHideCompletedInShowDetails(true)
        repository.setHideCompletedInHome(false)
        repository.setHideCompletedInSubs(false)

        assertFalse(repository.hideCompletedInFeedsStream.first())
        assertTrue(repository.hideCompletedInShowDetailsStream.first())
        assertFalse(repository.hideCompletedInHomeStream.first())
        assertFalse(repository.hideCompletedInSubsStream.first())
    }

    @Test
    fun restartForgottenEpisodesDefaultsOnAndPersists() = runTest {
        assertTrue(repository.restartForgottenEpisodesStream.first())
        repository.setRestartForgottenEpisodes(false)
        assertFalse(repository.restartForgottenEpisodesStream.first())
        repository.setRestartForgottenEpisodes(true)
        assertTrue(repository.restartForgottenEpisodesStream.first())
    }

    @Test
    fun sameShowQueueOnlyDefaultsOffAndPersists() = runTest {
        assertFalse(repository.sameShowQueueOnlyStream.first())
        repository.setSameShowQueueOnly(true)
        assertTrue(repository.sameShowQueueOnlyStream.first())
        repository.setSameShowQueueOnly(false)
        assertFalse(repository.sameShowQueueOnlyStream.first())
    }

    @Test
    fun closePlayerAtQueueEndDefaultsOffAndPersists() = runTest {
        assertFalse(repository.closePlayerAtQueueEndStream.first())
        repository.setClosePlayerAtQueueEnd(true)
        assertTrue(repository.closePlayerAtQueueEndStream.first())
        repository.setClosePlayerAtQueueEnd(false)
        assertFalse(repository.closePlayerAtQueueEndStream.first())
    }

    @Test
    fun homeShortcutsInLibraryDefaultsOffAndPersists() = runTest {
        assertFalse(repository.homeShortcutsInLibraryStream.first())
        repository.setHomeShortcutsInLibrary(true)
        assertTrue(repository.homeShortcutsInLibraryStream.first())
        repository.setHomeShortcutsInLibrary(false)
        assertFalse(repository.homeShortcutsInLibraryStream.first())
    }

    @Test
    fun widgetAppearanceDefaultsToAppAndPersists() = runTest {
        assertEquals(WidgetAppearance.APP, repository.widgetAppearanceStream.first())
        repository.setWidgetAppearance(WidgetAppearance.SYSTEM)
        assertEquals(WidgetAppearance.SYSTEM, repository.widgetAppearanceStream.first())
        assertEquals(WidgetAppearance.SYSTEM, repository.cachedWidgetAppearance)
        repository.setWidgetAppearance("unknown")
        assertEquals(WidgetAppearance.APP, repository.widgetAppearanceStream.first())
    }

    @Test
    fun widgetShowsArtworkDefaultsToWholeCoversAndPersists() = runTest {
        assertEquals(WidgetShowsArtwork.ROUNDED, repository.widgetShowsArtworkStream.first())
        assertEquals(WidgetShowsArtwork.ROUNDED, repository.cachedWidgetShowsArtwork)
        repository.setWidgetShowsArtwork(WidgetShowsArtwork.SHAPES)
        assertEquals(WidgetShowsArtwork.SHAPES, repository.widgetShowsArtworkStream.first())
        // The widget's list factory reads the cache, so it must change with the setting.
        assertEquals(WidgetShowsArtwork.SHAPES, repository.cachedWidgetShowsArtwork)
        repository.setWidgetShowsArtwork("unknown")
        assertEquals(WidgetShowsArtwork.ROUNDED, repository.widgetShowsArtworkStream.first())
        assertEquals(WidgetShowsArtwork.ROUNDED, repository.cachedWidgetShowsArtwork)
    }

    @Test
    fun overriddenRecPodcastIdSetAndClear() = runTest {
        assertNull(repository.overriddenRecPodcastIdStream.first())
        repository.setOverriddenRecPodcastId("pod-1")
        assertEquals("pod-1", repository.overriddenRecPodcastIdStream.first())
        repository.setOverriddenRecPodcastId(null)
        assertNull(repository.overriddenRecPodcastIdStream.first())
    }

    // ---- Smart & auto downloads ----

    @Test
    fun smartDownloadDefaults() = runTest {
        assertFalse(repository.smartDownloadsEnabledStream.first())
        assertEquals(10, repository.smartDownloadsMaxEpisodesStream.first())
        assertEquals(1000L, repository.smartDownloadsStorageBudgetStream.first())
        assertTrue(repository.smartDownloadsWifiOnlyStream.first())
        assertFalse(repository.smartDownloadsChargingOnlyStream.first())
        assertEquals("after_24h", repository.smartDownloadsCleanupRuleStream.first())
        assertEquals(0L, repository.smartDownloadsLastSyncTimeStream.first())
    }

    @Test
    fun smartDownloadSettersRoundTrip() = runTest {
        repository.setSmartDownloadsEnabled(true)
        repository.setSmartDownloadsMaxEpisodes(25)
        repository.setSmartDownloadsStorageBudget(2048L)
        repository.setSmartDownloadsWifiOnly(false)
        repository.setSmartDownloadsChargingOnly(true)
        repository.setSmartDownloadsCleanupRule("never")
        repository.setSmartDownloadsLastSyncTime(123L)

        assertTrue(repository.smartDownloadsEnabledStream.first())
        assertEquals(25, repository.smartDownloadsMaxEpisodesStream.first())
        assertEquals(2048L, repository.smartDownloadsStorageBudgetStream.first())
        assertFalse(repository.smartDownloadsWifiOnlyStream.first())
        assertTrue(repository.smartDownloadsChargingOnlyStream.first())
        assertEquals("never", repository.smartDownloadsCleanupRuleStream.first())
        assertEquals(123L, repository.smartDownloadsLastSyncTimeStream.first())
    }

    @Test
    fun autoDownloadDefaultsAndSetters() = runTest {
        assertTrue(repository.autoDownloadWifiOnlyStream.first())
        assertEquals(2, repository.autoDownloadMaxEpisodesStream.first())
        assertTrue(repository.autoDownloadDeleteCompletedStream.first())

        repository.setAutoDownloadWifiOnly(false)
        repository.setAutoDownloadMaxEpisodes(5)
        repository.setAutoDownloadDeleteCompleted(false)

        assertFalse(repository.autoDownloadWifiOnlyStream.first())
        assertEquals(5, repository.autoDownloadMaxEpisodesStream.first())
        assertFalse(repository.autoDownloadDeleteCompletedStream.first())
    }

    // ---- Last-seen episodes ----

    @Test
    fun lastSeenEpisodesMapSetAndRemove() = runTest {
        assertTrue(repository.lastSeenEpisodesStream.first().isEmpty())

        repository.setLastSeenEpisodeId("pod-1", "ep-1")
        repository.setLastSeenEpisodeId("pod-2", "ep-2")

        val map = repository.lastSeenEpisodesStream.first()
        assertEquals("ep-1", map["pod-1"])
        assertEquals("ep-2", map["pod-2"])

        repository.removeLastSeenEpisodeId("pod-1")
        val after = repository.lastSeenEpisodesStream.first()
        assertNull(after["pod-1"])
        assertEquals("ep-2", after["pod-2"])
    }
}
