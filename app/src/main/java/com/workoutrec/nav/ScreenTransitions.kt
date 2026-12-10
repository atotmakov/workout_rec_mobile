package com.workoutrec.nav

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut

/**
 * How one screen replaces another. Navigation's own 700 ms cross-fade shows the texts of both
 * screens over each other, which looks like flicker. Tabs switch at once; inside a tab the old
 * screen fades out before the new one fades in.
 */
object ScreenTransitions {
    private const val OUT_MS = 70
    private const val IN_MS = 150

    /** Between screens of one tab; tab switches and leaving setup are instant. */
    fun fades(from: String?, to: String?): Boolean = tabOf(from) != null && tabOf(from) == tabOf(to)

    fun enter(from: String?, to: String?): EnterTransition =
        if (fades(from, to)) fadeIn(tween(IN_MS, delayMillis = OUT_MS)) else EnterTransition.None

    fun exit(from: String?, to: String?): ExitTransition =
        if (fades(from, to)) fadeOut(tween(OUT_MS)) else ExitTransition.None
}
