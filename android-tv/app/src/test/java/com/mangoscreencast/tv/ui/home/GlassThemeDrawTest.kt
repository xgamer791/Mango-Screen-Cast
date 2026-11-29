package com.mangoscreencast.tv.ui.home

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.widget.FrameLayout
import com.mangoscreencast.tv.ui.PanelGlassDrawable
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Dark glass is the same frost under a smoked veil: much darker than Light's over the same picture. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GlassThemeDrawTest {
    private fun centre(dark: Boolean): Int {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        HomeScreenSettings(activity).dark = dark
        val host = View(activity)
        activity.setContentView(FrameLayout(activity).apply { addView(host, FrameLayout.LayoutParams(400, 400)) })
        host.layout(0, 0, 400, 400)
        val glass = PanelGlassDrawable(host, 20f)
        glass.frost = Bitmap.createBitmap(48, 27, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        glass.setBounds(0, 0, 400, 400)
        val out = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)
        glass.draw(Canvas(out))
        return out.getPixel(200, 200)
    }

    private fun luminance(c: Int) = (Color.red(c) + Color.green(c) + Color.blue(c)) / 3

    @Test
    fun darkIsMuchDarkerThanLightOverTheSameFrost() {
        val light = luminance(centre(dark = false))
        val dark = luminance(centre(dark = true))
        assertTrue("light $light, dark $dark", light - dark > 100)
    }
}
