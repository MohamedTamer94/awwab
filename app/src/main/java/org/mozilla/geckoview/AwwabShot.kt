package org.mozilla.geckoview

import android.graphics.Bitmap
import android.graphics.Rect

/**
 * Captures part of a page, already shrunk, straight from the engine's compositor (much cheaper than capturing the
 * whole screen). GeckoView's screenshot builder isn't public; this file sits in its package to reach it.
 */
object AwwabShot {
    fun capture(session: GeckoSession, source: Rect, width: Int, height: Int): GeckoResult<Bitmap> =
        GeckoDisplay.ScreenshotBuilder(session).source(source).size(width, height).capture()
}
