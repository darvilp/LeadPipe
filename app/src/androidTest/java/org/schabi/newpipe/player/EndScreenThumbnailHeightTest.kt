package org.schabi.newpipe.player

import android.content.res.Configuration
import android.graphics.Bitmap
import android.util.DisplayMetrics
import android.util.TypedValue
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test

class EndScreenThumbnailHeightTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext.let {
        it.createConfigurationContext(Configuration(it.resources.configuration).apply {
            densityDpi = DisplayMetrics.DENSITY_DEFAULT
            fontScale = 1.5f
        })
    }

    @Test
    fun largeThumbnailLeavesRoomForTheScaledTvAndTabletLabels() {
        val image = Bitmap.createBitmap(1200, 600, Bitmap.Config.ARGB_8888)
        for (labelSp in listOf(16, 15)) {
            val labelPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, labelSp.toFloat(), context.resources.displayMetrics,
            ).toInt()
            val result = scaleEndScreenThumbnail(image, 480f, context, labelSp)
            assertEquals(480 - 85 - labelPx, result.height)
            assertEquals(2 * result.height, result.width)
        }
        assertEquals(480, scaleEndScreenThumbnail(image, 480f, context, null).height)
    }

    @Test
    fun shortThumbnailKeepsItsOriginalDimensions() {
        val image = Bitmap.createBitmap(60, 30, Bitmap.Config.ARGB_8888)
        val result = scaleEndScreenThumbnail(image, 480f, context, 15)
        assertEquals(60, result.width)
        assertEquals(30, result.height)
    }

    @Test
    fun smallWindowStillProducesAValidBitmap() {
        val image = Bitmap.createBitmap(1, 30, Bitmap.Config.ARGB_8888)
        val result = scaleEndScreenThumbnail(image, 90f, context, 16)
        assertEquals(1, result.width)
        assertEquals(1, result.height)
    }
}
