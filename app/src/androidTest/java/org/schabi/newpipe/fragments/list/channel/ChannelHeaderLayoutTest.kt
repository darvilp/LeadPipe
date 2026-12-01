package org.schabi.newpipe.fragments.list.channel

import android.graphics.Rect
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.R
import org.schabi.newpipe.databinding.ChannelHeaderBinding
import kotlin.math.roundToInt

class ChannelHeaderLayoutTest {
    @Test
    fun longTitleFitsBesideVisibleSubscriptionActions() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val title = Rect()
        val actions = Rect()
        instrumentation.runOnMainSync {
            val context = ContextThemeWrapper(instrumentation.targetContext, R.style.LightTheme)
            val header = ChannelHeaderBinding.inflate(LayoutInflater.from(context))
            header.channelTitleView.text = "A very long channel name that cannot fit on one line"
            header.channelSubscribeButton.setText(R.string.subscribed_button_title)
            header.channelSubscribeButton.visibility = View.VISIBLE
            header.channelAddToGroupButton.visibility = View.VISIBLE

            val width = (360 * context.resources.displayMetrics.density).roundToInt()
            header.root.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            header.root.layout(0, 0, width, header.root.measuredHeight)
            header.channelTitleView.getHitRect(title)
            header.channelButtonsLayout.getHitRect(actions)
        }

        assertFalse("Title has no bounds", title.isEmpty)
        assertFalse("Subscription actions have no bounds", actions.isEmpty)
        assertTrue("Title $title overlaps subscription actions $actions", title.right <= actions.left)
    }
}
