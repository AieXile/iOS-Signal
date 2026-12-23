package io.github.aiexile.iossignal

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.nav.core.LocalNavTransitionScope
import top.yukonga.miuix.kmp.nav.gesture.NavBackEvent
import top.yukonga.miuix.kmp.nav.gesture.PredictiveBackHandler
import top.yukonga.miuix.kmp.nav.transition.NavSwipeEdge
import top.yukonga.miuix.kmp.nav.transition.NavTransitionScope

/** Keep the whole page visible under the finger until the row transition takes over. */
internal class BackPreview {
    private class Drag(val scope: NavTransitionScope, val event: NavBackEvent, val startY: Float)
    private var drag by mutableStateOf<Drag?>(null)
    private val easing = CubicBezierEasing(.1f, .1f, 0f, 1f)

    fun reset() { drag = null }

    @Composable
    fun Handler(enabled: Boolean, onBack: () -> Unit) {
        val scope = LocalNavTransitionScope.current
        DisposableEffect(scope) {
            onDispose { if (drag?.scope === scope) reset() }
        }
        PredictiveBackHandler(enabled, onProgress = { events ->
            var startY: Float? = null
            events.collect { event ->
                if (startY == null) startY = event.touchY
                drag = Drag(scope, event, startY)
            }
        }, onCommit = onBack, onCancel = ::reset)
    }

    fun transform(layer: GraphicsLayerScope, radius: Dp) = with(layer) {
        val current = drag ?: return@with
        val event = current.event
        // The exiting entry moves from depth 0 to -1. Remove the outer transform
        // on that same timeline so the final frame coincides with the live row.
        val remaining = (1f + current.scope.relativeDepth).coerceIn(0f, 1f)
        val fraction = easing.transform(event.progress) * remaining
        if (fraction <= 0f) return@with
        scaleX = 1f - .1f * fraction
        scaleY = scaleX
        val direction = when (event.swipeEdge) {
            NavSwipeEdge.Left -> 1f
            NavSwipeEdge.Right -> -1f
            NavSwipeEdge.None -> 0f
        }
        translationX = direction * (size.width * .05f - 8.dp.toPx()).coerceAtLeast(0f) * fraction
        val limit = (size.height * .05f - 8.dp.toPx()).coerceAtLeast(0f)
        translationY = ((event.touchY - current.startY) * .1f).coerceIn(-limit, limit) * fraction
        shape = RoundedCornerShape(maxOf(radius, 28.dp))
        clip = true
    }
}
