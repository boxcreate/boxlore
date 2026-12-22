package cx.aswin.boxlore.core.designsystem.component

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Back from a page with nothing beneath it yet, such as the page the app opened to: the page follows the
 * finger, and [onBack] opens the page it returns to. This wrapper stays around both, so it goes back to rest at
 * the pace of [PageMove.PREVIOUS], which then reads as one move from where the finger let go.
 */
@Composable
fun PredictiveBackWrapper(enabled: Boolean, onBack: () -> Unit, modifier: Modifier = Modifier, backgroundColor: Color = MaterialTheme.colorScheme.surface, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val place = remember { Animatable(0f) }
    PredictiveBackHandler(enabled = enabled) { events ->
        var finish = PageSlide.settleSpec<Float>()
        try {
            events.collect { place.snapTo(it.progress) }
            finish = PageSlide.spec()
            onBack()
        } catch (_: CancellationException) {
            // The swipe was called off, or this handler was disabled as the page left.
        } finally {
            scope.launch { place.animateTo(0f, finish) }
        }
    }
    Box(modifier.fillMaxSize().background(backgroundColor)) {
        Box(Modifier.fillMaxSize().pageSlide(shaded = false) { place.value }) { content() }
    }
}
