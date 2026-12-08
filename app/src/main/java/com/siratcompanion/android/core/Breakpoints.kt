package com.siratcompanion.android.core

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration

/**
 * Breakpoint system, ported from `entry/src/main/ets/core/Breakpoints.ets`.
 *
 * Values follow the HarmonyOS / ArkUI GridRow convention so any built-in
 * component that uses the same breakpoints stays in sync:
 *
 * ```
 *   xs  :   0 – 320 dp   (small phones)
 *   sm  : 320 – 600 dp   (phones)
 *   md  : 600 – 840 dp   (small tablets, unfolded foldables)
 *   lg  : 840 – ∞   dp   (large tablets, 2-in-1)
 * ```
 *
 * The source only names the classes and asks ArkUI's GridRow to classify the
 * window. Android has no GridRow, so [forWidth] performs the same classification
 * and [currentBreakpoint] reads the Compose window width.
 */
object Breakpoints {

    const val XS = "xs"
    const val SM = "sm"
    const val MD = "md"
    const val LG = "lg"

    /** True for tablet-class layouts (md or lg). */
    fun isTablet(bp: String): Boolean = bp == MD || bp == LG

    /** True for the widest layouts (lg only). */
    fun isLarge(bp: String): Boolean = bp == LG

    /** True for phone-class layouts (xs or sm). */
    fun isPhone(bp: String): Boolean = bp == XS || bp == SM

    /**
     * Classify a window width in dp into [XS], [SM], [MD] or [LG].
     *
     * Boundaries follow ArkUI: 320 dp is `sm`, 600 dp is `md`, 840 dp is `lg`.
     * A negative width (never produced by the platform) falls into [XS].
     */
    fun forWidth(widthDp: Float): String = when {
        widthDp < 320f -> XS
        widthDp < 600f -> SM
        widthDp < 840f -> MD
        else -> LG
    }

    /** Int overload for `LocalConfiguration.screenWidthDp`. */
    fun forWidth(widthDp: Int): String = forWidth(widthDp.toFloat())

    /**
     * Recommended maximum content width for the current breakpoint.
     *
     * Phone:    no constraint — the page fills the width.
     * Tablet:   720 dp — comfortable reading measure for cards and forms
     *           without stretching edge-to-edge.
     * 2-in-1:   1000 dp — wider measure for desktop windows, still leaves
     *           margins on 1440+ dp displays.
     *
     * The source returns `Number.MAX_SAFE_INTEGER` for phones; Compose has a
     * real "unbounded" value, so this returns [Float.POSITIVE_INFINITY], which
     * `Modifier.widthIn(max = ...dp)` accepts as no constraint.
     */
    fun maxContentWidth(bp: String): Float = when (bp) {
        LG -> 1000f
        MD -> 720f
        else -> Float.POSITIVE_INFINITY
    }
}

/**
 * The current window's breakpoint class ([Breakpoints.XS] … [Breakpoints.LG]).
 *
 * Reading `LocalConfiguration` makes the caller recompose when the window size
 * changes (rotation, fold/unfold, desktop resize).
 *
 * ```kotlin
 * val bp = currentBreakpoint()
 * if (Breakpoints.isTablet(bp)) { ... }
 * ```
 */
@Composable
fun currentBreakpoint(): String =
    Breakpoints.forWidth(LocalConfiguration.current.screenWidthDp)
