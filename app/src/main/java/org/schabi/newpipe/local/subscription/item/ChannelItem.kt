package org.schabi.newpipe.local.subscription.item

import android.content.Context
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.snackbar.Snackbar
import com.xwray.groupie.GroupieViewHolder
import com.xwray.groupie.Item
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.R
import org.schabi.newpipe.database.subscription.ChannelSettings
import org.schabi.newpipe.database.subscription.ChannelSettingsStore
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.util.Localization
import org.schabi.newpipe.util.OnClickGesture
import org.schabi.newpipe.util.PicassoHelper
import org.schabi.newpipe.util.ThemeHelper

class ChannelItem(
    val infoItem: ChannelInfoItem,
    private val subscriptionId: Long = -1L,
    var itemVersion: ItemVersion = ItemVersion.NORMAL,
    var gesturesListener: OnClickGesture<ChannelInfoItem>? = null,
    val refreshEnabled: Boolean = true,
    val alertsEnabled: Boolean = false
) : Item<GroupieViewHolder>() {
    constructor(settings: ChannelSettings) : this(
        settings.channel.toChannelInfoItem(), settings.channel.uid, ItemVersion.MINI,
        refreshEnabled = settings.refreshEnabled, alertsEnabled = settings.alertsEnabled
    )

    override fun getId(): Long = if (subscriptionId == -1L) super.getId() else subscriptionId

    enum class ItemVersion { NORMAL, MINI, GRID }

    override fun getLayout(): Int = when (itemVersion) {
        ItemVersion.NORMAL -> R.layout.list_channel_item
        ItemVersion.MINI -> R.layout.list_channel_mini_item
        ItemVersion.GRID -> R.layout.list_channel_grid_item
    }

    override fun bind(viewHolder: GroupieViewHolder, position: Int) {
        val itemTitleView = viewHolder.root.findViewById<TextView>(R.id.itemTitleView)
        val itemAdditionalDetails = viewHolder.root.findViewById<TextView>(R.id.itemAdditionalDetails)
        val itemChannelDescriptionView = viewHolder.root.findViewById<TextView>(R.id.itemChannelDescriptionView)
        val itemThumbnailView = viewHolder.root.findViewById<ImageView>(R.id.itemThumbnailView)

        viewHolder.root.findViewById<ImageButton>(R.id.toggle_channel_refresh)?.apply {
            visibility = if (subscriptionId > 0) View.VISIBLE else View.GONE
            setImageResource(if (refreshEnabled) R.drawable.ic_feed_refresh_on else R.drawable.ic_feed_refresh_off)
            setColorFilter(
                if (refreshEnabled) itemAdditionalDetails.textColors.defaultColor
                else ContextCompat.getColor(context, if (ThemeHelper.isLightThemeSelected(context))
                    R.color.dark_youtube_primary_color else R.color.channel_action_dark)
            )
            contentDescription = context.getString(
                if (refreshEnabled) R.string.channel_refresh_pause else R.string.channel_refresh_resume, infoItem.name
            )
            setOnClickListener { changeRefresh(it.rootView) }
        }
        itemTitleView.text = infoItem.name
        itemAdditionalDetails.text = if (refreshEnabled) getDetailLine(viewHolder.root.context)
            else viewHolder.root.context.getString(R.string.channel_refresh_paused)
        if (itemVersion == ItemVersion.NORMAL) {
            itemChannelDescriptionView.text = infoItem.description
        }

        PicassoHelper.loadScaledDownThumbnail(itemThumbnailView.context, infoItem.thumbnailUrl).into(itemThumbnailView)

        gesturesListener?.run {
            viewHolder.root.setOnClickListener { selected(infoItem) }
            viewHolder.root.setOnLongClickListener { held(infoItem); true }
        }
    }

    private fun changeRefresh(root: View, restore: Boolean? = null) {
        val db = NewPipeDatabase.getInstance(root.context)
        val store = ChannelSettingsStore(db)
        // Writes outlive recycled rows and search subscriptions. Room serializes rapid taps.
        db.transactionExecutor.execute {
            val result = runCatching {
                if (restore != null) {
                    store.save(mapOf(subscriptionId to restore), emptyMap())
                    restore
                } else store.toggle(subscriptionId)
            }
            ContextCompat.getMainExecutor(root.context).execute show@{
                if (!root.isAttachedToWindow) return@show
                val enabled = result.getOrElse {
                    Snackbar.make(root, R.string.channel_save_failed, Snackbar.LENGTH_LONG).show()
                    return@show
                } ?: return@show
                if (restore == null) {
                    val message = root.context.getString(
                        if (enabled) R.string.channel_resumed_feedback else R.string.channel_paused_feedback,
                        infoItem.name
                    )
                    Snackbar.make(root, message, Snackbar.LENGTH_LONG)
                        .setAction(R.string.undo) { changeRefresh(root, !enabled) }.show()
                }
            }
        }
    }

    private fun getDetailLine(context: Context): String {
        var details = if (infoItem.subscriberCount >= 0) {
            Localization.shortSubscriberCount(context, infoItem.subscriberCount)
        } else {
            context.getString(R.string.subscribers_count_not_available)
        }

        if (itemVersion == ItemVersion.NORMAL && infoItem.streamCount >= 0) {
            val formattedVideoAmount = Localization.localizeStreamCount(context, infoItem.streamCount)
            details = Localization.concatenateStrings(details, formattedVideoAmount)
        }
        return details
    }

    override fun getSpanSize(spanCount: Int, position: Int): Int {
        return if (itemVersion == ItemVersion.GRID) 1 else spanCount
    }
}
