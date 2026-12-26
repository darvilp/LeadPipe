package org.schabi.newpipe.fragments.detail

import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.appcompat.widget.Toolbar
import androidx.appcompat.widget.TooltipCompat
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.view.ViewCompat
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.bottomsheet.BottomSheetBehavior
import org.schabi.newpipe.R
import org.schabi.newpipe.databinding.FragmentVideoDetailBinding
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.fragments.list.comments.CommentReplyFragment
import org.schabi.newpipe.fragments.list.comments.CommentsFragment
import org.schabi.newpipe.player.Player
import org.schabi.newpipe.player.QueueClearDialog
import org.schabi.newpipe.player.helper.PlayerHelper
import org.schabi.newpipe.util.DeviceUtils
import org.schabi.newpipe.util.NavigationHelper
import org.schabi.newpipe.util.PicassoHelper
import java.lang.ref.WeakReference

/**
 * The bottom sheet holding the detail page, and the mini player bar shown on top of the page
 * while the sheet is collapsed.
 *
 * The sheet itself belongs to the activity: this class only exists while the page has views and
 * removes all of its callbacks in [release].
 */
class MiniPlayerSheetController(
    private val fragment: Fragment,
    private val binding: FragmentVideoDetailBinding,
    private val playerView: DetailPlayerViewHost,
    private val host: Host,
) {
    interface Host {
        val player: Player?
        val currentInfo: StreamInfo?

        /** The last stable state of the sheet, saved by the detail page across recreations. */
        var savedSheetState: Int

        /** The page was swiped away. */
        fun onSheetHidden()

        fun onSheetStateChanged(state: Int)

        fun onPlayPauseClicked()

        fun openUploaderChannel()

        fun returnToActiveItem(): Boolean
    }

    private val activity get() = fragment.requireActivity()
    private val isTv = DeviceUtils.isTv(fragment.requireContext())
    private var returnFocus: WeakReference<View>? = null
    private val overlay get() = binding.overlayLayout
    private val nowPlaying get() = binding.nowPlayingBar
    private var overlayArtwork: String? = null
    private val peekHeight =
        fragment.resources.getDimensionPixelSize(R.dimen.mini_player_height)
    private val behavior: BottomSheetBehavior<FrameLayout> =
        BottomSheetBehavior.from(activity.findViewById(R.id.fragment_player_holder))
    private var pendingLayoutListener: ViewTreeObserver.OnGlobalLayoutListener? = null
    private var returnToActiveItemAfterDrag = false

    private val sheetCallback = object : BottomSheetBehavior.BottomSheetCallback() {
        override fun onStateChanged(bottomSheet: View, newState: Int) = onSheetStateChanged(newState)

        override fun onSlide(bottomSheet: View, slideOffset: Float) =
            setOverlayLook(slideOffset)
    }

    /** Collapses the page when the user opens another page from the detail page. */
    private val backStackListener = FragmentManager.OnBackStackChangedListener {
        val top = activity.supportFragmentManager.fragments.lastOrNull()
            ?: return@OnBackStackChangedListener
        // comments and replies are opened inside the detail page
        if (top !is CommentsFragment && top !is CommentReplyFragment
            && behavior.state == BottomSheetBehavior.STATE_EXPANDED) {
            behavior.state = BottomSheetBehavior.STATE_COLLAPSED
        }
    }

    val state: Int get() = behavior.state

    init {
        rememberFocus()
        val restoredState = sanitizeSheetState(host.savedSheetState)
        host.savedSheetState = restoredState
        // The player may already be in fullscreen when this view is (re)created
        // (e.g. after a rotation while playing fullscreen): keep the drag disabled in that case.
        updateDraggableForFullscreen()
        if (restoredState != BottomSheetBehavior.STATE_HIDDEN) {
            manageSpaceAtTheBottom(false)
            // Set the peek height before the state: the collapsed offset is computed from it.
            behavior.peekHeight = peekHeight
        }
        behavior.state = restoredState
        applyOverlayForState(restoredState)
        syncStateAfterLayout(restoredState)

        behavior.addBottomSheetCallback(sheetCallback)
        activity.supportFragmentManager.addOnBackStackChangedListener(backStackListener)
        setupOverlayClicks()
        binding.detailBottomControls.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
            // Leave the last comment/related row reachable, even with large text or hidden tabs.
            val height = bottom - top
            if (binding.viewPager.paddingBottom != height) {
                binding.viewPager.updatePadding(bottom = height)
            }
        }
        nowPlaying.nowPlayingDetails.setOnClickListener { host.returnToActiveItem() }
        TooltipCompat.setTooltipText(nowPlaying.nowPlayingDetails,
            fragment.getString(R.string.show_stream_details))
        nowPlaying.nowPlayingPlayPause.setOnClickListener {
            host.player?.takeIf { it.isModeSwitchReady && !it.isStopped }?.playPause()
        }
    }

    private fun rememberFocus() {
        if (isTv) {
            activity.findViewById<ViewGroup>(R.id.fragment_holder).findFocus()?.let {
                returnFocus = WeakReference(it)
            }
        }
    }

    fun expand() {
        rememberFocus()
        behavior.state = BottomSheetBehavior.STATE_EXPANDED
    }

    fun hide() {
        behavior.state = BottomSheetBehavior.STATE_HIDDEN
    }

    /**
     * While the player is in fullscreen the sheet drag (which collapses the whole page into the
     * mini player) must never start: a vertical swipe in fullscreen belongs to the player's own
     * gestures. The exception is swipe-down-to-minimize in fullscreen, which is exactly that drag.
     */
    fun updateDraggableForFullscreen() {
        val inFullscreen = host.player?.isFullscreen == true
        val minimizeBySheet = inFullscreen && PlayerHelper.getMinimizeGestureMode(activity) ==
            PlayerHelper.MinimizeGestureMode.MINIMIZE_GESTURE_FULLSCREEN_AND_NON_FULLSCREEN
        behavior.isDraggable = !inFullscreen || minimizeBySheet
    }

    fun updateOverlayData(title: String?, uploader: String?, thumbnailUrl: String?) {
        overlay.overlayTitleTextView.text = title.orEmpty()
        overlay.overlayChannelTextView.text = uploader.orEmpty()
        nowPlaying.nowPlayingTitle.text = title.orEmpty()
        if (overlayArtwork != thumbnailUrl) {
            overlayArtwork = thumbnailUrl
            loadArtwork(overlay.overlayThumbnail)
            if (nowPlaying.root.isVisible) loadArtwork(nowPlaying.nowPlayingThumbnail)
        }
    }

    private fun loadArtwork(view: ImageView) {
        // Loading a browsed header cancels its own image requests. Keep playback artwork separate.
        PicassoHelper.loadScaledDownThumbnail(fragment.context, overlayArtwork)
            .placeholder(R.drawable.dummy_thumbnail_dark)
            .into(view)
    }

    fun setNowPlayingVisible(visible: Boolean) {
        if (nowPlaying.root.isVisible == visible) return
        nowPlaying.root.isVisible = visible
        if (visible) {
            loadArtwork(nowPlaying.nowPlayingThumbnail)
        }
    }

    fun setPlayPauseImage(playing: Boolean) {
        val icon = if (playing) R.drawable.ic_pause else R.drawable.ic_play_arrow
        val action = fragment.getString(if (playing) R.string.pause else R.string.now_playing_resume)
        overlay.overlayPlayPauseButton.setImageResource(icon)
        overlay.overlayPlayPauseButton.contentDescription = action
        nowPlaying.nowPlayingPlayPause.setImageResource(icon)
        nowPlaying.nowPlayingPlayPause.contentDescription = action
    }

    fun setMusicQueue(active: Boolean) {
        overlay.overlayMusicMode.visibility = if (active) View.VISIBLE else View.GONE
    }

    /**
     * For Android TV: moves the focus to the main fragment, or to the player otherwise.
     */
    fun moveFocusToMainFragment(toMain: Boolean) {
        playerView.setupBrightness()
        val mainFragment = activity.findViewById<ViewGroup>(R.id.fragment_holder)
        // Hamburger button steals the focus even under the bottom sheet
        val toolbar = activity.findViewById<Toolbar>(R.id.toolbar)
        val page = fragment.requireView() as ViewGroup
        val collapsed = isTv && toMain && state == BottomSheetBehavior.STATE_COLLAPSED
        if (isTv) {
            // The mini player is a sibling of the detail content inside the sheet.
            // In landscape the related-items column sits outside detailMainContent.
            page.children.filterIsInstance<ViewGroup>().filter { it !== overlay.root }.forEach {
                it.descendantFocusability = if (collapsed) ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    else ViewGroup.FOCUS_AFTER_DESCENDANTS
            }
        }
        if (toMain) {
            mainFragment.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            toolbar.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            page.descendantFocusability = if (collapsed) ViewGroup.FOCUS_AFTER_DESCENDANTS
                else ViewGroup.FOCUS_BLOCK_DESCENDANTS
            val target = returnFocus?.get()
            returnFocus = null
            if (target != null && target.isShown && !toolbar.hasFocus() &&
                !mainFragment.hasFocus() && target.requestFocus()) return
            // Only focus the main fragment if neither it (e.g. search results) nor the toolbar
            // (e.g. the search field) has the focus, see #7490
            if (!mainFragment.hasFocus() && !toolbar.hasFocus()) {
                mainFragment.requestFocus()
            }
        } else {
            rememberFocus()
            mainFragment.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            toolbar.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            page.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            if (!binding.root.hasFocus()) {
                binding.detailThumbnailRootLayout.root.requestFocus()
            }
        }
    }

    fun release() {
        PicassoHelper.cancelRequest(overlay.overlayThumbnail)
        PicassoHelper.cancelRequest(nowPlaying.nowPlayingThumbnail)
        behavior.removeBottomSheetCallback(sheetCallback)
        activity.supportFragmentManager.removeOnBackStackChangedListener(backStackListener)
        pendingLayoutListener?.let {
            binding.root.viewTreeObserver.removeOnGlobalLayoutListener(it)
        }
        pendingLayoutListener = null
    }

    private fun onSheetStateChanged(newState: Int) {
        if (newState == BottomSheetBehavior.STATE_DRAGGING) {
            // A cancelled downward drag on a different video's details must leave it in place.
            returnToActiveItemAfterDrag = host.savedSheetState == BottomSheetBehavior.STATE_COLLAPSED
        }
        host.savedSheetState = newState
        host.onSheetStateChanged(newState)
        val player = host.player
        when (newState) {
            BottomSheetBehavior.STATE_HIDDEN -> {
                returnToActiveItemAfterDrag = false
                moveFocusToMainFragment(true)
                manageSpaceAtTheBottom(true)
                behavior.peekHeight = 0
                host.onSheetHidden()
                applyOverlayForState(newState)
            }
            BottomSheetBehavior.STATE_EXPANDED -> {
                val returnToActiveItem = returnToActiveItemAfterDrag
                returnToActiveItemAfterDrag = false
                if (returnToActiveItem) host.returnToActiveItem()
                moveFocusToMainFragment(false)
                manageSpaceAtTheBottom(false)
                behavior.peekHeight = peekHeight
                // The overlay buttons are on top of the player buttons: disable them
                applyOverlayForState(newState)
                playerView.hideSystemUiIfNeeded()
                if (player != null && player.isPlaying && player.videoPlayerSelected()) {
                    player.startBCPlayer()
                }
            }
            BottomSheetBehavior.STATE_COLLAPSED -> {
                returnToActiveItemAfterDrag = false
                moveFocusToMainFragment(true)
                manageSpaceAtTheBottom(false)
                behavior.peekHeight = peekHeight
                applyOverlayForState(newState)
                if (player != null) {
                    if (player.isFullscreen) {
                        // Minimized by swiping down inside fullscreen: the player view must leave
                        // fullscreen too, otherwise the full-size layout is squeezed into the
                        // mini player. Keep the orientation: rotating back is unwanted.
                        player.exitFullscreenLayoutOnly()
                    }
                    player.closeItemsList()
                    player.pauseBCPlayer()
                }
            }
            BottomSheetBehavior.STATE_DRAGGING, BottomSheetBehavior.STATE_SETTLING -> {
                overlay.root.visibility = View.VISIBLE
                if (player?.isFullscreen == true) {
                    playerView.showSystemUi()
                }
                if (player?.isControlsVisible == true) {
                    player.hideControls(0, 0)
                }
            }
        }
    }

    private fun setupOverlayClicks() {
        val expand = View.OnClickListener {
            if (!host.returnToActiveItem()) {
                expand()
            }
        }
        overlay.overlayThumbnail.setOnClickListener(expand)
        overlay.overlayMetadataLayout.setOnClickListener(expand)
        overlay.overlayButtonsLayout.setOnClickListener(expand)
        val openChannel = View.OnLongClickListener {
            if (host.currentInfo == null) {
                return@OnLongClickListener false
            }
            host.openUploaderChannel()
            true
        }
        overlay.overlayThumbnail.setOnLongClickListener(openChannel)
        overlay.overlayMetadataLayout.setOnLongClickListener(openChannel)
        overlay.overlayPlayPauseButton.setOnClickListener { host.onPlayPauseClicked() }
        overlay.overlayCloseButton.setOnClickListener { hide() }
        overlay.overlayCloseButton.setOnLongClickListener {
            QueueClearDialog.show(activity, { host.player }) {
                if (fragment.view === binding.root && state == BottomSheetBehavior.STATE_COLLAPSED) {
                    hide()
                }
            }
        }
        ViewCompat.replaceAccessibilityAction(overlay.overlayCloseButton,
            AccessibilityActionCompat.ACTION_LONG_CLICK,
            fragment.getString(R.string.play_queue_stop_and_clear)) { view, _ ->
            view.isLongClickable && view.performLongClick()
        }
        TooltipCompat.setTooltipText(overlay.overlayPlayQueueButton,
            fragment.getString(R.string.title_activity_play_queue))
        overlay.overlayPlayQueueButton.setOnClickListener {
            if (host.player != null) {
                activity.startActivity(NavigationHelper.getPlayQueueActivityIntent(activity))
            }
        }
    }

    /**
     * While the mini player exists the view underneath it is not touchable, so the main
     * fragment gets a bottom padding as high as the mini player.
     */
    private fun manageSpaceAtTheBottom(showMore: Boolean) {
        val holder = activity.findViewById<ViewGroup>(R.id.fragment_holder)
        val newBottomPadding = if (showMore) 0 else peekHeight
        if (holder.paddingBottom != newBottomPadding) {
            holder.setPadding(holder.paddingLeft, holder.paddingTop, holder.paddingRight,
                newBottomPadding)
        }
    }

    private fun appBarBehavior(): AppBarLayout.Behavior? =
        (binding.appBarLayout.layoutParams as CoordinatorLayout.LayoutParams).behavior
            as? AppBarLayout.Behavior

    private fun setOverlayLook(slideOffset: Float) {
        val appBarBehavior = appBarBehavior()
        // slideOffset < 0 when the mini player is about to be closed by a swipe
        if (appBarBehavior == null || slideOffset < 0) {
            return
        }
        if (slideOffset < 1) {
            overlay.root.visibility = View.VISIBLE
        }
        overlay.root.alpha = minOf(MAX_OVERLAY_ALPHA, 1 - slideOffset)
        // These numbers are not special. They just do a cool transition
        appBarBehavior.topAndBottomOffset =
            (-binding.detailThumbnailRootLayout.detailThumbnailImageView.height
                    * 2 * (1 - slideOffset) / 3).toInt()
        binding.appBarLayout.requestLayout()
        if (slideOffset >= 1) {
            overlay.root.visibility = View.INVISIBLE
        }
    }

    /**
     * Shows or hides the mini player bar to match [state]. This must not rely on
     * [BottomSheetBehavior.BottomSheetCallback.onStateChanged], since the behavior restores its
     * state without calling it.
     */
    private fun applyOverlayForState(state: Int) {
        if (state == BottomSheetBehavior.STATE_COLLAPSED) {
            overlay.root.visibility = View.VISIBLE
            overlay.root.alpha = MAX_OVERLAY_ALPHA
            setOverlayElementsClickable(true)
            setOverlayLook(0f)
        } else {
            // The translucent bar must not stay over the page in the other states
            overlay.root.alpha = 0f
            overlay.root.visibility = View.INVISIBLE
            setOverlayElementsClickable(false)
            setOverlayLook(1f)
        }
    }

    /**
     * The behavior restores its own state silently when the activity's views are restored, which
     * can happen after this class was set up, leaving the bar visible over an expanded page.
     * Re-apply the saved state once the views have been laid out.
     */
    private fun syncStateAfterLayout(state: Int) {
        val observer = binding.root.viewTreeObserver
        val listener = object : ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                binding.root.viewTreeObserver.removeOnGlobalLayoutListener(this)
                pendingLayoutListener = null
                host.savedSheetState = state
                if (state != BottomSheetBehavior.STATE_HIDDEN) {
                    manageSpaceAtTheBottom(false)
                    behavior.peekHeight = peekHeight
                }
                // Force the saved state: the behavior may already claim to be in that state while
                // its view is still laid out at the opposite offset.
                behavior.state = state
                applyOverlayForState(state)
                if (isTv && state != BottomSheetBehavior.STATE_HIDDEN) {
                    moveFocusToMainFragment(state == BottomSheetBehavior.STATE_COLLAPSED)
                }
            }
        }
        pendingLayoutListener = listener
        observer.addOnGlobalLayoutListener(listener)
    }

    private fun setOverlayElementsClickable(enable: Boolean) {
        overlay.root.descendantFocusability =
            if (enable) ViewGroup.FOCUS_AFTER_DESCENDANTS else ViewGroup.FOCUS_BLOCK_DESCENDANTS
        overlay.root.importantForAccessibility =
            if (enable) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
            else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        overlay.overlayThumbnail.isClickable = enable
        overlay.overlayThumbnail.isLongClickable = enable
        overlay.overlayMetadataLayout.isClickable = enable
        overlay.overlayMetadataLayout.isLongClickable = enable
        overlay.overlayButtonsLayout.isClickable = enable
        if (isTv) {
            overlay.overlayButtonsLayout.isFocusable = false
            overlay.overlayThumbnail.isFocusable = false
        }
        overlay.overlayPlayPauseButton.isClickable = enable
        overlay.overlayCloseButton.isClickable = enable
        overlay.overlayCloseButton.isLongClickable = enable
        overlay.overlayPlayQueueButton.isClickable = enable
    }

    companion object {
        private const val MAX_OVERLAY_ALPHA = 0.9f

        /** Settling or dragging states can't be restored: the target state is unknown. */
        @JvmStatic
        fun sanitizeSheetState(state: Int): Int = when (state) {
            BottomSheetBehavior.STATE_COLLAPSED, BottomSheetBehavior.STATE_EXPANDED,
            BottomSheetBehavior.STATE_HALF_EXPANDED, BottomSheetBehavior.STATE_HIDDEN -> state
            else -> BottomSheetBehavior.STATE_COLLAPSED
        }
    }
}
