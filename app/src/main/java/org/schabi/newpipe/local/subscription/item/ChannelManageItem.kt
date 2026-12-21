package org.schabi.newpipe.local.subscription.item

import android.view.View
import com.xwray.groupie.viewbinding.BindableItem
import org.schabi.newpipe.R
import org.schabi.newpipe.database.feed.model.FeedGroupEntity
import org.schabi.newpipe.databinding.ChannelManageItemBinding
import org.schabi.newpipe.local.feed.notifications.NotificationHelper
import org.schabi.newpipe.local.subscription.ManageChannelsActivity

class ChannelManageItem(private val groupId: Long = FeedGroupEntity.GROUP_ALL_ID) :
    BindableItem<ChannelManageItemBinding>() {
    private var total = 0
    private var active = 0
    private var alerts = 0

    private var query = ""

    fun update(items: List<ChannelItem>, search: String) {
        query = search
        total = items.size
        active = items.count { it.refreshEnabled }
        alerts = items.count { it.refreshEnabled && it.alertsEnabled }
        notifyChanged()
    }

    override fun getLayout() = R.layout.channel_manage_item

    override fun initializeViewBinding(view: View) = ChannelManageItemBinding.bind(view)

    override fun bind(viewBinding: ChannelManageItemBinding, position: Int) {
        val context = viewBinding.root.context
        viewBinding.summary.text = if (NotificationHelper.areNewStreamsNotificationsEnabled(context)) {
            context.getString(R.string.channel_summary_count, active, total, alerts)
        } else {
            context.getString(R.string.channel_summary_off, active, total)
        }
        viewBinding.root.setOnClickListener { ManageChannelsActivity.open(context, groupId, search = query) }
    }
}
