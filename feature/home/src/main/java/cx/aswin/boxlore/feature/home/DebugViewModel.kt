package cx.aswin.boxlore.feature.home

// i18n-ignore-file: debug-only screen, not shown to listeners.

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cx.aswin.boxlore.core.catalog.EngagementPromptCoordinator
import cx.aswin.boxlore.core.catalog.SubscriptionRepository
import cx.aswin.boxlore.core.database.PodcastEntity
import cx.aswin.boxlore.core.playback.PlaybackRepository
import cx.aswin.boxlore.core.playback.deleteSession
import cx.aswin.boxlore.core.playback.forceShowSleepPromptForTesting
import cx.aswin.boxlore.core.playback.isDebugSkipSleepWindowEnabled
import cx.aswin.boxlore.core.playback.resetSleepNudgeForTesting
import cx.aswin.boxlore.core.playback.setDebugSkipSleepWindow
import cx.aswin.boxlore.core.playback.setSleepTimer
import cx.aswin.boxlore.core.prefs.BoxcastPrefs
import cx.aswin.boxlore.core.prefs.UserPreferencesRepository
import cx.aswin.boxlore.core.ranking.AdaptiveRankingRepository
import cx.aswin.boxlore.core.ranking.LearnerInspectorSnapshot
import cx.aswin.boxlore.core.ranking.LearningEvent
import cx.aswin.boxlore.core.ranking.LearningEventLog
import cx.aswin.boxlore.core.ranking.RankingShadowDiagnostics
import cx.aswin.boxlore.core.ranking.RankingShadowSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Lightweight ViewModel backing the full-screen debug tools. Deliberately independent from
 * [HomeViewModel] so opening it never triggers the home feed's network/recommendation loads.
 */
class DebugViewModel(
    application: Application,
    private val playbackRepository: PlaybackRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val userPrefs: UserPreferencesRepository,
    private val adaptiveRankingRepository: AdaptiveRankingRepository,
    private val engagementCoordinator: EngagementPromptCoordinator,
    private val campaigns: CampaignDebugAccess? = null,
) : AndroidViewModel(application) {
    val history: Flow<List<DebugHistoryItem>> =
        playbackRepository
            .getRecentHistory()
            .map { history -> history.map { it.toDebugHistoryItem() } }
    val podcasts: Flow<List<PodcastEntity>> = subscriptionRepository.getAllSubscribedPodcasts()

    private val _skipSleepWindow = MutableStateFlow(playbackRepository.isDebugSkipSleepWindowEnabled())
    val skipSleepWindow: StateFlow<Boolean> = _skipSleepWindow.asStateFlow()

    private val _learnerSnapshot = MutableStateFlow<LearnerInspectorSnapshot?>(null)
    val learnerSnapshot: StateFlow<LearnerInspectorSnapshot?> = _learnerSnapshot.asStateFlow()

    private val _learnerLoading = MutableStateFlow(false)
    val learnerLoading: StateFlow<Boolean> = _learnerLoading.asStateFlow()

    /** Live, session-only feed of signals that mutated the ranking model. */
    val learningEvents: StateFlow<List<LearningEvent>> = LearningEventLog.events

    private val boxcastPrefs = BoxcastPrefs(application)

    private val _logEnabled = MutableStateFlow(LearningEventLog.enabled)
    val logEnabled: StateFlow<Boolean> = _logEnabled.asStateFlow()

    private val _shadowDiagnostics = MutableStateFlow<List<RankingShadowSnapshot>>(emptyList())
    val shadowDiagnostics: StateFlow<List<RankingShadowSnapshot>> = _shadowDiagnostics.asStateFlow()

    private val _npsSurveyStatus = MutableStateFlow<String?>(null)
    val npsSurveyStatus: StateFlow<String?> = _npsSurveyStatus.asStateFlow()

    private val _campaign = MutableStateFlow<CampaignDebugReadout?>(null)
    internal val campaign: StateFlow<CampaignDebugReadout?> = _campaign.asStateFlow()

    private val installedAtMs: Long =
        runCatching { application.packageManager.getPackageInfo(application.packageName, 0).firstInstallTime }.getOrDefault(0L)

    init {
        refreshLearnerSnapshot()
        refreshNpsSurveyStatus()
        refreshCampaign()
    }

    fun setLogEnabled(enabled: Boolean) {
        boxcastPrefs.setLearnerLogEnabled(enabled)
        LearningEventLog.configure(enabled)
        _logEnabled.value = enabled
    }

    fun setSkipSleepWindow(enabled: Boolean) {
        playbackRepository.setDebugSkipSleepWindow(enabled)
        _skipSleepWindow.value = enabled
    }

    fun forceSleepPromptNow() {
        playbackRepository.forceShowSleepPromptForTesting()
    }

    fun clearSleepTimer() {
        playbackRepository.setSleepTimer(0)
    }

    fun resetSleepWindowGuard() {
        playbackRepository.resetSleepNudgeForTesting()
    }

    fun deleteHistoryItem(episodeId: String) {
        viewModelScope.launch {
            playbackRepository.deleteSession(episodeId)
        }
    }

    fun resetFeatureFlag() {
        viewModelScope.launch {
            userPrefs.dismissFeatureAnnouncement("")
        }
    }

    fun clearDismissedCuriosities() {
        boxcastPrefs.clearLearnCuriosity()
    }

    fun refreshNpsSurveyStatus() {
        viewModelScope.launch {
            val finished = playbackRepository.getRecentHistory().first().map { it.toHomeListeningHistoryItem() }.countFinishedSince(installedAtMs)
            _npsSurveyStatus.value = npsSurveyDebugStatus(engagementCoordinator.npsSurveyWaitsFor(installedAtMs, finished), finished)
        }
    }

    /** Lets the next finished episode ask the survey again, then shows what else it waits for. */
    fun resetNpsSurveyTiming() {
        viewModelScope.launch {
            engagementCoordinator.resetNpsSurveyForTesting()
            refreshNpsSurveyStatus()
        }
    }

    fun refreshCampaign() {
        val access = campaigns ?: return
        viewModelScope.launch(Dispatchers.IO) {
            _campaign.value = campaignDebugReadout(access.repository().snapshot(), System.currentTimeMillis())
        }
    }

    /** Skips the download delay, finishes pending work and applies a presentation boundary now. */
    fun applyCampaignNow() {
        val access = campaigns?.takeIf { it.canApplyNow } ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val repository = access.repository()
            repository.applyNow()
            _campaign.value = campaignDebugReadout(repository.snapshot(), System.currentTimeMillis())
        }
    }

    fun refreshLearnerSnapshot() {
        viewModelScope.launch {
            _learnerLoading.value = true
            _learnerSnapshot.value =
                runCatching {
                    adaptiveRankingRepository.learnerInspectorSnapshot()
                }.getOrNull()
            _shadowDiagnostics.value =
                runCatching {
                    RankingShadowDiagnostics.snapshots()
                }.getOrDefault(emptyList())
            _learnerLoading.value = false
        }
    }
}
