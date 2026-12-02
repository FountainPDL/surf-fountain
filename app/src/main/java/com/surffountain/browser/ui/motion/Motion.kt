package com.surffountain.browser.ui.motion

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import androidx.compose.ui.composed

/**
 * One place for the app's motion, so every screen moves the same way.
 * Durations stay short (under ~300 ms): long animations are what makes a
 * browser feel sluggish, not the lack of them.
 */
object SfMotion {
    /** Material's "emphasized decelerate" curve: fast start, soft landing. */
    val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    const val SCREEN_MS = 300
    const val FADE_IN_MS = 220
    const val FADE_OUT_MS = 160
}

/** A screen opened from another one: slides in a little from the right and fades in. */
fun screenEnter(): EnterTransition =
    slideInHorizontally(tween(SfMotion.SCREEN_MS, easing = SfMotion.Emphasized)) { it / 5 } +
        fadeIn(tween(SfMotion.FADE_IN_MS))

/** The screen underneath: drifts left slightly while fading. */
fun screenExit(): ExitTransition =
    slideOutHorizontally(tween(SfMotion.SCREEN_MS, easing = SfMotion.Emphasized)) { -it / 10 } +
        fadeOut(tween(SfMotion.FADE_OUT_MS))

/** Coming back: the previous screen drifts in from the left. */
fun screenPopEnter(): EnterTransition =
    slideInHorizontally(tween(SfMotion.SCREEN_MS, easing = SfMotion.Emphasized)) { -it / 10 } +
        fadeIn(tween(SfMotion.FADE_IN_MS))

/** Coming back: the top screen slides off to the right. */
fun screenPopExit(): ExitTransition =
    slideOutHorizontally(tween(SfMotion.SCREEN_MS, easing = SfMotion.Emphasized)) { it / 5 } +
        fadeOut(tween(SfMotion.FADE_OUT_MS))

/**
 * Springy press feedback: the element shrinks a touch while a finger is on
 * it and bounces back on release. Pass the same InteractionSource that the
 * clickable uses.
 */
fun Modifier.pressScale(interactionSource: InteractionSource, pressedScale: Float = 0.94f): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "pressScale"
    )
    this.scale(scale)
}

/**
 * Fades and lifts an element into place, [index] x 45 ms after the first one,
 * so a page's blocks arrive one after another instead of all at once.
 */
fun Modifier.staggeredEntrance(index: Int): Modifier = composed {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay((index * 45L).coerceAtMost(300L))
        progress.animateTo(1f, tween(320, easing = SfMotion.Emphasized))
    }
    this.graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 28.dp.toPx()
    }
}
