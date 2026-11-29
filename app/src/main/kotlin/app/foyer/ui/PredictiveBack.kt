package app.foyer.ui

import android.view.RoundedCorner
import androidx.activity.BackEventCompat
import androidx.compose.animation.core.*
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

// Matches Android's cross-activity predictive back physics (AOSP DefaultCrossActivityBackAnimation).
internal val PREDICTIVE_BACK_EASING = CubicBezierEasing(0.1f, 0.1f, 0f, 1f)
internal val PREDICTIVE_BACK_COMMIT_EASING = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
internal const val PREDICTIVE_BACK_MIN_SCALE = 0.85f
internal const val PREDICTIVE_BACK_COMMIT_SCALE_FACTOR = 0.94f
internal const val PREDICTIVE_BACK_ENTER_START_SCALE = 0.90f
internal const val PREDICTIVE_BACK_ENTER_PEAK_SCALE = 0.92f
internal const val PREDICTIVE_BACK_ENTER_START_OFFSET = 0.12f
internal const val PREDICTIVE_BACK_ENTER_PEAK_OFFSET = 0.08f
internal const val PREDICTIVE_BACK_COMMIT_MS = 300
internal const val PREDICTIVE_BACK_CLOSE_FADE_FRACTION = 0.30f
internal const val PREDICTIVE_BACK_MAX_SCRIM_DARK = 0.80f
internal const val PREDICTIVE_BACK_MAX_SCRIM_HOME_DARK = 0.55f
internal const val PREDICTIVE_BACK_MAX_SCRIM_LIGHT = 0.20f
private val PREDICTIVE_BACK_FALLBACK_CORNER = 28.dp
private val PREDICTIVE_BACK_EXIT_SHIFT = 48.dp

internal data class PredictiveBackClosingTransform(
    val scale: Float, val translationX: Float, val translationY: Float,
    val alpha: Float, val cornerRadiusPx: Float, val clip: Boolean,
)

internal data class PredictiveBackEnteringTransform(
    val scale: Float, val translationX: Float, val cornerRadiusPx: Float, val clip: Boolean,
)

internal fun predictiveBackMaxScrim(darkTheme: Boolean, overHome: Boolean): Float = when {
    !darkTheme -> PREDICTIVE_BACK_MAX_SCRIM_LIGHT
    overHome -> PREDICTIVE_BACK_MAX_SCRIM_HOME_DARK
    else -> PREDICTIVE_BACK_MAX_SCRIM_DARK
}

internal fun predictiveBackCornerRadius(
    gestureProgress: Float, committing: Boolean, displayCornerPx: Float, fallbackCornerPx: Float,
): Float {
    val target = maxOf(displayCornerPx, fallbackCornerPx)
    if (committing) return target
    val p = gestureProgress.coerceIn(0f, 1f)
    if (p <= 0f) return 0f
    // Rounded displays peel straight off their bezel; flat displays ramp quickly without popping.
    return lerp(displayCornerPx, target, (p / 0.15f).coerceIn(0f, 1f))
}

internal fun predictiveBackClosingTransform(
    gestureProgress: Float, commitProgress: Float, committing: Boolean, touchYDeltaPx: Float,
    heightPx: Float, exitShiftPx: Float, displayCornerPx: Float, fallbackCornerPx: Float, ltr: Boolean,
): PredictiveBackClosingTransform {
    val p = gestureProgress.coerceIn(0f, 1f)
    if (!committing && p <= 0f) return PredictiveBackClosingTransform(1f, 0f, 0f, 1f, 0f, clip = false)
    val dir = if (ltr) 1f else -1f
    val maxYShift = (heightPx * (1f - PREDICTIVE_BACK_MIN_SCALE) * 0.5f * 0.35f).coerceAtLeast(0f)
    val rawY = (touchYDeltaPx / heightPx.coerceAtLeast(1f)).coerceIn(-1f, 1f)
    val startTy = maxYShift * PREDICTIVE_BACK_EASING.transform(abs(rawY)) * sign(rawY) * p
    val startScale = lerp(1f, PREDICTIVE_BACK_MIN_SCALE, p)
    val corner = predictiveBackCornerRadius(p, committing, displayCornerPx, fallbackCornerPx)
    if (!committing) return PredictiveBackClosingTransform(startScale, 0f, startTy, 1f, corner, clip = corner > 0f)
    val linearC = commitProgress.coerceIn(0f, 1f)
    val c = PREDICTIVE_BACK_COMMIT_EASING.transform(linearC)
    val scale = lerp(startScale, startScale * PREDICTIVE_BACK_COMMIT_SCALE_FACTOR, c)
    val alpha = (1f - linearC / PREDICTIVE_BACK_CLOSE_FADE_FRACTION).coerceIn(0f, 1f)
    return PredictiveBackClosingTransform(scale, dir * exitShiftPx * c, startTy, alpha, corner, clip = corner > 0f)
}

internal fun predictiveBackEnteringTransform(
    gestureProgress: Float, commitProgress: Float, committing: Boolean,
    widthPx: Float, displayCornerPx: Float, fallbackCornerPx: Float, ltr: Boolean,
): PredictiveBackEnteringTransform {
    val p = gestureProgress.coerceIn(0f, 1f)
    if (!committing && p <= 0f) return PredictiveBackEnteringTransform(1f, 0f, 0f, clip = false)
    val dir = if (ltr) 1f else -1f
    val startScale = lerp(PREDICTIVE_BACK_ENTER_START_SCALE, PREDICTIVE_BACK_ENTER_PEAK_SCALE, p)
    val startTx = -dir * widthPx * lerp(PREDICTIVE_BACK_ENTER_START_OFFSET, PREDICTIVE_BACK_ENTER_PEAK_OFFSET, p)
    val corner = maxOf(displayCornerPx, fallbackCornerPx)
    if (!committing) return PredictiveBackEnteringTransform(startScale, startTx, corner, clip = corner > 0f)
    val c = PREDICTIVE_BACK_COMMIT_EASING.transform(commitProgress.coerceIn(0f, 1f))
    val scale = lerp(startScale, 1f, c)
    return PredictiveBackEnteringTransform(scale, lerp(startTx, 0f, c), corner, clip = scale < 0.999f && corner > 0f)
}

internal fun predictiveBackScrimAlpha(
    gestureProgress: Float, commitProgress: Float, committing: Boolean, maxScrimAlpha: Float,
): Float {
    val p = gestureProgress.coerceIn(0f, 1f)
    if (!committing && p <= 0f) return 0f
    val startScrim = maxScrimAlpha * (1f - 0.12f * p)
    if (!committing) return startScrim
    return lerp(startScrim, 0f, PREDICTIVE_BACK_COMMIT_EASING.transform(commitProgress.coerceIn(0f, 1f)))
}

/**
 * Drives pre-commit gesture tracking, cancel spring-back, and post-commit exit settling for
 * a full-screen overlay or subpage without recomposing on animation frames.
 */
@Stable
internal class PredictiveBackState(private val scope: CoroutineScope) {
    val gestureProgress = Animatable(0f)
    val commitProgress = Animatable(0f)
    val touchYDelta = Animatable(0f)
    var committing by mutableStateOf(false)
        private set
    val isActive by derivedStateOf { committing || gestureProgress.value > 0.001f }

    private var cancelJob: Job? = null
    private var commitJob: Job? = null

    suspend fun collect(events: Flow<BackEventCompat>, onCommitted: () -> Unit) {
        cancelJob?.cancel()
        var startY = Float.NaN
        try {
            events.collect { e ->
                if (startY.isNaN()) startY = e.touchY
                gestureProgress.snapTo(PREDICTIVE_BACK_EASING.transform(e.progress.coerceIn(0f, 1f)))
                touchYDelta.snapTo(e.touchY - startY)
            }
            commit(onCommitted)
        } catch (c: CancellationException) {
            cancel()
            throw c
        }
    }

    fun commit(onCommitted: () -> Unit) {
        if (committing) return
        cancelJob?.cancel()
        committing = true
        commitJob = scope.launch {
            commitProgress.snapTo(0f)
            commitProgress.animateTo(1f, tween(PREDICTIVE_BACK_COMMIT_MS, easing = LinearEasing))
            onCommitted()
            committing = false
            gestureProgress.snapTo(0f)
            commitProgress.snapTo(0f)
            touchYDelta.snapTo(0f)
        }
    }

    fun finishImmediately(onCommitted: () -> Unit) {
        cancelJob?.cancel()
        commitJob?.cancel()
        if (committing) onCommitted()
        committing = false
        scope.launch {
            gestureProgress.snapTo(0f)
            commitProgress.snapTo(0f)
            touchYDelta.snapTo(0f)
        }
    }

    private fun cancel() {
        cancelJob?.cancel()
        cancelJob = scope.launch {
            val spec = spring<Float>(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium)
            launch { gestureProgress.animateTo(0f, spec) }
            launch { touchYDelta.animateTo(0f, spec) }
        }
    }
}

@Composable
internal fun rememberPredictiveBackState(): PredictiveBackState {
    val scope = rememberCoroutineScope()
    return remember(scope) { PredictiveBackState(scope) }
}

@Composable
private fun displayCornerRadiusPx(): Float =
    LocalView.current.rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius?.toFloat() ?: 0f

@Composable
internal fun Modifier.predictiveBackClosing(state: PredictiveBackState): Modifier {
    val density = LocalDensity.current
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val displayCornerPx = displayCornerRadiusPx()
    val fallbackCornerPx = with(density) { PREDICTIVE_BACK_FALLBACK_CORNER.toPx() }
    val exitShiftPx = with(density) { PREDICTIVE_BACK_EXIT_SHIFT.toPx() }
    return graphicsLayer {
        val t = predictiveBackClosingTransform(
            state.gestureProgress.value, state.commitProgress.value, state.committing,
            state.touchYDelta.value, size.height, exitShiftPx, displayCornerPx, fallbackCornerPx, ltr,
        )
        scaleX = t.scale; scaleY = t.scale; translationX = t.translationX; translationY = t.translationY; alpha = t.alpha
        if (t.clip) { shape = RoundedCornerShape(t.cornerRadiusPx); clip = true } else clip = false
    }
}

@Composable
internal fun Modifier.predictiveBackEntering(state: PredictiveBackState): Modifier {
    val density = LocalDensity.current
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val displayCornerPx = displayCornerRadiusPx()
    val fallbackCornerPx = with(density) { PREDICTIVE_BACK_FALLBACK_CORNER.toPx() }
    return graphicsLayer {
        val t = predictiveBackEnteringTransform(
            state.gestureProgress.value, state.commitProgress.value, state.committing,
            size.width, displayCornerPx, fallbackCornerPx, ltr,
        )
        scaleX = t.scale; scaleY = t.scale; translationX = t.translationX
        if (t.clip) { shape = RoundedCornerShape(t.cornerRadiusPx); clip = true } else clip = false
    }
}

@Composable
internal fun PredictiveBackScrim(state: PredictiveBackState, overHome: Boolean, modifier: Modifier = Modifier) {
    if (!state.isActive) return
    val maxAlpha = predictiveBackMaxScrim(darkTheme = isSystemInDarkTheme(), overHome = overHome)
    Box(
        modifier.fillMaxSize().drawBehind {
            val alpha = predictiveBackScrimAlpha(
                state.gestureProgress.value, state.commitProgress.value, state.committing, maxAlpha,
            )
            if (alpha > 0f) drawRect(Color.Black, alpha = alpha)
        },
    )
}
