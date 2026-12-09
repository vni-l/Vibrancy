package com.vibrancy.android

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp

@Composable
internal fun Modifier.redirectBlankEditorTaps(
    enabled: Boolean,
    layout: TextLayoutResult?,
    onBlankTap: () -> Unit,
    editing: Boolean = false,
    placeCursor: ((Int) -> Unit)? = null,
): Modifier {
    // Mantém os dados atuais sem reiniciar a detecção no meio de um gesto.
    val currentLayout by rememberUpdatedState(layout)
    val currentAction by rememberUpdatedState(onBlankTap)
    val currentPlacement by rememberUpdatedState(placeCursor)
    if (!enabled) return this
    return pointerInput(editing) {
        val edge = 24.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(pass = PointerEventPass.Initial)
            val lines = currentLayout ?: return@awaitEachGesture
            val point = down.position
            if (lines.lineCount == 0) return@awaitEachGesture
            val line = lines.getLineForVerticalPosition(point.y)
            val left = lines.getLineLeft(line)
            val right = lines.getLineRight(line)
            val below = point.y >= lines.getLineBottom(lines.lineCount - 1)
            val outside = below || point.x < left || point.x > right ||
                lines.getLineStart(line) == lines.getLineEnd(line, visibleEnd = true)
            if (!outside) return@awaitEachGesture
            val near = !below && point.x in (left - edge)..(right + edge)
            // Na leitura, a margem da linha aponta para ela. Durante a edição, todo toque é local.
            val local = editing || near
            if (local && currentPlacement == null) return@awaitEachGesture

            // Leave the down event available for scrolling or a long press.
            // Take the up event before the text field only for a completed blank-area tap.
            val up = waitForUpOrCancellation(PointerEventPass.Initial) ?: return@awaitEachGesture
            if ((up.position - down.position).getDistance() <= viewConfiguration.touchSlop &&
                up.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis
            ) {
                up.consume()
                when {
                    editing && below -> Unit // A tap below the layout has no local insertion point.
                    local -> currentPlacement?.invoke(lines.getOffsetForPosition(point))
                    else -> currentAction()
                }
            }
        }
    }
}
