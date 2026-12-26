package org.schabi.newpipe.fragments.detail

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import android.view.SurfaceHolder
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.bottomsheet.BottomSheetBehavior
import org.schabi.newpipe.R
import org.schabi.newpipe.databinding.FragmentVideoDetailBinding
import org.schabi.newpipe.error.ErrorInfo
import org.schabi.newpipe.error.ReCaptchaActivity
import org.schabi.newpipe.error.UserAction
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.fragments.BackPressable
import org.schabi.newpipe.fragments.BaseStateFragment
import org.schabi.newpipe.fragments.detail.tabs.DetailTabsController
import org.schabi.newpipe.fragments.list.sponsorblock.SponsorBlockFragment
import org.schabi.newpipe.player.PlaybackStartupTrace
import org.schabi.newpipe.player.Player
import org.schabi.newpipe.player.PlayerIntentConstants
import org.schabi.newpipe.player.PlayerError
import org.schabi.newpipe.player.PlayerPlaybackParameters
import org.schabi.newpipe.player.PlayerPlaybackState
import org.schabi.newpipe.player.PlayerService.PlayerType
import org.schabi.newpipe.player.PlayerUiModeController
import org.schabi.newpipe.player.RepeatMode
import org.schabi.newpipe.player.event.DetailPlayerEvents
import org.schabi.newpipe.player.event.OnKeyDownListener
import org.schabi.newpipe.player.event.PlayerServiceExtendedEventListener
import org.schabi.newpipe.player.helper.PlayerHelper
import org.schabi.newpipe.player.helper.PlayerHolder
import org.schabi.newpipe.player.helper.MainPlayerQueueActionPolicy
import org.schabi.newpipe.player.helper.MainPlayerQueueActionPolicy.Action
import org.schabi.newpipe.player.helper.MainPlayerQueueActionPolicy.QueueSnapshot
import org.schabi.newpipe.player.helper.MainPlayerQueueBrowsingPolicy
import org.schabi.newpipe.player.helper.MainPlayerQueueBrowsingPolicy.Relation
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem
import org.schabi.newpipe.player.mediasession.PlayerServiceInterface
import org.schabi.newpipe.player.music.MusicMode
import org.schabi.newpipe.player.music.MusicRecommendations
import org.schabi.newpipe.player.playqueue.PlayQueue
import org.schabi.newpipe.player.playqueue.SinglePlayQueue
import org.schabi.newpipe.util.NO_SERVICE_ID
import org.schabi.newpipe.util.DeviceUtils
import org.schabi.newpipe.util.NavigationHelper
import org.schabi.newpipe.util.PermissionHelper
import org.schabi.newpipe.util.SerializedCache

/**
 * The video detail page, living in the bottom sheet of the main activity, and the host of the
 * main player. The parts of the page are separate classes; this class wires them together,
 * loads streams and reacts to the player.
 */
class VideoDetailFragment : BaseStateFragment<StreamInfo>(), BackPressable,
    PlayerServiceExtendedEventListener, OnKeyDownListener {

    companion object {
        const val KEY_SWITCHING_PLAYERS = "switching_players"
        const val KEY_MODE_SWITCH_REQUEST = "mode_switch_request"
        const val KEY_MODE_SWITCH_FULLSCREEN = "mode_switch_fullscreen"
        const val KEY_FORCE_PLAY_FULLSCREEN = "force_play_fullscreen"

        private const val STATE_SERVICE_ID = "serviceId"
        private const val STATE_TITLE = "title"
        private const val STATE_URL = "url"
        private const val STATE_SHEET = "bottomSheetState"
        private const val STATE_AUTO_PLAY = "autoPlayEnabled"

        /** Delay of redrawing the page for a stream started by the player, see onMetadataUpdate. */
        private const val PLAYER_STREAM_RENDER_DELAY = 200L

        private fun isDpadKey(keyCode: Int): Boolean = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER -> true
            else -> false
        }

        @JvmStatic
        fun getInstance(serviceId: Int, videoUrl: String?, name: String,
                        queue: PlayQueue?): VideoDetailFragment =
            VideoDetailFragment().apply {
                setInitialData(serviceId, videoUrl, name, queue)
                pendingPlaybackQueue = queue
            }

        @JvmStatic
        fun getInstanceInCollapsedState(): VideoDetailFragment =
            VideoDetailFragment().apply { sheetStateToSave = BottomSheetBehavior.STATE_COLLAPSED }
    }

    private class InitialData(val serviceId: Int, val url: String?, val title: String,
                              val queue: PlayQueue?)

    /** Data set before the view model exists (or restored from the saved state). */
    private var pendingInitialData: InitialData? = null
    private lateinit var vm: VideoDetailViewModel

    private var autoPlayEnabled = true

    /** The last stable state of the bottom sheet, restored when the views are recreated. */
    private var sheetStateToSave = BottomSheetBehavior.STATE_EXPANDED
    private var pendingStartupTraceId = 0L
    private var pendingDirectFullscreen = false
    private var pendingMainModeRequest = 0L
    private var pendingMainModeFullscreen = false
    private var pendingModeSurfaceHolder: SurfaceHolder? = null
    private var pendingModeSurfaceCallback: SurfaceHolder.Callback? = null
    private var pendingPlaybackQueue: PlayQueue? = null

    private var player: Player? = null
    private var playerService: PlayerServiceInterface? = null
    private val playerHolder = PlayerHolder.getInstance()

    private var _binding: FragmentVideoDetailBinding? = null
    private val binding get() = _binding!!
    private var playerView: DetailPlayerViewHost? = null
    private var header: DetailHeaderBinder? = null
    private var actions: DetailActions? = null
    private var tabs: DetailTabsController? = null
    private var sheet: MiniPlayerSheetController? = null

    private val handler = Handler(Looper.getMainLooper())
    private val detailEventListener = DetailPlayerEvents.Listener(::onDetailEvent)
    private val rotationObserver = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
            if (!isAdded) {
                return
            }
            val activity = requireActivity()
            if (!PlayerHelper.globalScreenOrientationLocked(activity)) {
                PlayerUiModeController.setOrientation(activity,
                    ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED)
            }
        }
    }

    // Public API

    fun selectAndLoadVideo(newServiceId: Int, newUrl: String?, newTitle: String,
                           newQueue: PlayQueue?) {
        val currentItem = vm.playQueue?.item
        if (newQueue != null && currentItem != null && currentItem.url != newUrl) {
            // Preloading can be disabled since playback is surely being replaced.
            player?.disablePreloadingOfCurrentTrack()
        }
        cancelPendingFullscreen()
        if (mainPlayerRelationFor(newServiceId, newUrl) == Relation.OTHER_ITEM) {
            continueAudioAndDetachMainPlayerForBrowsing()
        }
        setInitialData(newServiceId, newUrl, newTitle, newQueue)
        pendingPlaybackQueue = newQueue
        load(forceLoad = false, addToBackStack = true)
    }

    private var forceFullscreen = false

    fun setForceFullscreen(force: Boolean) {
        forceFullscreen = force
    }

    fun setAutoPlay(autoPlay: Boolean) {
        autoPlayEnabled = autoPlay
    }

    /**
     * Opens the main player, asking for fullscreen if [directlyFullscreenIfApplicable].
     */
    fun openVideoPlayer(directlyFullscreenIfApplicable: Boolean) {
        prepareMainPlayerUi(directlyFullscreenIfApplicable)
        openMainPlayer()
    }

    /** Attaches the active service queue without creating a playback-start intent. */
    fun switchToMainPlayer(request: Long, fullscreen: Boolean) {
        pendingMainModeRequest = request
        pendingMainModeFullscreen = fullscreen
        setAutoPlay(false)
        playerHolder.setListener(this)
        attachPendingMainPlayer()
    }

    private fun attachPendingMainPlayer() {
        val player = player ?: return
        val binding = _binding ?: return
        if (pendingMainModeRequest == 0L || view == null) {
            return
        }
        if (playerHolder.player !== player
            || !player.isMainPlaybackModeRequestCurrent(pendingMainModeRequest)) {
            pendingMainModeRequest = 0
            clearModeSurfaceCallback()
            return
        }
        showActiveModeItem()
        NavigationHelper.expandMainPlayer()
        prepareMainPlayerUi(pendingMainModeFullscreen)
        if (player.rootView.parent !== binding.detailThumbnailRootLayout.playerPlaceholder) {
            player.removePopupFromView()
            player.service.removeViewFromParent()
            playerView?.addVideoPlayerView()
        }
        player.rootView.visibility = View.VISIBLE
        player.surfaceView.visibility = View.VISIBLE
        val holder = player.surfaceView.holder
        if (holder.surface.isValid) {
            finishPendingMainMode()
        } else if (pendingModeSurfaceCallback == null) {
            pendingModeSurfaceHolder = holder
            pendingModeSurfaceCallback = object : SurfaceHolder.Callback {
                override fun surfaceCreated(holder: SurfaceHolder) = finishPendingMainMode()

                override fun surfaceChanged(holder: SurfaceHolder, format: Int,
                                             width: Int, height: Int) = Unit

                override fun surfaceDestroyed(holder: SurfaceHolder) = Unit
            }
            holder.addCallback(pendingModeSurfaceCallback)
        }
    }

    private fun showActiveModeItem() {
        val queue = player?.playQueue ?: return
        val item = queue.item ?: return
        pendingPlaybackQueue = null
        setAutoPlay(false)
        if (vm.serviceId != item.serviceId || vm.url != item.url) {
            selectAndLoadVideo(item.serviceId, item.url, item.title, null)
        }
        vm.playQueue = queue
    }

    private fun finishPendingMainMode() {
        clearModeSurfaceCallback()
        val player = player
        val target = _binding?.detailThumbnailRootLayout?.playerPlaceholder
        if (target == null || player == null || playerHolder.player !== player
            || player.rootView.parent !== target
            || !player.isMainPlaybackModeRequestCurrent(pendingMainModeRequest)) {
            pendingMainModeRequest = 0
            return
        }
        showActiveModeItem()
        pendingMainModeRequest = 0
        player.switchPlaybackMode(PlayerType.VIDEO)
        attachMainPlayerToDisplayedVideo()
        prepareMainPlayerUi(pendingMainModeFullscreen)
        scrollToTop()
    }

    private fun clearModeSurfaceCallback() {
        pendingModeSurfaceCallback?.let { pendingModeSurfaceHolder?.removeCallback(it) }
        pendingModeSurfaceHolder = null
        pendingModeSurfaceCallback = null
    }

    private fun prepareMainPlayerUi(directlyFullscreenIfApplicable: Boolean) {
        if (!directlyFullscreenIfApplicable) {
            cancelPendingFullscreen()
            return
        }
        pendingDirectFullscreen = true
        sheetStateToSave = BottomSheetBehavior.STATE_EXPANDED
        applyPendingFullscreen()
    }

    private fun applyPendingFullscreen() {
        val player = player ?: return
        if (pendingDirectFullscreen && _binding != null && player.videoPlayerSelected()) {
            pendingDirectFullscreen = false
            player.changeFullscreen(true)
        }
    }

    private fun cancelPendingFullscreen() {
        pendingDirectFullscreen = false
        player?.cancelPendingFullscreen()
    }

    fun openVideoPlayerAutoFullscreen() {
        openVideoPlayer(forceFullscreen || PlayerHelper.isStartMainPlayerFullscreenEnabled(requireContext()))
    }

    fun scrollToTop() {
        val binding = _binding ?: return
        binding.appBarLayout.setExpanded(true, true)
        tabs?.updateTabLayoutVisibility()
    }

    fun openDownloadDialog() {
        actions?.openDownloadDialog()
    }

    private fun setInitialData(newServiceId: Int, newUrl: String?, newTitle: String,
                               newQueue: PlayQueue?) {
        if (::vm.isInitialized) {
            vm.setInitialData(newServiceId, newUrl, newTitle, newQueue)
        } else {
            pendingInitialData = InitialData(newServiceId, newUrl, newTitle, newQueue)
        }
    }

    // Lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vm = ViewModelProvider(this)[VideoDetailViewModel::class.java]
        val initialData = pendingInitialData
        if (!vm.initialized && initialData != null) {
            vm.setInitialData(initialData.serviceId, initialData.url, initialData.title,
                initialData.queue)
        }
        pendingInitialData = null
        DetailPlayerEvents.addListener(detailEventListener)
        requireContext().contentResolver.registerContentObserver(
            Settings.System.getUriFor(Settings.System.ACCELEROMETER_ROTATION), false,
            rotationObserver)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?,
                              savedInstanceState: Bundle?): View {
        _binding = FragmentVideoDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun initViews(rootView: View, savedInstanceState: Bundle?) {
        super.initViews(rootView, savedInstanceState)
        val playerView = DetailPlayerViewHost(this, binding, hosts)
        this.playerView = playerView
        val header = DetailHeaderBinder(this, binding,
            onHeightChanged = { tabs?.updateTabLayoutVisibility() },
            onError = ::showSnackBarError)
        this.header = header
        actions = DetailActions(this, binding, header, hosts).also { it.setup() }
        tabs = DetailTabsController(this, binding.viewPager, binding.tabLayout,
            binding.relatedItemsLayout, vm.tabsState, hosts)
        playerView.updateStickyPlayerMode()
        // The TV sheet saves the focused card before it moves focus to the player.
        if (!DeviceUtils.isTv(requireContext())) {
            binding.detailThumbnailRootLayout.root.requestFocus()
        }
        vm.results.observe(viewLifecycleOwner) { it.consume()?.let(::onLoadResult) }
    }

    override fun initListeners() {
        super.initListeners()
        var lastAppBarOffset = Int.MAX_VALUE
        binding.appBarLayout.addOnOffsetChangedListener { _, offset ->
            // the page was scrolled: move the tab layout
            if (offset != lastAppBarOffset) {
                lastAppBarOffset = offset
                tabs?.updateTabLayoutVisibility()
            }
        }
        sheet = MiniPlayerSheetController(this, binding, playerView!!, hosts)
        if (playerHolder.isBound) {
            playerHolder.startService(false, this)
        } else {
            playerView?.updateThumbnailHeight()
        }
        attachPendingMainPlayer()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        sponsorBlock.saveDraft()
        outState.putBundle("sponsorBlockDrafts", Bundle(sponsorBlockDrafts))
        outState.putInt(STATE_SERVICE_ID, vm.serviceId)
        outState.putString(STATE_TITLE, vm.title)
        outState.putString(STATE_URL, vm.url)
        outState.putInt(STATE_SHEET, MiniPlayerSheetController.sanitizeSheetState(sheetStateToSave))
        outState.putBoolean(STATE_AUTO_PLAY, autoPlayEnabled)
        outState.putBoolean("pendingDirectFullscreen", pendingDirectFullscreen)
        outState.putLong(KEY_MODE_SWITCH_REQUEST, pendingMainModeRequest)
        outState.putBoolean(KEY_MODE_SWITCH_FULLSCREEN, pendingMainModeFullscreen)
        pendingPlaybackQueue?.let {
            outState.putString("pendingPlaybackQueue",
                SerializedCache.getInstance().put(it, PlayQueue::class.java))
        }
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        savedInstanceState.getBundle("sponsorBlockDrafts")?.let(sponsorBlockDrafts::putAll)
        pendingInitialData = InitialData(
            savedInstanceState.getInt(STATE_SERVICE_ID, NO_SERVICE_ID),
            savedInstanceState.getString(STATE_URL),
            savedInstanceState.getString(STATE_TITLE, ""),
            null)
        sheetStateToSave = MiniPlayerSheetController.sanitizeSheetState(
            savedInstanceState.getInt(STATE_SHEET, BottomSheetBehavior.STATE_EXPANDED))
        autoPlayEnabled = savedInstanceState.getBoolean(STATE_AUTO_PLAY, true)
        pendingDirectFullscreen = savedInstanceState.getBoolean("pendingDirectFullscreen")
        pendingMainModeRequest = savedInstanceState.getLong(KEY_MODE_SWITCH_REQUEST)
        pendingMainModeFullscreen = savedInstanceState.getBoolean(KEY_MODE_SWITCH_FULLSCREEN)
        pendingPlaybackQueue = savedInstanceState.getString("pendingPlaybackQueue")?.let {
            SerializedCache.getInstance().get(it, PlayQueue::class.java)
        }
        pendingPlaybackQueue?.let { queue ->
            pendingInitialData?.let { data ->
                pendingInitialData = InitialData(data.serviceId, data.url, data.title, queue)
            }
        }
    }

    override fun onViewStateRestored(savedInstanceState: Bundle?) {
        super.onViewStateRestored(savedInstanceState)
        // The setExpanded() done by scrollToTop() only schedules the expand for the next layout,
        // which the configuration change caused by entering fullscreen cancels. The player
        // service keeps isFullscreen, so the fullscreen event is not re-emitted to this new
        // fragment and the restored collapsed offset would leave the player off-screen.
        if (player?.isFullscreen == true
            && displayedMainPlayerRelation() == Relation.ACTIVE_ITEM) {
            _binding?.appBarLayout?.setExpanded(true, false)
        }
        tabs?.onViewStateRestored()
    }

    override fun onResume() {
        super.onResume()
        DetailPlayerEvents.detailResumed()
        playerView?.setupBrightness()
        sponsorBlock.saveDraft()
        tabs?.onResume()
        playerView?.updateStickyPlayerMode()
    }

    override fun onPause() {
        super.onPause()
        playerView?.restoreDefaultBrightness()
        tabs?.saveSelectedTab()
    }

    override fun onStop() {
        super.onStop()
        if (!requireActivity().isChangingConfigurations) {
            DetailPlayerEvents.detailStopped()
        }
    }

    override fun onDestroyView() {
        clearModeSurfaceCallback()
        handler.removeCallbacksAndMessages(null)
        sheet?.release()
        sponsorBlock.saveDraft()
        tabs?.release()
        header?.release()
        actions?.release()
        playerView?.release()
        sheet = null
        tabs = null
        header = null
        actions = null
        playerView = null
        super.onDestroyView()
        _binding = null
    }

    override fun onDestroy() {
        super.onDestroy()
        val activity = requireActivity()
        // Stop the service when the user leaves the app with a double back press while the
        // video player is selected. Otherwise just unbind.
        if (activity.isFinishing && player?.videoPlayerSelected() == true) {
            playerHolder.stopService()
        } else {
            playerHolder.setListener(null)
        }
        DetailPlayerEvents.removeListener(detailEventListener)
        activity.contentResolver.unregisterContentObserver(rotationObserver)
        sponsorBlock.dispose()
        if (activity.isFinishing) {
            DetailHistory.clear()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != ReCaptchaActivity.RECAPTCHA_REQUEST) {
            Log.e(TAG, "Request code from activity not supported [$requestCode]")
        } else if (resultCode == Activity.RESULT_OK) {
            NavigationHelper.openVideoDetailFragment(requireContext(), parentFragmentManager,
                vm.serviceId, vm.url, vm.title, null, false)
        } else {
            Log.e(TAG, "ReCaptcha failed")
        }
    }

    // Handle transport keys before Android's focus search can move to the detail actions.
    fun handleTvPlayerKey(keyCode: Int): Boolean {
        val active = player ?: return false
        if (_binding == null || !active.videoPlayerSelected() || active.isStopped ||
            displayedMainPlayerRelation() != Relation.ACTIVE_ITEM ||
            !active.binding.root.isShown || !binding.root.hasFocus() ||
            isFocusOutsidePlayer(active)) return false
        return active.gestureController.handleTvKey(keyCode)
    }

    // The pager handles DPAD left/right when it owns focus.
    override fun onKeyDown(keyCode: Int): Boolean {
        if (tabs?.onKeyDown(keyCode) == true) {
            return true
        }
        val player = player ?: return false
        // The activity gets the keys before they move the focus: while the controls are hidden
        // the player would take any DPAD key to show them, pulling the focus out of the page.
        if (isDpadKey(keyCode) && !player.isFullscreen && isFocusOutsidePlayer(player)) {
            return false
        }
        return player.onKeyDown(keyCode)
    }

    /** Whether a view of the page other than the player (or its thumbnail) has the focus. */
    private fun isFocusOutsidePlayer(player: Player): Boolean {
        val page = view ?: return false
        return page.hasFocus()
            && !binding.detailThumbnailRootLayout.root.hasFocus()
            && !player.binding.root.hasFocus()
    }

    // Loading

    override fun doInitialLoadLogic() {
        if (vm.wasCleared) {
            return
        }
        val info = vm.currentInfo
        when {
            // the result is delivered to this view once loaded
            vm.isLoading || vm.hasPendingResult -> showLoading()
            // the views were recreated, e.g. on rotation: show the stream again, as is.
            // Don't reopen the player: it is already playing this stream, and requesting
            // fullscreen here would re-enter fullscreen right after the user left it.
            info != null -> {
                render(info, rebuildTabs = tabs?.isShowing(info) != true)
                header?.showContent()
            }
            else -> {
                scrollToTop()
                startLoading(false)
            }
        }
    }

    override fun startLoading(forceLoad: Boolean) {
        load(forceLoad, addToBackStack = DetailHistory.isEmpty())
    }

    private fun load(forceLoad: Boolean, addToBackStack: Boolean) {
        vm.currentInfo = null
        updateNowPlayingBar()
        super.startLoading(forceLoad)
        vm.load(forceLoad, addToBackStack)
    }

    override fun showLoading() {
        super.showLoading()
        header?.showLoading(vm.serviceId, vm.url, vm.title)
        sponsorBlock.saveDraft()
        tabs?.showLoading()
    }

    private fun onLoadResult(result: VideoDetailViewModel.LoadResult) {
        when (result) {
            is VideoDetailViewModel.LoadResult.Success -> {
                isLoading.set(false)
                hideMainPlayerOnLoadingNewStream()
                render(result.info, rebuildTabs = true)
                attachMainPlayerToDisplayedVideo()
                header?.showContent()
                if (result.addToBackStack) {
                    pushToHistory(result.info)
                }
                if (isAutoplayEnabled()) {
                    openVideoPlayerAutoFullscreen()
                }
            }
            is VideoDetailViewModel.LoadResult.Failure -> showError(ErrorInfo(result.error,
                UserAction.REQUESTED_STREAM, result.url ?: "no url", result.serviceId))
        }
    }

    override fun handleResult(result: StreamInfo) {
        render(result, rebuildTabs = true)
    }

    private fun render(info: StreamInfo, rebuildTabs: Boolean) {
        super.handleResult(info)
        vm.currentInfo = info
        vm.setInitialData(info.serviceId, info.originalUrl, info.name, vm.playQueue)
        if (rebuildTabs) {
            sponsorBlock.saveDraft()
            tabs?.showInfo(info)
        }
        header?.showInfo(info, vm.playQueue)
        if (!refreshOverlayFromPlayback() && player?.isStopped != false) {
            sheet?.updateOverlayData(info.name, info.uploaderName, info.thumbnailUrl)
        }
    }

    override fun handleError() {
        super.handleError()
        header?.showError()
        tabs?.showError()
    }

    private fun pushToHistory(info: StreamInfo) {
        val queue = vm.playQueue ?: SinglePlayQueue(info).also { vm.playQueue = it }
        if (DetailHistory.peek()?.playQueue != queue) {
            DetailHistory.push(StackItem(vm.serviceId, vm.url, vm.title, queue))
        }
    }

    /**
     * Redraws the page for a stream the player moved to. Delayed, since drawing freezes the main
     * thread, which shows as glitches in the player while it switches streams.
     */
    private fun renderPlayerStreamDelayed(info: StreamInfo) {
        handler.postDelayed({
            if (_binding == null || vm.currentInfo !== info
                || (header?.shownUrl == info.url && tabs?.isShowing(info) == true)) {
                return@postDelayed
            }
            scrollToTop()
            showLoading()
            render(info, rebuildTabs = true)
            header?.showContent()
        }, PLAYER_STREAM_RENDER_DELAY)
    }

    // History

    override fun onBackPressed(): Boolean {
        if (tabs?.onBackPressed() == true) {
            return true
        }
        val player = player
        // On TV Back is navigation, never a request to play the previous queue item.
        // The key handler has already dismissed visible controls.
        if (DeviceUtils.isTv(requireContext()) && player != null &&
            displayedMainPlayerRelation() == Relation.ACTIVE_ITEM) {
            if (player.isFullscreen) player.changeFullscreen(false)
            return false
        }
        // In fullscreen the first back press only leaves fullscreen
        if (player != null && player.isFullscreen) {
            if (!DeviceUtils.isTablet(requireContext())) {
                player.pause()
            }
            player.changeFullscreen(false)
            setAutoPlay(false)
            return true
        }
        // Replay the previous item of the queue, if any
        if (player != null && player.videoPlayerSelected()
            && displayedMainPlayerRelation() == Relation.ACTIVE_ITEM
            && player.playQueue?.previous() == true) {
            return true
        }
        if (DetailHistory.size <= 1) {
            PlayerUiModeController.setOrientation(requireActivity(),
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED)
            // let MainActivity handle it, e.g. to minimize the mini player
            return false
        }
        DetailHistory.pop()
        setupFromHistoryItem(DetailHistory.peek()!!)
        return true
    }

    private fun setupFromHistoryItem(item: StackItem) {
        cancelPendingFullscreen()
        pendingPlaybackQueue = null
        setAutoPlay(false)
        setInitialData(item.serviceId, item.url, item.title.orEmpty(), item.playQueue)
        hideMainPlayerOnLoadingNewStream()
        startLoading(false)
        // The item may have been removed from the queue in the background
        val queueItem = item.playQueue.item ?: return
        if (!refreshOverlayFromPlayback() && player?.isStopped != false) {
            sheet?.updateOverlayData(queueItem.title, queueItem.uploader, queueItem.thumbnailUrl)
        }
    }

    // Players

    private fun openBackgroundPlayer() {
        player?.changeFullscreen(false)
        // FIXME Workaround #7427
        player?.setRecovery()
        if (player == null) {
            playerHolder.startService(false, this)
        }
        val queue = playQueueForIntent() ?: return
        NavigationHelper.playOnBackgroundPlayer(requireActivity(), queue, true)
        pendingPlaybackQueue = null
    }

    private fun openPopupPlayer() {
        val activity = requireActivity()
        if (!PermissionHelper.isPopupEnabled(activity)) {
            PermissionHelper.showPopupEnablementToast(activity)
            return
        }
        // See UI changes while the remote play queue changes
        val player = player
        if (player == null) {
            playerHolder.startService(false, this)
        } else {
            // FIXME Workaround #7427
            player.setRecovery()
            player.changeFullscreen(false)
        }
        val queue = playQueueForIntent() ?: return
        NavigationHelper.playOnPopupPlayer(activity, queue, true)
        pendingPlaybackQueue = null
    }

    private fun openMainPlayer() {
        val playerService = playerService
        if (playerService == null || playerHolder.listener == null) {
            PlaybackStartupTrace.mark(pendingStartupTraceId, "waiting_for_player_service")
            playerHolder.startService(autoPlayEnabled, this)
            return
        }
        val info = vm.currentInfo
        val player = player
        if (player != null && !player.isStopped && info != null
            && pendingPlaybackQueue == null
            && displayedMainPlayerRelation() == Relation.ACTIVE_ITEM) {
            attachMainPlayerToDisplayedVideo()
            player.play()
            return
        }
        val queue = playQueueForIntent() ?: return
        PlaybackStartupTrace.mark(pendingStartupTraceId, "play_queue_ready")
        // The video view can still show parts of the popup. It is hidden until the player
        // shows it again once ready.
        playerService.view?.visibility = View.GONE
        playerView?.addVideoPlayerView()
        val context = requireContext()
        val intent = NavigationHelper.getPlayerIntent(context,
            DeviceUtils.getPlayerServiceClass(), queue, true, autoPlayEnabled)
        PlaybackStartupTrace.attach(intent, pendingStartupTraceId)
        ContextCompat.startForegroundService(context, intent)
        pendingPlaybackQueue = null
    }

    /** The queue to play: the current queue, or the current stream alone if there is none. */
    private fun playQueueForIntent(): PlayQueue? {
        // Opening the current song in Main, Popup or Background keeps its entire queue.
        val current = player?.playQueue
        if (pendingPlaybackQueue == null && current?.item?.let(::displays) == true) return current
        val queue = pendingPlaybackQueue ?: vm.playQueue
        if (queue != null && !queue.isEmpty) {
            return queue
        }
        // the queue may be empty, as it removes failing streams by itself
        return vm.currentInfo?.let(::SinglePlayQueue)
    }

    /**
     * Hides the main player when the page changes to another stream. With autoplay the player
     * is not stopped, to be reused for the new stream without flickering.
     */
    private fun hideMainPlayerOnLoadingNewStream() {
        val playerService = playerService ?: return
        val view = playerService.view ?: return
        if (player?.videoPlayerSelected() != true) {
            return
        }
        when (displayedMainPlayerRelation()) {
            Relation.ACTIVE_ITEM -> return
            Relation.OTHER_ITEM -> {
                continueAudioAndDetachMainPlayerForBrowsing()
                return
            }
            else -> Unit
        }
        playerView?.removeVideoPlayerView()
        if (isAutoplayEnabled()) {
            playerService.stopForImmediateReusing()
            view.visibility = View.GONE
        } else {
            playerHolder.stopService()
        }
    }

    /** Autoplay, unless an external player is selected, the page is hidden or it is disabled. */
    private fun isAutoplayEnabled(): Boolean =
        autoPlayEnabled
            && player?.videoPlayerSelected() != false
            && sheetStateToSave != BottomSheetBehavior.STATE_HIDDEN
            && (forceFullscreen || PlayerHelper.isAutoplayAllowedByUser(requireContext()))

    private fun beginStartupTrace() {
        vm.currentInfo?.let { pendingStartupTraceId = PlaybackStartupTrace.begin(it.id, it.url) }
    }

    private fun mainPlayerRelationFor(targetServiceId: Int, targetUrl: String?): Relation {
        val player = player ?: return Relation.NO_ACTIVE_MAIN_QUEUE
        val item = player.playQueue?.item
        return MainPlayerQueueBrowsingPolicy.classify(player.playerType, false,
            item?.serviceId, item?.url, targetServiceId, targetUrl)
    }

    private fun displayedMainPlayerRelation(): Relation {
        // Details retain the original link for history, while Play now queues the resolved URL.
        val item = player?.playQueue?.item
        val url = if (item != null && displays(item)) item.url else vm.url
        return mainPlayerRelationFor(vm.serviceId, url)
    }

    private fun continueAudioAndDetachMainPlayerForBrowsing() {
        val player = player ?: return
        val view = playerService?.view ?: return
        if (!player.videoPlayerSelected()) {
            return
        }
        player.setMainPlayerDetailsBrowsing(true)
        if (_binding != null) {
            playerView?.removeVideoPlayerView()
        }
        view.visibility = View.GONE
    }

    private fun attachMainPlayerToDisplayedVideo() {
        val player = player ?: return
        val view = playerService?.view ?: return
        if (player.isStopped
            || displayedMainPlayerRelation() != Relation.ACTIVE_ITEM) {
            return
        }
        player.setMainPlayerDetailsBrowsing(false)
        view.visibility = View.VISIBLE
        playerView?.addVideoPlayerView()
    }

    private fun handleMainPlayerPlayFromDetails() {
        val info = vm.currentInfo ?: return
        val queue = player?.playQueue
        if (queue?.isMusicMode == true && pendingPlaybackQueue == null &&
            queue.item?.let(::displays) != true
        ) {
            playDisplayedVideoNextInQueue(info)
            return
        }
        if (!MainPlayerQueueActionPolicy.shouldShowDialog(
                displayedMainPlayerRelation(),
                player?.isStopped != false, queue?.size() ?: 0)) {
            replaceQueueAndPlayDisplayedVideo()
            return
        }
        val snapshot = MainPlayerQueueActionPolicy.snapshotOf(queue)
        if (snapshot == null) {
            replaceQueueAndPlayDisplayedVideo()
            return
        }
        val actions = Action.values()
        val choices = actions.map { getString(it.label) }
        val rows = object : ArrayAdapter<String>(requireActivity(), R.layout.queue_action_dialog_row, choices) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                return (super.getView(position, convertView, parent) as TextView).apply {
                    setCompoundDrawablesRelativeWithIntrinsicBounds(actions[position].icon, 0, 0, 0)
                }
            }
        }
        AlertDialog.Builder(requireActivity())
            .setTitle(R.string.main_player_queue_action_title)
            .setAdapter(rows) { _, index ->
                handleMainPlayerQueueAction(actions[index], info, snapshot)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun handleMainPlayerQueueAction(action: Action, targetInfo: StreamInfo,
                                             snapshot: QueueSnapshot) {
        val player = player
        if (!isAdded || vm.currentInfo !== targetInfo || player == null
            || !snapshot.matches(player.playQueue)
            || !MainPlayerQueueActionPolicy.shouldShowDialog(
                displayedMainPlayerRelation(),
                player.isStopped, player.playQueue?.size() ?: 0)) {
            if (isAdded) {
                Toast.makeText(requireContext(), R.string.main_player_queue_changed,
                    Toast.LENGTH_SHORT).show()
            }
            return
        }
        when (action) {
            Action.PLAY_NOW_KEEP_QUEUE -> playDisplayedVideoNextInQueue(targetInfo)
            Action.ENQUEUE_NEXT -> NavigationHelper.enqueueNextOnPlayer(requireActivity(),
                SinglePlayQueue(targetInfo))
            Action.ADD_TO_END -> NavigationHelper.enqueueOnPlayer(requireActivity(),
                SinglePlayQueue(targetInfo))
            Action.REPLACE_QUEUE -> replaceQueueAndPlayDisplayedVideo()
        }
    }

    private fun replaceQueueAndPlayDisplayedVideo() {
        if (vm.currentInfo == null) {
            return
        }
        beginStartupTrace()
        autoPlayEnabled = true
        player?.setRecovery()
        openVideoPlayerAutoFullscreen()
    }

    private fun playDisplayedVideoNextInQueue(targetInfo: StreamInfo) {
        val player = player ?: return
        pendingStartupTraceId = PlaybackStartupTrace.begin(targetInfo.id, targetInfo.url)
        autoPlayEnabled = true
        player.setRecovery()
        sheet?.expand()
        scrollToTop()
        prepareMainPlayerUi(PlayerHelper.isStartMainPlayerFullscreenEnabled(requireContext()))
        val queue = SinglePlayQueue(targetInfo)
        PlaybackStartupTrace.mark(pendingStartupTraceId, "play_queue_ready")
        playerService?.view?.visibility = View.GONE
        playerView?.addVideoPlayerView()
        val intent = NavigationHelper.getPlayerEnqueueNextAndPlayIntent(requireContext(),
            DeviceUtils.getPlayerServiceClass(), queue)
            .putExtra(PlayerIntentConstants.PLAYER_TYPE, PlayerType.VIDEO.ordinal)
        PlaybackStartupTrace.attach(intent, pendingStartupTraceId)
        ContextCompat.startForegroundService(requireContext(), intent)
        pendingPlaybackQueue = null
    }

    private fun displays(item: PlayerMediaItem): Boolean {
        if (vm.serviceId != item.serviceId) return false
        if (vm.url == item.url) return true
        // History navigation can change the page URL before clearing the previous metadata.
        val info = vm.currentInfo ?: return false
        return (vm.url == info.originalUrl || vm.url == info.url) && info.matchesQueueItem(item)
    }

    /** Navigation only. Read the selection at the time of the tap, even in Background mode. */
    fun showNowPlaying(): Boolean {
        val item = playerHolder.nowPlayingItem ?: return false
        if (!displays(item)) {
            setForceFullscreen(false)
            // The player can still have full details after the browsing cache has expired.
            // During a skip, only reuse them if they belong to the new selection.
            val info = player?.currentStreamInfo?.orElse(null)
            if (info != null && info.matchesQueueItem(item)) {
                cancelPendingFullscreen()
                pendingPlaybackQueue = null
                setAutoPlay(false)
                vm.cancelLoading()
                vm.setInitialData(item.serviceId, item.url, item.title, player?.playQueue)
                showLoading()
                onLoadResult(VideoDetailViewModel.LoadResult.Success(info, addToBackStack = true))
            } else {
                showActiveModeItem()
            }
            scrollToTop()
        }
        sheet?.expand()
        return true
    }

    private fun updateNowPlayingBar() {
        val item = playerHolder.nowPlayingItem
        sheet?.setNowPlayingVisible(item != null && !displays(item)
            && sheetStateToSave == BottomSheetBehavior.STATE_EXPANDED
            && player?.isFullscreen != true && pendingPlaybackQueue == null)
    }

    // Player service

    override fun onServiceConnected(connectedPlayer: Player,
                                    connectedPlayerService: PlayerServiceInterface,
                                    playAfterConnect: Boolean) {
        player = connectedPlayer
        playerService = connectedPlayerService
        // Rebinding after rotation can retain fullscreen without another state event.
        tabs?.updatePagerVisibility()
        sheet?.updateDraggableForFullscreen()
        if (pendingMainModeRequest != 0L) {
            attachPendingMainPlayer()
            return
        }
        // does nothing if the player is not in fullscreen
        hideSystemUiIfNeeded()
        if (!connectedPlayer.videoPlayerSelected() && !playAfterConnect) {
            return
        }
        when (displayedMainPlayerRelation()) {
            Relation.ACTIVE_ITEM -> attachMainPlayerToDisplayedVideo()
            Relation.OTHER_ITEM -> continueAudioAndDetachMainPlayerForBrowsing()
            else -> Unit
        }
        if (playAfterConnect || (vm.currentInfo != null && isAutoplayEnabled()
                    && connectedPlayer.parentActivity == null)) {
            autoPlayEnabled = true // forcefully start playing
            openVideoPlayer(pendingDirectFullscreen || forceFullscreen
                || PlayerHelper.isStartMainPlayerFullscreenEnabled(requireContext()))
        }
    }

    override fun onServiceDisconnected() {
        pendingMainModeRequest = 0
        clearModeSurfaceCallback()
        playerService = null
        player = null
        sheet?.setMusicQueue(false)
        sheet?.setNowPlayingVisible(false)
        playerView?.restorePage()
        tabs?.onFullscreenChanged(false)
        tabs?.updateRelatedMusicMode()
        playerView?.restoreDefaultBrightness()
    }

    override fun onQueueUpdate(queue: PlayQueue) {
        refreshOverlayFromPlayback(queue)
        tabs?.updateRelatedMusicMode()
        if (pendingPlaybackQueue != null) {
            return
        }
        // A queue refresh (including an append or a rebind) must not take over an
        // unrelated details page. The live queue still drives both playback bars.
        val followsQueue = vm.url == null || vm.playQueue === queue
            || queue.item?.let(::displays) == true
        if (followsQueue) {
            vm.playQueue = queue
            attachMainPlayerToDisplayedVideo()
        }
        // The only place where the history grows while playing: it holds the live queue, so it
        // knows about the items added or removed in the background.
        val top = DetailHistory.peek()
        val item = queue.item
        if (followsQueue && top != null && top.playQueue != queue && item != null) {
            DetailHistory.push(StackItem(item.serviceId, item.url, item.title, queue))
            return
        }
        // The queue of the player service is disposed with the service. Keep the new one, which
        // has the same history, to have up to date recovery positions.
        DetailHistory.find(queue)?.playQueue = queue
    }

    override fun onPlaybackUpdate(state: PlayerPlaybackState, repeatMode: RepeatMode,
                                  shuffled: Boolean, parameters: PlayerPlaybackParameters) {
        if (_binding == null) {
            return
        }
        applyPendingFullscreen()
        sheet?.setPlayPauseImage(player?.isPlaying == true)
        updateNowPlayingBar()
        // The queue can select the displayed item while ExoPlayer is still idle. Its
        // metadata may already be on screen, so no further detail render is guaranteed.
        if ((state == PlayerPlaybackState.PLAYING || state == PlayerPlaybackState.PAUSED)
            && pendingPlaybackQueue == null && playerService?.view?.visibility == View.GONE) {
            attachMainPlayerToDisplayedVideo()
        }
        if (state == PlayerPlaybackState.PLAYING
            && player?.playQueue?.item?.let(::displays) == true) {
            header?.showPositionIfHidden()
        }
    }

    override fun onProgressUpdate(currentProgress: Int, duration: Int, bufferPercent: Int) {
        // Updates come every second even while paused, they are useless until playing
        val player = player ?: return
        if (!player.isPlaying || vm.playQueue == null) {
            return
        }
        sponsorBlock.onProgress()
        if (player.playQueue?.item?.let(::displays) == true) {
            header?.showPlaybackProgress(currentProgress.toLong(), duration.toLong())
        }
    }

    override fun onMetadataUpdate(info: StreamInfo, queue: PlayQueue) {
        if (player != null && isAdded) {
            sponsorBlock.onMetadataUpdate()
        }
        val updatedPlaybackOverlay = refreshOverlayFromPlayback(queue, info)
        tabs?.updateRelatedMusicMode()
        // A queue of several streams plays a new stream: the history entry follows it
        DetailHistory.find(queue)?.let {
            it.title = info.name
            it.url = info.url
        }
        if (!updatedPlaybackOverlay && (queue == vm.playQueue || player?.videoPlayerSelected() == true)) {
            sheet?.updateOverlayData(info.name, info.uploaderName, info.thumbnailUrl)
        }
        if (queue != vm.playQueue || vm.currentInfo?.url == info.url) {
            return
        }
        if (vm.isLoading) {
            // A late response for a previous song must not replace the live selection.
            val selected = queue.item ?: return
            if (pendingPlaybackQueue != null || !info.matchesQueueItem(selected)) return
            vm.cancelLoading()
            isLoading.set(false)
        }
        vm.currentInfo = info
        vm.setInitialData(info.serviceId, info.url, info.name, queue)
        updateNowPlayingBar()
        setAutoPlay(false)
        renderPlayerStreamDelayed(info)
    }

    private fun refreshOverlayFromPlayback(
        queue: PlayQueue? = null,
        info: StreamInfo? = player?.currentStreamInfo?.orElse(null),
    ): Boolean {
        val currentPlayer = player
        val activeQueue = (currentPlayer?.playQueue ?: queue)?.takeIf {
            currentPlayer != null && !it.isDisposed
        }
        val item = activeQueue?.item
        sheet?.setMusicQueue(item != null && activeQueue.isMusicMode)
        updateNowPlayingBar()
        if (item == null) return false
        val content = MiniPlayerContent.from(item, info)
        sheet?.updateOverlayData(content.title, content.uploader, content.thumbnailUrl)
        return true
    }

    override fun onPlayerError(error: PlayerError, isCatchableException: Boolean) {
        if (!isCatchableException) {
            // Leave fullscreen properly
            player?.changeFullscreen(false)
            hideMainPlayerOnLoadingNewStream()
        }
    }

    override fun onServiceStopped() {
        cancelPendingFullscreen()
        pendingMainModeRequest = 0
        clearModeSurfaceCallback()
        sheet?.setPlayPauseImage(false)
        sheet?.setNowPlayingVisible(false)
        sheet?.setMusicQueue(false)
        vm.currentInfo?.let { sheet?.updateOverlayData(it.name, it.uploaderName, it.thumbnailUrl) }
    }

    override fun onFullscreenStateChanged(fullscreen: Boolean) {
        tabs?.onFullscreenChanged(fullscreen)
        updateNowPlayingBar()
        tabs?.sponsorBlockFragment()?.setHostVisible(!fullscreen
            && hosts.sheetState == BottomSheetBehavior.STATE_EXPANDED)
        sheet?.updateDraggableForFullscreen()
        playerView?.setupBrightness()
        val view = playerService?.view
        if (player?.parentActivity == null || view?.parent == null || _binding == null
            || displayedMainPlayerRelation() != Relation.ACTIVE_ITEM) {
            return
        }
        if (fullscreen) {
            hideSystemUiIfNeeded()
        } else {
            playerView?.showSystemUi()
        }
        scrollToTop()
        playerView?.addVideoPlayerView()
    }

    override fun hideSystemUiIfNeeded() {
        playerView?.hideSystemUiIfNeeded()
    }

    // Bottom sheet

    /** The sheet belongs to the activity and is there even while this page has no views. */
    private fun sheetBehavior(): BottomSheetBehavior<FrameLayout>? =
        activity?.findViewById<FrameLayout>(R.id.fragment_player_holder)
            ?.let { BottomSheetBehavior.from(it) }

    private fun onDetailEvent(event: DetailPlayerEvents.Event) {
        val behavior = sheetBehavior() ?: return
        when (event) {
            DetailPlayerEvents.Event.ShowMainPlayer ->
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
            DetailPlayerEvents.Event.HideMainPlayer ->
                behavior.state = BottomSheetBehavior.STATE_HIDDEN
            is DetailPlayerEvents.Event.QueueReceived -> {
                if (player?.playQueue?.item?.uuid == event.entry && showNowPlaying()) {
                    // Metadata can reach the collapsed sheet before the player has a surface.
                    // Even when the right title is already showing, attach the video itself.
                    attachMainPlayerToDisplayedVideo()
                    prepareMainPlayerUi(DeviceUtils.isTv(requireContext()))
                }
            }
            DetailPlayerEvents.Event.PlayerStarted -> {
                // Only show the mini player if the sheet is hidden
                if (behavior.state == BottomSheetBehavior.STATE_HIDDEN) {
                    behavior.state = BottomSheetBehavior.STATE_COLLAPSED
                }
                // Bind again if the service was closed from the notification or mini player
                if (!playerHolder.isBound) {
                    playerHolder.startService(false, this)
                }
            }
            else -> Unit
        }
    }

    /** The page was swiped away: empty it, ready for the next stream. */
    private fun cleanUp() {
        DetailHistory.clear()
        vm.cancelLoading()
        cancelPendingFullscreen()
        playerHolder.stopService()
        pendingPlaybackQueue = null
        vm.setInitialData(0, null, "", null)
        vm.currentInfo = null
        sheet?.setMusicQueue(false)
        sheet?.updateOverlayData(null, null, null)
    }

    // Parts of the page

    private val sponsorBlockDrafts = Bundle()

    private val sponsorBlock = DetailSponsorBlock(this, object : DetailSponsorBlock.Host {
        override val player get() = this@VideoDetailFragment.player
        override val currentInfo get() = vm.currentInfo
        override val sponsorBlockFragment: SponsorBlockFragment?
            get() = tabs?.sponsorBlockFragment()
        override val sponsorBlockDrafts get() = this@VideoDetailFragment.sponsorBlockDrafts
    })

    /** What the parts of the page need to know about the page and the player. */
    private val hosts = object : DetailPlayerViewHost.Host, MiniPlayerSheetController.Host,
        DetailActions.Host, DetailTabsController.Host {

        override val player get() = this@VideoDetailFragment.player
        override val playerService get() = this@VideoDetailFragment.playerService
        override val currentInfo get() = vm.currentInfo
        override val serviceId get() = vm.serviceId
        override val isLoading get() = this@VideoDetailFragment.isLoading.get()
        override val isFullscreen get() = player?.isFullscreen == true

        override fun relatedMusicArtist(info: StreamInfo): String? {
            val queue = player?.playQueue?.takeIf { it.isMusicMode && !it.isDisposed } ?: return null
            val item = queue.item ?: return null
            if (item.serviceId != info.serviceId) return null
            if (item.serviceId != ServiceList.YouTube.serviceId) {
                return "".takeIf { item.url == info.url || item.url == info.originalUrl }
            }
            if (MusicMode.canonicalUrl(item.url) != MusicMode.canonicalUrl(info.url)) return null
            return MusicRecommendations.artistName(item.uploader).ifEmpty {
                MusicRecommendations.artistName(info.uploaderName)
            }
        }

        override var savedSheetState: Int
            get() = sheetStateToSave
            set(value) {
                sheetStateToSave = value
            }

        override val sheetState: Int
            get() = sheetBehavior()?.state ?: sheetStateToSave

        override fun onSheetStateChanged(state: Int) {
            updateNowPlayingBar()
            if (state == BottomSheetBehavior.STATE_COLLAPSED) {
                refreshOverlayFromPlayback()
            }
            tabs?.sponsorBlockFragment()?.setHostVisible(
                state == BottomSheetBehavior.STATE_EXPANDED && !isFullscreen)
        }

        override fun configureSponsorBlockEditor(editor: SponsorBlockFragment) {
            sponsorBlock.configureEditor(editor)
            editor.setHostVisible(sheetState == BottomSheetBehavior.STATE_EXPANDED && !isFullscreen)
        }

        override fun onSheetHidden() = cleanUp()

        override fun returnToActiveItem(): Boolean = showNowPlaying()

        override fun onPlayPauseClicked() {
            val player = player
            if (player != null && !player.isStopped) {
                player.playPause()
                player.hideControls(0, 0)
                playerView?.showSystemUi()
            } else {
                beginStartupTrace()
                autoPlayEnabled = true // forcefully start playing
                openVideoPlayer(false)
            }
            sheet?.setPlayPauseImage(this@VideoDetailFragment.player?.isPlaying == true)
        }

        override fun openUploaderChannel() {
            vm.currentInfo?.let { actions?.openChannel(it.uploaderUrl, it.uploaderName) }
        }

        override fun openBackgroundPlayer() =
            this@VideoDetailFragment.openBackgroundPlayer()

        override fun openPopupPlayer() =
            this@VideoDetailFragment.openPopupPlayer()

        override fun playInMainPlayer() {
            handleMainPlayerPlayFromDetails()
        }
    }
}
