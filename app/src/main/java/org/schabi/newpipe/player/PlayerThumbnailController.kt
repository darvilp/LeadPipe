package org.schabi.newpipe.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Drawable
import android.util.Log
import com.squareup.picasso.Picasso
import com.squareup.picasso.Target
import org.schabi.newpipe.R
import org.schabi.newpipe.util.DeviceUtils
import org.schabi.newpipe.util.PicassoHelper

/**
 * Owns the thumbnail of a [Player].
 *
 * The player-owned copy of the current thumbnail, the asynchronous loading through Picasso and the
 * scaling of the end screen thumbnail all live here. [Player] only keeps a delegate getter with
 * the same name, so the media session and the notification are unaffected.
 */
class PlayerThumbnailController(private val player: Player) {

    private var currentThumbnail: Bitmap? = null
    // Picasso keeps weak references to Targets while requests are in flight.
    private var thumbnailTarget: Target? = null

    fun initThumbnail(url: String?) {
        clearThumbnail()
        player.binding.endScreen.setImageBitmap(null)
        if (Player.DEBUG) {
            Log.d(Player.TAG, "Thumbnail - initThumbnail() called with url = ["
                + (url ?: "null") + "]")
        }
        if (url.isNullOrBlank() || !PicassoHelper.getShouldLoadImages()) {
            player.mediaSessionManager?.refreshArtwork()
            return
        }

        val target = object : Target {
            override fun onBitmapLoaded(bitmap: Bitmap, from: Picasso.LoadedFrom) {
                if (thumbnailTarget !== this) return
                thumbnailTarget = null
                if (Player.DEBUG) {
                    Log.d(
                        Player.TAG, "Thumbnail - onLoadingComplete() called with: url = [$url"
                            + "], loadedImage = [$bitmap -> " + bitmap.width + "x"
                            + bitmap.height + "], from = [" + from + "]"
                    )
                }

                // Picasso owns the bitmap passed to Targets and may reuse it for other requests.
                // Keep a player-owned copy because the thumbnail is also retained by the media
                // session and notification after this callback returns.
                currentThumbnail = if (bitmap.isRecycled) {
                    Log.w(Player.TAG, "Ignoring a recycled player thumbnail")
                    null
                } else {
                    bitmap.copy(bitmap.config ?: Bitmap.Config.ARGB_8888, false)
                }
                publishArtwork()
                updateEndScreenThumbnail()
            }

            override fun onBitmapFailed(e: Exception?, errorDrawable: Drawable?) {
                if (thumbnailTarget !== this) return
                thumbnailTarget = null
                Log.e(Player.TAG, "Thumbnail - onBitmapFailed() called with: url = [$url]", e)
                currentThumbnail = null
                publishArtwork()
            }

            override fun onPrepareLoad(placeHolderDrawable: Drawable?) {
                player.mediaSessionManager?.refreshArtwork()
                if (Player.DEBUG) {
                    Log.d(Player.TAG, "Thumbnail - onLoadingStarted() called with: url = [$url]")
                }
            }
        }
        thumbnailTarget = target
        PicassoHelper.loadScaledDownThumbnail(player.context, url, true).into(target)
    }

    fun clearThumbnail() {
        thumbnailTarget?.let(PicassoHelper::cancelRequest)
        thumbnailTarget = null
        currentThumbnail = null
    }

    private fun publishArtwork() {
        player.mediaSessionManager?.refreshArtwork()
        NotificationUtil.getInstance().createNotificationIfNeededAndUpdate(player, false)
    }

    /**
     * Scale the player audio / end screen thumbnail down if necessary.
     *
     * This is necessary when the thumbnail's height is larger than the device's height
     * and thus is enlarging the player's height
     * causing the bottom playback controls to be out of the visible screen.
     */
    fun updateEndScreenThumbnail() {
        val thumbnail = currentThumbnail ?: return

        player.updateScreenSize()
        val labelSizeSp = when {
            player.isFullscreen -> null
            DeviceUtils.isTv(player.context) -> 16
            player.service.isLandscape && DeviceUtils.isTablet(player.context) -> 15
            else -> null
        }
        val endScreenBitmap = scaleEndScreenThumbnail(
            thumbnail, player.screenHeight, player.context, labelSizeSp,
        )

        if (Player.DEBUG) {
            Log.d(
                Player.TAG, "Thumbnail - updateEndScreenThumbnail() called with: "
                    + "currentThumbnail = [$thumbnail], "
                    + thumbnail.width + "x" + thumbnail.height
                    + ", scaled end screen height = " + endScreenBitmap.height
                    + ", scaled end screen width = " + endScreenBitmap.width
            )
        }

        player.binding.endScreen.setImageBitmap(endScreenBitmap)
    }

    fun getThumbnail(): Bitmap? {
        if (currentThumbnail == null) {
            currentThumbnail = BitmapFactory.decodeResource(
                player.context.resources, R.drawable.dummy_thumbnail
            )
        }
        return currentThumbnail
    }
}

internal fun scaleEndScreenThumbnail(
    thumbnail: Bitmap,
    screenHeight: Float,
    context: Context,
    labelSizeSp: Int?,
): Bitmap {
    val videoInfoHeight = labelSizeSp?.let {
        DeviceUtils.dpToPx(85, context) + DeviceUtils.spToPx(it, context)
    } ?: 0
    val height = (screenHeight.toInt() - videoInfoHeight).coerceIn(1, thumbnail.height)
    val width = (thumbnail.width.toLong() * height / thumbnail.height).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(thumbnail, width, height, true)
}
