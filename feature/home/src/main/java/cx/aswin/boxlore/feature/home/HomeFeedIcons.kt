package cx.aswin.boxlore.feature.home

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.HistoryEdu
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SentimentVerySatisfied
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.Work
import androidx.compose.ui.graphics.vector.ImageVector

private val homeEditorialIcons: Map<HomeEditorialIcon, ImageVector> =
    mapOf(
        HomeEditorialIcon.HEADLINES to Icons.AutoMirrored.Rounded.Article,
        HomeEditorialIcon.UPLIFTING to Icons.Rounded.Bolt,
        HomeEditorialIcon.BUSINESS to Icons.Rounded.Work,
        HomeEditorialIcon.SCIENCE to Icons.Rounded.Science,
        HomeEditorialIcon.TECHNOLOGY to Icons.Rounded.Devices,
        HomeEditorialIcon.CREATIVITY to Icons.Rounded.Palette,
        HomeEditorialIcon.COMEDY to Icons.Rounded.SentimentVerySatisfied,
        HomeEditorialIcon.SCREEN to Icons.Rounded.Movie,
        HomeEditorialIcon.SPORTS to Icons.Rounded.SportsSoccer,
        HomeEditorialIcon.TRUE_CRIME to Icons.Rounded.Search,
        HomeEditorialIcon.HISTORY to Icons.Rounded.HistoryEdu,
        HomeEditorialIcon.MYSTERY to Icons.Rounded.NightsStay,
        HomeEditorialIcon.COMMUTE to Icons.Rounded.DirectionsCar,
        HomeEditorialIcon.LEARNING to Icons.Rounded.Psychology,
        HomeEditorialIcon.CONVERSATION to Icons.Rounded.RecordVoiceOver,
        HomeEditorialIcon.EXPLORE to Icons.Rounded.Explore,
    )

internal fun HomeEditorialIcon.toHomeEditorialIcon(): ImageVector = homeEditorialIcons.getValue(this)
