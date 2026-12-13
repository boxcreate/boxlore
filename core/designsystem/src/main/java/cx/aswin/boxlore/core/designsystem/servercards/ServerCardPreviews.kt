package cx.aswin.boxlore.core.designsystem.servercards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import cx.aswin.boxlore.core.designsystem.theme.BoxLoreTheme
import cx.aswin.boxlore.core.model.ServerCard
import cx.aswin.boxlore.core.model.ServerCardButton
import cx.aswin.boxlore.core.model.ServerCardColor
import cx.aswin.boxlore.core.model.ServerCardImage
import cx.aswin.boxlore.core.model.ServerCardPlace

// Preview samples stand in for the server's words; they are never shown to listeners.
private fun previewCard(color: ServerCardColor, image: Boolean, buttons: Int, dismissible: Boolean = true) = ServerCard(
    id = "yir-2026",
    rev = 1,
    place = ServerCardPlace.HOME_TOP,
    color = color,
    title = "Your year in boxlore is ready", // i18n-ignore
    body = "Two minutes, one story.", // i18n-ignore
    image = ServerCardImage("https://assets.boxlore.in/cards/yir-2026/card.webp", 16f / 9f).takeIf { image },
    buttons = listOf(ServerCardButton("Open", "boxlore://yearinreview"), ServerCardButton("Later", "home")).take(buttons), // i18n-ignore
    dismissible = dismissible,
)

/** Every colour role with words and buttons, and a card that can't be hidden. */
@Preview(widthDp = 380)
@Composable
internal fun ServerCardRolesPreview() {
    BoxLoreTheme(dynamicColor = false) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ServerCardColor.entries.forEach { color -> ServerCardView(previewCard(color, image = false, buttons = 2), calm = false, onButton = {}, onDismiss = {}) }
            ServerCardView(previewCard(ServerCardColor.SURFACE, image = false, buttons = 0, dismissible = false), calm = false, onButton = {}, onDismiss = {})
        }
    }
}

/** A picture card, in a dark theme, and the player's calm card. */
@Preview(widthDp = 380)
@Composable
internal fun ServerCardPicturePreview() {
    BoxLoreTheme(darkTheme = true, dynamicColor = false) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ServerCardView(previewCard(ServerCardColor.TERTIARY, image = true, buttons = 1), calm = false, onButton = {}, onDismiss = {})
            ServerCardView(previewCard(ServerCardColor.PRIMARY, image = true, buttons = 1), calm = true, onButton = {}, onDismiss = {})
        }
    }
}
