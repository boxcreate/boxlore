package cx.aswin.boxlore.feature.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cx.aswin.boxlore.core.designsystem.R as DesignR
import cx.aswin.boxlore.core.designsystem.analytics.TrackScreenView
import cx.aswin.boxlore.core.designsystem.components.OptimizedImage
import cx.aswin.boxlore.core.designsystem.components.TopBarUtilityActions
import cx.aswin.boxlore.core.designsystem.layout.BoxloreCardFamily
import cx.aswin.boxlore.core.designsystem.layout.boxloreCardWidth
import cx.aswin.boxlore.core.designsystem.theme.GoogleSansWeight
import cx.aswin.boxlore.core.designsystem.theme.expressiveClickable
import cx.aswin.boxlore.core.model.Podcast
import cx.aswin.boxlore.core.model.artworkUrls

/**
 * Main Library Screen
 */
@Composable
@Suppress("LongParameterList") // One callback per hub section, plus the optional Playlists one.
fun LibraryScreen(
    viewModel: LibraryViewModel,
    entryPoint: String = "bottom_nav",
    onNavigateToLiked: () -> Unit,
    onNavigateToSubscriptions: () -> Unit,
    onNavigateToDownloads: () -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToSettings: () -> Unit = {},
    onNavigateToDebug: () -> Unit = {},
    onFeedbackClick: () -> Unit = {},
    playlists: LibraryPlaylistsCard? = null,
    onPodcastClick: (String) -> Unit = {},
    onFindPodcasts: () -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val homeShortcutsInLibrary by viewModel.homeShortcutsInLibrary.collectAsStateWithLifecycle()
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current

    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                viewModel.trackHubExit()
            } else if (event == androidx.lifecycle.Lifecycle.Event.ON_START) {
                viewModel.onScreenResume()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    TrackScreenView("library") {
        cx.aswin.boxlore.core.analytics.AnalyticsHelper.trackLibraryHubViewed(entryPoint)
    }

    LibraryContent(
        uiState = uiState,
        onNavigateToLiked = {
            viewModel.hubNavigatedTo = "liked"
            onNavigateToLiked()
        },
        onNavigateToSubscriptions = {
            viewModel.hubNavigatedTo = "subscriptions"
            onNavigateToSubscriptions()
        },
        onNavigateToDownloads = {
            viewModel.hubNavigatedTo = "downloads"
            onNavigateToDownloads()
        },
        onNavigateToHistory = {
            viewModel.hubNavigatedTo = "history"
            onNavigateToHistory()
        },
        onPodcastClick = { podcastId ->
            viewModel.hubNavigatedTo = "podcast"
            onPodcastClick(podcastId)
        },
        onFindPodcasts = {
            viewModel.hubNavigatedTo = "explore"
            onFindPodcasts()
        },
        showHomeShortcuts = homeShortcutsInLibrary,
        playlists = playlists?.copy(onClick = {
            viewModel.hubNavigatedTo = "playlists"
            playlists.onClick()
        }),
        onFeedbackClick = {
            cx.aswin.boxlore.core.analytics.AnalyticsHelper
                .trackTopControlbarInteraction("feedback_clicked", "library")
            onFeedbackClick()
        },
        onFeedbackLongClick = {
            cx.aswin.boxlore.core.analytics.AnalyticsHelper
                .trackTopControlbarInteraction("feedback_long_clicked", "library")
        },
        onSettingsClick = {
            cx.aswin.boxlore.core.analytics.AnalyticsHelper
                .trackTopControlbarInteraction("settings_clicked", "library")
            onNavigateToSettings()
        },
        onSettingsLongClick = {
            cx.aswin.boxlore.core.analytics.AnalyticsHelper
                .trackTopControlbarInteraction("avatar_long_clicked", "library")
            onNavigateToDebug()
        },
    )
}

@Composable
@Suppress("LongParameterList") // One callback per hub section.
fun LibraryContent(
    uiState: LibraryUiState,
    onNavigateToLiked: () -> Unit,
    onNavigateToSubscriptions: () -> Unit,
    onNavigateToDownloads: () -> Unit,
    onNavigateToHistory: () -> Unit,
    showHomeShortcuts: Boolean = false,
    onFeedbackClick: () -> Unit = {},
    onFeedbackLongClick: () -> Unit = {},
    onSettingsClick: () -> Unit = {},
    onSettingsLongClick: () -> Unit = {},
    playlists: LibraryPlaylistsCard? = null,
    onPodcastClick: (String) -> Unit = {},
    onFindPodcasts: () -> Unit = {},
) {
    val entrance = rememberLibraryEntrance(ready = uiState is LibraryUiState.Success)

    fun opening(open: () -> Unit): () -> Unit = {
        entrance.onLeave()
        open()
    }
    val destinations = LibraryHubDestinations(
        subscriptions = opening(onNavigateToSubscriptions),
        liked = opening(onNavigateToLiked),
        downloads = opening(onNavigateToDownloads),
        history = opening(onNavigateToHistory),
        show = { podcastId -> opening { onPodcastClick(podcastId) }() },
        findPodcasts = onFindPodcasts,
    )
    val shortcuts: (@Composable () -> Unit)? = if (!showHomeShortcuts) {
        null
    } else {
        {
            TopBarUtilityActions(
                onFeedbackClick = opening(onFeedbackClick),
                onFeedbackLongClick = onFeedbackLongClick,
                onSettingsClick = opening(onSettingsClick),
                onSettingsLongClick = onSettingsLongClick,
                settingsButtonModifier = Modifier.testTag("library_settings_button"),
            )
        }
    }
    // One scroll state for every window, so folding or unfolding keeps the hub where it was.
    val scroll = rememberScrollState()
    if (uiState is LibraryUiState.Error) {
        LibraryHubError(shortcuts)
    } else {
        val loading = stringResource(DesignR.string.play_button_loading)
        LibraryLayersHub(
            content = LibraryHubContent(uiState as? LibraryUiState.Success, playlists?.let { it.copy(onClick = opening(it.onClick)) }),
            scroll = scroll,
            destinations = destinations,
            modifier = if (uiState is LibraryUiState.Loading) Modifier.testTag(LIBRARY_LOADING_TAG).semantics { stateDescription = loading } else Modifier,
            actions = shortcuts,
            reveal = entrance.reveal,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryHubError(shortcuts: (@Composable () -> Unit)?) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = { TopAppBar(title = { Text(stringResource(R.string.library_title)) }, actions = { shortcuts?.invoke() }) },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.library_error_loading))
        }
    }
}

/**
 * Unified Card Style matching ExploreScreen.kt
 * Uses OutlinedCard, specific rounded corners, variable heights.
 */
@Composable
fun LibraryPodcastCard(
    podcast: Podcast,
    isTall: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedCard(
        shape = MaterialTheme.shapes.large, // Matches ExploreScreen
        colors = CardDefaults.outlinedCardColors(containerColor = Color.Transparent),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.boxloreCardWidth(BoxloreCardFamily.Poster)
            .fillMaxWidth()
            .expressiveClickable(onClick = onClick)
    ) {
        Column {
            // Image Container
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isTall) 200.dp else 150.dp) // Staggered heights (Reduced)
            ) {
                OptimizedImage(
                    url = podcast.imageUrl,
                    fallbackUrls = podcast.artworkUrls(),
                    proxyWidth = 400,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp)) // Matches Explore styling
                )

                // Video Badge overlay on image
                if (podcast.medium == "video" || podcast.latestEpisode?.enclosureType?.startsWith("video/") == true) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.55f),
                        modifier = Modifier
                            .padding(8.dp)
                            .align(Alignment.TopEnd)
                    ) {
                        Box(
                            modifier = Modifier.padding(6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Videocam,
                                contentDescription = stringResource(R.string.library_video_badge),
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Text Content with Padding
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = podcast.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = GoogleSansWeight.bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = podcast.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
