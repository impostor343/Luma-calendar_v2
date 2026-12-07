package io.github.impostor343.luma.ui.components

import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.launch

/**
 * Architectural Minimalist Motion System:
 * Zero idle animations; strictly event-driven tactile springs and crisp ease transitions,
 * globally honoring LocalReducedMotion.
 */
object LumaMotion {
    const val TAB_ENTER_MS = 190
    const val TAB_EXIT_MS = 152
    const val SELECTION_MS = 180
    const val FAST_MS = 180
    const val STANDARD_MS = 220
    const val BAR_MS = 360
    const val EMPHASIS_MS = 360
    const val RING_MS = 420
    const val TEXT_FADE_IN_MS = 180
    const val TEXT_FADE_OUT_MS = 140

    const val PRESS_CARD = 0.985f
    const val PRESS_BUTTON = 0.965f
    const val PRESS_DOCK = 0.94f
    const val PRESS_ICON = 0.92f

    val EasingStandard = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    val EasingGentle = FastOutSlowInEasing

    fun pressSpring() = spring<Float>(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessHigh
    )
}

/** Global reduced-motion flag provided at theme root. */
val LocalReducedMotion = compositionLocalOf { false }

@Composable
fun rememberSystemReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            val scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
            scale == 0f
        }.getOrDefault(false)
    }
}

@Composable
fun rememberReducedMotion(): Boolean = LocalReducedMotion.current

/**
 * Restraint-first container wrapper: no staggered entrance pop-in clutter,
 * cleanly preserves API compatibility while keeping layouts instant & architectural.
 */
@Composable
fun LumaEntrance(
    visible: Boolean = true,
    delayMs: Int = 0,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val reduced = rememberReducedMotion()
    if (reduced || delayMs >= 0) {
        if (visible) content()
    }
}

/**
 * Smooth vertical accordion expand/collapse for modules, seasons, day history, and results.
 */
@Composable
fun LumaExpandable(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val reduced = rememberReducedMotion()
    if (reduced) {
        if (visible) content()
    } else {
        AnimatedVisibility(
            visible = visible,
            modifier = modifier,
            enter = fadeIn(
                animationSpec = tween(LumaMotion.FAST_MS, easing = LumaMotion.EasingGentle)
            ) + expandVertically(
                animationSpec = tween(LumaMotion.STANDARD_MS, easing = LumaMotion.EasingStandard)
            ),
            exit = fadeOut(
                animationSpec = tween(LumaMotion.TEXT_FADE_OUT_MS)
            ) + shrinkVertically(
                animationSpec = tween(LumaMotion.FAST_MS, easing = LumaMotion.EasingGentle)
            )
        ) {
            content()
        }
    }
}

/**
 * Crisp inline status/text crossfade (180ms in / 140ms out, 0ms when reduced motion).
 */
@Composable
fun <T> LumaStatusCrossfade(
    targetState: T,
    modifier: Modifier = Modifier,
    label: String = "luma_status_crossfade",
    content: @Composable (T) -> Unit
) {
    val reduced = rememberReducedMotion()
    AnimatedContent(
        targetState = targetState,
        modifier = modifier,
        transitionSpec = {
            if (reduced) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            } else {
                fadeIn(tween(LumaMotion.TEXT_FADE_IN_MS)) togetherWith
                    fadeOut(tween(LumaMotion.TEXT_FADE_OUT_MS))
            }
        },
        label = label
    ) { state ->
        content(state)
    }
}

/**
 * Tactile spring press-scale feedback without consuming clicks.
 * Disabled automatically when LocalReducedMotion is enabled.
 */
fun Modifier.lumaPressScale(
    pressedScale: Float = LumaMotion.PRESS_BUTTON,
    enabled: Boolean = true
): Modifier = composed {
    val reduced = rememberReducedMotion()
    if (reduced || !enabled) return@composed this

    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = LumaMotion.pressSpring(),
        label = "luma_press_scale"
    )

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .pointerInput(enabled) {
            awaitPointerEventScope {
                while (true) {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    waitForUpOrCancellation()
                    pressed = false
                }
            }
        }
}

/**
 * Tactile spring press-scale driven by a shared InteractionSource.
 */
fun Modifier.lumaPressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = LumaMotion.PRESS_BUTTON
): Modifier = composed {
    val reduced = rememberReducedMotion()
    if (reduced) return@composed this

    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = LumaMotion.pressSpring(),
        label = "luma_press_scale_is"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Event-driven interactive mascot physics controller (zero idle motion):
 * On tap -> light haptic + squash (0.88f, 120ms) -> playful hop (-16f..-18f, 145ms)
 * -> subtle tilt (7f, 110ms) -> bouncy spring settle back to rest.
 */
class MascotTapMotionState(
    val scaleY: Animatable<Float, *>,
    val scaleX: Animatable<Float, *>,
    val offsetY: Animatable<Float, *>,
    val rotationZ: Animatable<Float, *>,
    private val triggerFn: () -> Unit
) {
    fun trigger() = triggerFn()
}

@Composable
fun rememberMascotTapMotion(): MascotTapMotionState {
    val reduced = rememberReducedMotion()
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val scaleY = remember { Animatable(1f) }
    val scaleX = remember { Animatable(1f) }
    val offsetY = remember { Animatable(0f) }
    val rotationZ = remember { Animatable(0f) }
    var tiltSign by remember { mutableStateOf(1f) }

    return remember(reduced, haptic, scope) {
        MascotTapMotionState(
            scaleY = scaleY,
            scaleX = scaleX,
            offsetY = offsetY,
            rotationZ = rotationZ,
            triggerFn = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                if (reduced) return@MascotTapMotionState
                val sign = tiltSign
                tiltSign = -tiltSign
                scope.launch {
                    // 1. Anticipation squash (0.88f, 120ms)
                    val squashJob = launch {
                        scaleY.animateTo(0.88f, tween(120, easing = FastOutSlowInEasing))
                    }
                    val widenJob = launch {
                        scaleX.animateTo(1.08f, tween(120, easing = FastOutSlowInEasing))
                    }
                    squashJob.join()
                    widenJob.join()

                    // 2. Playful hop (-18f, 145ms) + stretch + subtle tilt (110ms)
                    val hopJob = launch {
                        offsetY.animateTo(-18f, tween(145, easing = FastOutSlowInEasing))
                    }
                    val stretchYJob = launch {
                        scaleY.animateTo(1.06f, tween(130, easing = FastOutSlowInEasing))
                    }
                    val stretchXJob = launch {
                        scaleX.animateTo(0.95f, tween(130, easing = FastOutSlowInEasing))
                    }
                    val tiltJob = launch {
                        rotationZ.animateTo(7.5f * sign, tween(110, easing = FastOutSlowInEasing))
                    }
                    hopJob.join()
                    stretchYJob.join()
                    stretchXJob.join()
                    tiltJob.join()

                    // 3. Bouncy spring settle back to neutral
                    launch {
                        offsetY.animateTo(
                            0f,
                            spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium
                            )
                        )
                    }
                    launch {
                        scaleY.animateTo(
                            1f,
                            spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium
                            )
                        )
                    }
                    launch {
                        scaleX.animateTo(
                            1f,
                            spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium
                            )
                        )
                    }
                    launch {
                        rotationZ.animateTo(
                            0f,
                            spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium
                            )
                        )
                    }
                }
            }
        )
    }
}
