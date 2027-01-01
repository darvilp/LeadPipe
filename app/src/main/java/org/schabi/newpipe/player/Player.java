package org.schabi.newpipe.player;

import static com.google.android.exoplayer2.Player.DISCONTINUITY_REASON_AUTO_TRANSITION;
import static com.google.android.exoplayer2.Player.DISCONTINUITY_REASON_INTERNAL;
import static com.google.android.exoplayer2.Player.DISCONTINUITY_REASON_REMOVE;
import static com.google.android.exoplayer2.Player.DISCONTINUITY_REASON_SEEK;
import static com.google.android.exoplayer2.Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT;
import static com.google.android.exoplayer2.Player.DISCONTINUITY_REASON_SKIP;
import static com.google.android.exoplayer2.Player.DiscontinuityReason;
import static org.schabi.newpipe.extractor.utils.Utils.isNullOrEmpty;
import static org.schabi.newpipe.player.PlayerService.*;
import static org.schabi.newpipe.player.helper.PlayerHelper.*;
import static org.schabi.newpipe.player.helper.PlayerHelper.MinimizeMode.MINIMIZE_ON_EXIT_MODE_BACKGROUND;
import static org.schabi.newpipe.player.helper.PlayerHelper.MinimizeMode.MINIMIZE_ON_EXIT_MODE_NONE;
import static org.schabi.newpipe.player.helper.PlayerHelper.MinimizeMode.MINIMIZE_ON_EXIT_MODE_POPUP;

import android.annotation.SuppressLint;
import android.content.*;
import android.graphics.Bitmap;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.*;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.FragmentManager;
import androidx.preference.PreferenceManager;

import com.google.android.exoplayer2.*;
import com.google.android.exoplayer2.Player.PositionInfo;
import com.google.android.exoplayer2.Tracks;
import com.google.android.exoplayer2.source.MediaSource;
import com.google.android.exoplayer2.text.CueGroup;
import com.google.android.exoplayer2.trackselection.DefaultTrackSelector;
import com.google.android.exoplayer2.ui.AspectRatioFrameLayout;
import com.google.android.exoplayer2.upstream.DefaultBandwidthMeter;
import com.google.android.exoplayer2.util.Util;
import com.google.android.exoplayer2.video.VideoSize;
import com.google.android.material.floatingactionbutton.FloatingActionButton;

import org.schabi.newpipe.App;
import org.schabi.newpipe.BuildConfig;
import org.schabi.newpipe.DownloaderImpl;
import org.schabi.newpipe.MainActivity;
import org.schabi.newpipe.R;
import org.schabi.newpipe.database.stream.model.StreamEntity;
import org.schabi.newpipe.databinding.PlayerBinding;
import org.schabi.newpipe.extractor.*;
import org.schabi.newpipe.extractor.stream.*;
import org.schabi.newpipe.info_list.StreamSegmentAdapter;
import org.schabi.newpipe.ktx.AnimationType;
import org.schabi.newpipe.player.PlayerService.PlayerType;
import org.schabi.newpipe.player.event.PlayerEventListener;
import org.schabi.newpipe.player.event.PlayerServiceEventListener;
import org.schabi.newpipe.player.helper.AudioReactor;
import org.schabi.newpipe.player.helper.BufferAheadSession;
import org.schabi.newpipe.player.helper.CustomRenderersFactory;
import org.schabi.newpipe.player.helper.LoadController;
import org.schabi.newpipe.player.helper.MediaSessionManager;
import org.schabi.newpipe.player.helper.PlayerDataSource;
import org.schabi.newpipe.player.helper.PlayerHelper;
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem;
import org.schabi.newpipe.player.mediasession.PlayerServiceInterface;
import org.schabi.newpipe.player.playback.MediaSourceManager;
import org.schabi.newpipe.player.playback.PlayerMediaSession;
import org.schabi.newpipe.player.playqueue.PlayQueue;
import org.schabi.newpipe.player.playqueue.PlayQueueAdapter;
import org.schabi.newpipe.player.resolver.PlayerQualityResolver;
import org.schabi.newpipe.player.resolver.SourceResolver;
import org.schabi.newpipe.util.*;
import org.schabi.newpipe.views.ExpandableSurfaceView;
import android.widget.TextView;

import java.util.*;
import java.util.stream.Collectors;


public final class Player {
    public static final boolean DEBUG = MainActivity.DEBUG;
    public static final String TAG = Player.class.getSimpleName();

    /*//////////////////////////////////////////////////////////////////////////
    // States
    //////////////////////////////////////////////////////////////////////////*/

    // Playback states live in PlayerPlaybackState.

    /*//////////////////////////////////////////////////////////////////////////
    // Time constants
    //////////////////////////////////////////////////////////////////////////*/

    public static final int PLAY_PREV_ACTIVATION_LIMIT_MILLIS = 5000; // 5 seconds
    public static final int PROGRESS_LOOP_INTERVAL_MILLIS = 1000; // 1 second
    public static final int DEFAULT_CONTROLS_DURATION = 300; // 300 millis
    public static final int DEFAULT_CONTROLS_HIDE_TIME = 2000;  // 2 Seconds
    public static final int DPAD_CONTROLS_HIDE_TIME = 7000;  // 7 Seconds
    public static final int SEEK_OVERLAY_DURATION = 450; // 450 millis

    /*//////////////////////////////////////////////////////////////////////////
    // Other constants
    //////////////////////////////////////////////////////////////////////////*/

    static final int RENDERER_UNAVAILABLE = -1;
    private static final int MAX_RETRY_COUNT = 2;

    /*//////////////////////////////////////////////////////////////////////////
    // Playback
    //////////////////////////////////////////////////////////////////////////*/

    // play queue might be null e.g. while player is starting
    @Nullable private PlayQueue playQueue;

    @Nullable private MediaSourceManager playQueueManager;

    // What is being played right now lives in PlayerMetadataController.

    /*//////////////////////////////////////////////////////////////////////////
    // Player
    //////////////////////////////////////////////////////////////////////////*/

    ExoPlayer simpleExoPlayer;
    private ExoPlayerEventAdapter exoPlayerEventAdapter;
    private AudioReactor audioReactor;
    @Nullable private MediaSessionManager mediaSessionManager;
    private PlayerMediaSession playerMediaSession;

    @NonNull private final DefaultTrackSelector trackSelector;
    @NonNull private final LoadController loadController;
    @NonNull private final DefaultRenderersFactory renderFactory;

    @NonNull private final SourceResolver sourceResolver;
    @NonNull private final PlayerErrorHandler playerErrorHandler;
    @NonNull private final RepeatShuffleController repeatShuffleController;
    @NonNull private final PlayerTracksController tracksController;
    @NonNull private final LiveQualityController liveQualityController;
    @NonNull private final PlayerProgressController progressController;
    @NonNull private final PlayerThumbnailController thumbnailController;
    @NonNull private final PlayerSurfaceController surfaceController;
    @NonNull private final PlayerSabrBackoffCountdown sabrBackoffCountdown;
    @NonNull private final PlayerBroadcastReceiver broadcastReceiverController;
    @NonNull private final PlayerListeners listeners;
    @NonNull private final PlayerPlaybackStateController playbackStateController;
    @NonNull private final PlayerQueueController queueController;
    @NonNull private final PlayerGestureController gestureController;
    @NonNull private final PlayerControlsVisibilityController controlsVisibilityController;
    @NonNull private final AutoQueueController autoQueueController;
    @NonNull private final PlayerStartController startController;
    @NonNull private final QueueCheckpoint queueCheckpoint = new QueueCheckpoint(this);
    @NonNull private final PlayerTransportController transportController;
    @NonNull private final PlayerHistoryController historyController;
    @NonNull private final PlayerClickController clickController;
    @NonNull private final PlayerSourceController sourceController;
    @NonNull private final PlayerLayoutController layoutController;
    @NonNull private final PlayerUiModeController uiModeController;
    @NonNull private final PlayerMetadataController metadataController;

    public final PlayerServiceInterface service; //TODO try to remove and replace everything with context

    /*//////////////////////////////////////////////////////////////////////////
    // Player states
    //////////////////////////////////////////////////////////////////////////*/

    private PlayerType playerType = PlayerType.VIDEO;

    private PlayerPlaybackState currentState = PlayerPlaybackState.PREFLIGHT;
    @NonNull private final PlaybackListenerAdapter playbackListenerAdapter =
            new PlaybackListenerAdapter(this);

    // audio only mode does not mean that player type is background, but that the player was
    // minimized to background but will resume automatically to the original player type
    private boolean isAudioOnly = false;
    private boolean isPrepared = false;
    // Whether the source of a live stream was released because it is not actually playing.
    private boolean liveIdle = false;
    private long startupTraceId;

    // Whether the player is fullscreen and whether the video is vertical live in
    // PlayerUiModeController. The available qualities and the selected one live in
    // PlayerMenuController.

    /*//////////////////////////////////////////////////////////////////////////
    // Views
    //////////////////////////////////////////////////////////////////////////*/

    private PlayerBinding binding;


    // fullscreen player

    /*//////////////////////////////////////////////////////////////////////////
    // Popup menus ("popup" means that they pop up, not that they belong to the popup player)
    //////////////////////////////////////////////////////////////////////////*/

    private PlayerMenuController menuController;

    /*//////////////////////////////////////////////////////////////////////////
    // Popup player
    //////////////////////////////////////////////////////////////////////////*/

    @NonNull private final PopupWindowController popupWindowController;

    /*//////////////////////////////////////////////////////////////////////////
    // Popup player window manager
    //////////////////////////////////////////////////////////////////////////*/

    public static final int IDLE_WINDOW_FLAGS = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            | WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM;
    public static final int ONGOING_PLAYBACK_WINDOW_FLAGS = IDLE_WINDOW_FLAGS
            | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;

    // The popup window state (layout params, window manager, screen size and the
    // drag-to-close overlay) lives in PopupWindowController.

    /*//////////////////////////////////////////////////////////////////////////
    // Gestures
    //////////////////////////////////////////////////////////////////////////*/

    // The gesture detector, the gesture listener, the swipe overlay state and the pinch
    // zoom state live in PlayerGestureController.

    /*//////////////////////////////////////////////////////////////////////////
    // Utils
    //////////////////////////////////////////////////////////////////////////*/

    @NonNull private final Context context;
    @NonNull private final SharedPreferences prefs;


    /*//////////////////////////////////////////////////////////////////////////
    // Constructor
    //////////////////////////////////////////////////////////////////////////*/
    //region Constructor

    /*//////////////////////////////////////////////////////////////////////////
    // SponsorBlock
    //////////////////////////////////////////////////////////////////////////*/

    @NonNull private final SponsorBlockController sponsorBlockController;

    /*//////////////////////////////////////////////////////////////////////////
    // Bullet comments
    //////////////////////////////////////////////////////////////////////////*/

    @NonNull private final BulletCommentsController bulletCommentsController;

    private PlayerDataSource dataSource;
    @Nullable private final BufferAheadSession bufferAhead;
    private final Timeline.Window nextBufferWindow = new Timeline.Window();



    public Player(@NonNull final PlayerServiceInterface service) {
        this.service = service;
        context = service.getInstance();
        App.getApp().preparePlayback();
        prefs = PreferenceManager.getDefaultSharedPreferences(context);

        sponsorBlockController = new SponsorBlockController(this);
        bulletCommentsController = new BulletCommentsController(this);
        listeners = new PlayerListeners(this);
        playbackStateController = new PlayerPlaybackStateController(this);
        queueController = new PlayerQueueController(this);
        progressController = new PlayerProgressController(this);
        thumbnailController = new PlayerThumbnailController(this);
        surfaceController = new PlayerSurfaceController(this);
        sabrBackoffCountdown = new PlayerSabrBackoffCountdown(this);
        broadcastReceiverController = new PlayerBroadcastReceiver(this);

        broadcastReceiverController.setup();

        trackSelector = createTrackSelector();
        dataSource = new PlayerDataSource(context, DownloaderImpl.USER_AGENT,
                new DefaultBandwidthMeter.Builder(context).build());
        bufferAhead = BuildConfig.BUFFER_AHEAD_PROTOTYPE
                ? new BufferAheadSession(Runtime.getRuntime().maxMemory(),
                        BufferAheadSession.NEXT_BYTES) : null;
        loadController = new LoadController(PlayerHelper.getEarlyBufferUs(context), bufferAhead);

        renderFactory = new CustomRenderersFactory(context, prefs.getBoolean(
                context.getString(
                        R.string.always_use_exoplayer_set_output_surface_workaround_key), false));

        if (prefs.getBoolean(context.getString(
                R.string.disable_exoplayer_media_codec_async_queueing_key), false)) {
            renderFactory.forceDisableMediaCodecAsynchronousQueueing();
        }
        renderFactory.setEnableDecoderFallback(true);

        sourceResolver = new SourceResolver(context, dataSource,
                new PlayerQualityResolver(context, this::videoPlayerSelected));
        playerErrorHandler = new PlayerErrorHandler(this);
        repeatShuffleController = new RepeatShuffleController(this);
        tracksController = new PlayerTracksController(this);
        liveQualityController = new LiveQualityController(this);

        popupWindowController = new PopupWindowController(this);
        gestureController = new PlayerGestureController(this);
        controlsVisibilityController = new PlayerControlsVisibilityController(this);
        autoQueueController = new AutoQueueController(this);
        startController = new PlayerStartController(this);
        transportController = new PlayerTransportController(this);
        historyController = new PlayerHistoryController(this);
        clickController = new PlayerClickController(this);
        sourceController = new PlayerSourceController(this);
        layoutController = new PlayerLayoutController(this);
        uiModeController = new PlayerUiModeController(this);
        metadataController = new PlayerMetadataController(this);
    }

    //endregion



    /*//////////////////////////////////////////////////////////////////////////
    // Setup and initialization
    //////////////////////////////////////////////////////////////////////////*/
    //region Setup and initialization

    public void setupFromView(@NonNull final PlayerBinding playerBinding) {
        initViews(playerBinding);
        if (exoPlayerIsNull()) {
            initPlayer(true);
        }
        initListeners();

        gestureController.setupSeekOverlay();
    }

    private void initViews(@NonNull final PlayerBinding playerBinding) {
        binding = playerBinding;
        tracksController.setupSubtitleView();

        // Created here because it needs the binding, unlike the other controllers.
        menuController = new PlayerMenuController(this);

        layoutController.initViews(playerBinding);
        menuController.updateDisplayModeButtonText();
    }

    void initPlayer(final boolean playOnReady) {
        if (DEBUG) {
            Log.d(TAG, "initPlayer() called with: playOnReady = [" + playOnReady + "]");
        }

        simpleExoPlayer = new ExoPlayer.Builder(context, renderFactory)
                .setTrackSelector(trackSelector)
                .setLoadControl(loadController)
                .build();
        exoPlayerEventAdapter = new ExoPlayerEventAdapter(this);
        simpleExoPlayer.addListener(exoPlayerEventAdapter);
        simpleExoPlayer.setPlayWhenReady(playOnReady);
        simpleExoPlayer.setSeekParameters(PlayerHelper.getSeekParameters(context));
        simpleExoPlayer.setWakeMode(C.WAKE_MODE_NETWORK);
        simpleExoPlayer.setHandleAudioBecomingNoisy(true);


        audioReactor = new AudioReactor(context, simpleExoPlayer);

        broadcastReceiverController.register();

        // Setup video view
        surfaceController.setupVideoSurface();

        // enable media tunneling
        if (PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean(context.getString(R.string.disable_media_tunneling_key), false)) {
            Log.d(TAG, "[" + Util.DEVICE_DEBUG_INFO + "] "
                    + "media tunneling disabled by user preference");
        } else if (DeviceUtils.shouldSupportMediaTunneling()) {
            trackSelector.setParameters(trackSelector.buildUponParameters()
                    .setTunnelingEnabled(true));
        } else {
            Log.d(TAG, "[" + Util.DEVICE_DEBUG_INFO + "] does not support media tunneling");
        }
    }

    private DefaultTrackSelector createTrackSelector() {
        return new DefaultTrackSelector(context, PlayerHelper.getQualitySelector());
    }

    void setupMediaSession() {
        playerMediaSession = new PlayerMediaSession(this, simpleExoPlayer);
        mediaSessionManager = new MediaSessionManager(context, simpleExoPlayer,
                playerMediaSession, service.getMediaSession(),
                service.getMediaBrowserPlaybackPreparer());
    }

    private void initListeners() {
        clickController.setup();

        gestureController.setup();

        layoutController.setupWindowInsets();
    }


    //endregion



    /*//////////////////////////////////////////////////////////////////////////
    // Playback initialization via intent
    //////////////////////////////////////////////////////////////////////////*/
    //region Playback initialization via intent

    public void handleIntent(@NonNull final Intent intent) {
        startController.handleIntent(intent);
    }
    //endregion



    /*//////////////////////////////////////////////////////////////////////////
    // Destroy and recovery
    //////////////////////////////////////////////////////////////////////////*/
    //region Destroy and recovery

    void destroyPlayer() {
        thumbnailController.clearThumbnail();
        if (bufferAhead != null) {
            bufferAhead.invalidate();
        }
        queueCheckpoint.detach();
        sourceController.setSourceSwitchRecoveryItem(null);
        if (DEBUG) {
            Log.d(TAG, "destroyPlayer() called");
        }

        sponsorBlockController.clearEditing();
        liveIdle = false;
        stopSabrBackoffCountdown();
        surfaceController.cleanupVideoSurface();

        if (!exoPlayerIsNull()) {
            simpleExoPlayer.removeListener(exoPlayerEventAdapter);
            // The binding and the cues replayed on surface changes outlive ExoPlayer.
            layoutController.onCues(CueGroup.EMPTY_TIME_ZERO);
            exoPlayerEventAdapter = null;
            if (audioReactor != null) {
                audioReactor.dispose();
            }
            simpleExoPlayer.stop();
            simpleExoPlayer.release();
        }
        if (progressController.isProgressLoopRunning()) {
            progressController.stopProgressLoop();
        }
        if (playQueue != null) {
            playQueue.dispose();
        }
        if (playQueueManager != null) {
            playQueueManager.dispose();
        }
        if (mediaSessionManager != null) {
            mediaSessionManager.dispose();
            mediaSessionManager = null;
            playerMediaSession = null;
        }

        queueController.disposeAdapters();
        progressController.releasePreviewThumbnails();
        bulletCommentsController.destroy();
        autoQueueController.cancelEnqueueTimer();
        autoQueueController.clearMusicSearch();
        dataSource.disconnectWebSocketClients();
    }

    public void destroy() {
        org.schabi.newpipe.player.playqueue.DurableQueueStore.cancelLauncherRestore();
        startController.discardPendingRequests();
        startController.cancelModeRequest();
        playerErrorHandler.clearRecoveryReport();
        if (DEBUG) {
            Log.d(TAG, "destroy() called");
        }
        
        // Close popup menus before destroying to prevent crash
        closeAllPopupMenus();
        
        destroyPlayer();
        broadcastReceiverController.unregister();
        autoQueueController.destroy();
        sponsorBlockController.destroy();

        historyController.clear();
        progressController.stopProgressLoop();
        if (binding != null) {
            binding.endScreen.setImageBitmap(null);
        }

    }

    public long requestMainPlaybackMode() {
        return startController.requestMainPlaybackMode();
    }

    public boolean isMainPlaybackModeRequestCurrent(final long request) {
        return startController.isMainPlaybackModeRequestCurrent(request);
    }

    public boolean isModeSwitchReady() {
        return startController.isModeSwitchReady();
    }

    public boolean switchPlaybackMode(@NonNull final PlayerType target) {
        return startController.switchPlaybackMode(target);
    }

    public void setRecovery() {
        if (playQueue == null || exoPlayerIsNull()
                || playQueue.getIndex() != simpleExoPlayer.getCurrentMediaItemIndex()
                || (getCurrentItem() != null && !getCurrentItem().equals(playQueue.getItem()))) {
            // A queue selection can precede ExoPlayer's timeline update. Do not save the old
            // item's position on the newly selected entry.
            return;
        }

        final int queuePos = playQueue.getIndex();
        final long windowPos = simpleExoPlayer.getCurrentPosition();
        final long duration = simpleExoPlayer.getDuration();

        final long newPos = Math.max(0, duration == C.TIME_UNSET
                ? windowPos : Math.min(windowPos, duration));
        setRecovery(queuePos, newPos);
    }

    private void setRecovery(final int queuePos, final long windowPos) {
        if (playQueue.size() <= queuePos) {
            return;
        }

        if (DEBUG) {
            Log.d(TAG, "Setting recovery, queue: " + queuePos + ", pos: " + windowPos);
        }
        playQueue.setRecovery(queuePos, windowPos);
    }

    void reloadPlayQueueManager() {
        if (playQueueManager != null) {
            playQueueManager.dispose();
        }

        if (playQueue != null) {
            if (bufferAhead != null) {
                bufferAhead.invalidate();
                updateBufferAheadWindow();
            }
            playQueueManager = new MediaSourceManager(context, playbackListenerAdapter, playQueue);
        }
    }

    /**
     * Whether the source of a live stream was released because it is not actually playing.
     *
     * <p>A live stream is stateless: while it is paused there is no position worth preserving, so
     * {@link #enterLiveIdle()} releases the ExoPlayer source (which stops the manifest / playlist
     * refresh and the segment downloads) and disconnects the live-only connections. The source is
     * rebuilt by {@link #exitLiveIdle()} on the next play request.</p>
     */
    boolean isLiveIdle() {
        return liveIdle;
    }

    /**
     * Stops a live stream that is not actually playing.
     *
     * <p>VOD playback is deliberately not affected: there, keeping the source prepared is what
     * makes resuming instant, so buffering while paused is desirable.</p>
     */
    void enterLiveIdle() {
        if (liveIdle || exoPlayerIsNull() || !isCurrentStreamLive()) {
            return;
        }

        liveIdle = true;
        // A live stream resumes at the live edge, not at the position it happened to be paused at.
        if (playQueue != null) {
            playQueue.unsetRecovery(playQueue.getIndex());
        }
        // The live chat extractor owns its own connection/poll and is not driven by ExoPlayer.
        bulletCommentsController.disconnect();
        dataSource.disconnectWebSocketClients();
        // Releasing the source is what actually stops the manifest / playlist refresh and the
        // segment downloads ExoPlayer would otherwise keep doing for a prepared live source.
        simpleExoPlayer.stop();
        if (playQueueManager != null) {
            playQueueManager.dispose();
            playQueueManager = null;
        }
    }

    /**
     * Rebuilds the source that {@link #enterLiveIdle()} released. Playback only starts once the
     * caller asks the player to play.
     */
    void exitLiveIdle() {
        if (!liveIdle || exoPlayerIsNull()) {
            return;
        }

        final PlayerMediaItem selected = playQueue == null ? null : playQueue.getItem();
        if (selected != null && StreamTypeUtil.isLiveStream(selected.getStreamType())) {
            playQueue.unsetRecovery(playQueue.getIndex());
        }
        liveIdle = false;
        reloadPlayQueueManager();
    }

    private boolean isCurrentStreamLive() {
        final PlayerMediaItem item = getCurrentItem();
        if (item != null && StreamTypeUtil.isLiveStream(item.getStreamType())) {
            return true;
        }
        final StreamInfo info = getCurrentStreamInfo().orElse(null);
        return info != null && StreamTypeUtil.isLiveStream(info.getStreamType());
    }

    void onPlaybackShutdown() {
        startController.cancelModeRequest();
        if (DEBUG) {
            Log.d(TAG, "onPlaybackShutdown() called");
        }
        // destroys the service, which in turn will destroy the player
        service.stopService();
    }

    public void smoothStopPlayer() {
        // Pausing would make transition from one stream to a new stream not smooth, so only stop
        simpleExoPlayer.stop();
    }
    //endregion



    /*//////////////////////////////////////////////////////////////////////////
    // Player type specific setup
    //////////////////////////////////////////////////////////////////////////*/
    //region Player type specific setup

    void initVideoPlayer() {
        uiModeController.initVideoPlayer();
    }

    @SuppressLint("RtlHardcoded")
    void initPopup() {
        popupWindowController.initPopup();
    }

    @SuppressLint("RtlHardcoded")
    void initPopupCloseOverlay() {
        popupWindowController.initPopupCloseOverlay();
    }
    //endregion



    /*//////////////////////////////////////////////////////////////////////////
    // Elements visibility and size: popup and main players have different look
    //////////////////////////////////////////////////////////////////////////*/
    //region Elements visibility and size: popup and main players have different look
    // The decisions themselves live in PlayerLayoutController, these are only delegates.

    /**
     * This method ensures that popup and main players have different look.
     * We use one layout for both players and need to decide what to show and what to hide.
     * Additional measuring should be done inside {@link #setupElementsSize}.
     */
    void setupElementsVisibility() {
        layoutController.setupElementsVisibility();
    }

    /**
     * Changes padding, size of elements based on player selected right now.
     * Popup player has small padding in comparison with the main player
     */
    void setupElementsSize() {
        layoutController.setupElementsSize();
    }

    //endregion



    /*//////////////////////////////////////////////////////////////////////////
    // Thumbnail loading
    //////////////////////////////////////////////////////////////////////////*/
    //region Thumbnail loading

    public void updateEndScreenThumbnail() {
        thumbnailController.updateEndScreenThumbnail();
    }
    //endregion



    /*//////////////////////////////////////////////////////////////////////////
    // Popup player utils
    //////////////////////////////////////////////////////////////////////////*/
    //region Popup player utils

    public void checkPopupPositionBounds() {
        popupWindowController.checkPopupPositionBounds();
    }

    public void updateScreenSize() {
        popupWindowController.updateScreenSize();
    }

    /**
     * Changes the size of the popup based on the width.
     * @param width the new width, height is calculated with
     *              {@link PlayerHelper#getMinimumVideoHeight(float)}
     */
    public void changePopupSize(final int width) {
        popupWindowController.changePopupSize(width);
    }

    void changePopupWindowFlags(final int flags) {
        popupWindowController.changePopupWindowFlags(flags);
    }

    public void closePopup() {
        popupWindowController.closePopup();
    }

    public void removePopupFromView() {
        popupWindowController.removePopupFromView();
    }

    //endregion



    /*//////////////////////////////////////////////////////////////////////////
    // Playback parameters
    //////////////////////////////////////////////////////////////////////////*/
    //region Playback parameters

    public float getPlaybackSpeed() {
        return getPlaybackParameters().speed;
    }

    public void setPlaybackSpeed(final float speed) {
        setPlaybackParameters(speed, getPlaybackPitch(), getPlaybackSkipSilence());
    }

    public float getPlaybackPitch() {
        return getPlaybackParameters().pitch;
    }

    public boolean getPlaybackSkipSilence() {
        return !exoPlayerIsNull() && simpleExoPlayer.getSkipSilenceEnabled();
    }

    public PlayerPlaybackParameters getPlaybackParameters() {
        if (exoPlayerIsNull()) {
            return new PlayerPlaybackParameters(1f, 1f);
        }
        final PlaybackParameters parameters = simpleExoPlayer.getPlaybackParameters();
        return new PlayerPlaybackParameters(parameters.speed, parameters.pitch);
    }

    /**
     * Sets the playback parameters of the player, and also saves them to shared preferences.
     * Speed and pitch are rounded up to 2 decimal places before being used or saved.
     *
     * @param speed       the playback speed, will be rounded to up to 2 decimal places
     * @param pitch       the playback pitch, will be rounded to up to 2 decimal places
     * @param skipSilence skip silence during playback
     */
    public void setPlaybackParameters(final float speed, final float pitch,
                                      final boolean skipSilence) {
        final float roundedSpeed = Math.round(speed * 100.0f) / 100.0f;
        final float roundedPitch = Math.round(pitch * 100.0f) / 100.0f;

        savePlaybackParametersToPrefs(this, roundedSpeed, roundedPitch, skipSilence);
        simpleExoPlayer.setPlaybackParameters(
                new PlaybackParameters(roundedSpeed, roundedPitch));
        simpleExoPlayer.setSkipSilenceEnabled(skipSilence);
    }
    //endregion



    /*//////////////////////////////////////////////////////////////////////////
    // Progress loop and updates
    //////////////////////////////////////////////////////////////////////////*/
    //region Progress loop and updates

    public void triggerProgressUpdate() {
        progressController.triggerProgressUpdate();
    }

    public void triggerProgressUpdate(final boolean isRewind) {
        progressController.triggerProgressUpdate(isRewind);
    }

    void triggerProgressUpdate(final boolean isRewind,
                               final boolean isGracedRewind,
                               final boolean bypassSecondaryMode,
                               final boolean isUnSkip) {
        progressController.triggerProgressUpdate(isRewind, isGracedRewind,
                bypassSecondaryMode, isUnSkip);
    }

    public void saveWasPlaying() {
        progressController.saveWasPlaying();
    }
    //endregion



    /*//////////////////////////////////////////////////////////////////////////
    // Controls showing / hiding
    //////////////////////////////////////////////////////////////////////////*/
    //region Controls showing / hiding

    public boolean isControlsVisible() {
        return controlsVisibilityController.isControlsVisible();
    }

    public void showControlsThenHide() {
        controlsVisibilityController.showControlsThenHide();
    }

    public void showControls(final long duration) {
        controlsVisibilityController.showControls(duration);
    }

    public void hideControls(final long duration, final long delay) {
        controlsVisibilityController.hideControls(duration, delay);
    }

    void showOrHideButtons() {
        controlsVisibilityController.showOrHideButtons();
    }

    void showSystemUIPartially() {
        controlsVisibilityController.showSystemUIPartially();
    }

    void hideSystemUIIfNeeded() {
        controlsVisibilityController.hideSystemUIIfNeeded();
    }
    //endregion



    /*//////////////////////////////////////////////////////////////////////////
    // Playback states
    //////////////////////////////////////////////////////////////////////////*/
    //region Playback states
    void onPlayWhenReadyChanged(final boolean playWhenReady, final int reason) {
        playbackStateController.onPlayWhenReadyChanged(playWhenReady, reason);
    }

    void onPlaybackStateChanged(final int playbackState) {
        if (playbackState == com.google.android.exoplayer2.Player.STATE_READY) {
            playerErrorHandler.clearRecoveryReport();
        }
        playbackStateController.onPlaybackStateChanged(playbackState);
    }

    void onIsLoadingChanged(final boolean isLoading) {
        playbackStateController.onIsLoadingChanged(isLoading);
    }

    void onPlaybackBlock() {
        playbackStateController.onPlaybackBlock();
    }

    void onPlaybackUnblock(final MediaSource mediaSource) {
        playbackStateController.onPlaybackUnblock(mediaSource);
    }

    public void changeState(final PlayerPlaybackState state) {
        playbackStateController.changeState(state);
    }

    void onBuffering() {
        playbackStateController.onBuffering();
    }

    public void startBCPlayer() {
        playbackStateController.startBCPlayer();
    }

    public void pauseBCPlayer() {
        playbackStateController.pauseBCPlayer();
    }

    void startSabrBackoffCountdown() {
        sabrBackoffCountdown.start();
    }

    void stopSabrBackoffCountdown() {
        sabrBackoffCountdown.stop();
    }

    void clearCurrentMediaItems() {
        metadataController.clearCurrentMediaItems();
        thumbnailController.clearThumbnail();
    }

    void setCurrentItem(@Nullable final PlayerMediaItem item) {
        metadataController.setCurrentItem(item);
    }
    //endregion



    /*//////////////////////////////////////////////////////////////////////////
    // Repeat and shuffle
    //////////////////////////////////////////////////////////////////////////*/
    //region Repeat and shuffle

    public void onRepeatClicked() {
        repeatShuffleController.onRepeatClicked();
    }

    public void onShuffleClicked() {
        repeatShuffleController.onShuffleClicked();
    }

    public RepeatMode getRepeatMode() {
        return repeatShuffleController.getRepeatMode();
    }

    public void setRepeatMode(final RepeatMode repeatMode) {
        repeatShuffleController.setRepeatMode(repeatMode);
    }

    void onRepeatModeChanged(final int repeatMode) {
        repeatShuffleController.onRepeatModeChanged(repeatMode);
        queueCheckpoint.request();
    }

    void onShuffleModeEnabledChanged(final boolean shuffleModeEnabled) {
        repeatShuffleController.onShuffleModeEnabledChanged(shuffleModeEnabled);
        queueCheckpoint.request();
    }

    void onShuffleOrRepeatModeChanged() {
        if (playerMediaSession != null) {
            playerMediaSession.refresh();
        }
        notifyPlaybackUpdateToListeners();
        NotificationUtil.getInstance().createNotificationIfNeededAndUpdate(this, false);
    }
    //endregion



    /*//////////////////////////////////////////////////////////////////////////
    // Playlist append
    //////////////////////////////////////////////////////////////////////////*/
    //region Playlist append

    public void onAddToPlaylistClicked(@NonNull final FragmentManager fragmentManager) {
        clickController.onAddToPlaylistClicked(fragmentManager);
    }
    //endregion



    /*//////////////////////////////////////////////////////////////////////////
    // Mute / Unmute
    //////////////////////////////////////////////////////////////////////////*/
    //region Mute / Unmute

    public void onMuteUnmuteButtonClicked() {
        clickController.onMuteUnmuteButtonClicked();
    }

    boolean isMuted() {
        return !exoPlayerIsNull() && simpleExoPlayer.getVolume() == 0;
    }
    //endregion

    /*//////////////////////////////////////////////////////////////////////////
    // ExoPlayer listeners (that didn't fit in other categories)
    //////////////////////////////////////////////////////////////////////////*/
    //region ExoPlayer listeners (that didn't fit in other categories)

    /**
     * Forwards an ExoPlayer events callback. What the callback decides about the currently
     * playing metadata lives in {@link PlayerMetadataController#onEvents}.
     */
    void onEvents(@NonNull final com.google.android.exoplayer2.Player exoPlayer,
                  @NonNull final com.google.android.exoplayer2.Player.Events events) {
        updateBufferAheadWindow();
        metadataController.onEvents(exoPlayer, events);
        if (events.containsAny(ExoPlayer.EVENT_IS_PLAYING_CHANGED,
                ExoPlayer.EVENT_PLAYBACK_PARAMETERS_CHANGED, ExoPlayer.EVENT_REPEAT_MODE_CHANGED)
                && !exoPlayerIsNull() && binding != null) {
            transportController.updatePlaybackEndTime(exoPlayer.getCurrentPosition());
        }
    }

    void onTracksChanged(@NonNull final Tracks tracks) {
        if (DEBUG) {
            Log.d(TAG, "ExoPlayer - onTracksChanged(), "
                    + "track group size = " + tracks.getGroups().size());
        }
        autoQueueController.cancelEnqueueTimer();
        tracksController.onTextTracksChanged(tracks);
        tracksController.onAudioTracksChanged();
        liveQualityController.onTracksChanged(tracks);
    }

    void onPlaybackParametersChanged(
            @NonNull final PlaybackParameters playbackParameters) {
        layoutController.onPlaybackParametersChanged(playbackParameters);
    }

    void onPositionDiscontinuity(@NonNull final PositionInfo oldPosition,
                                 @NonNull final PositionInfo newPosition,
                                 @DiscontinuityReason final int discontinuityReason) {
        if (DEBUG) {
            Log.d(TAG, "ExoPlayer - onPositionDiscontinuity() called with "
                    + "oldPositionIndex = [" + oldPosition.mediaItemIndex + "], "
                    + "oldPositionMs = [" + oldPosition.positionMs + "], "
                    + "newPositionIndex = [" + newPosition.mediaItemIndex + "], "
                    + "newPositionMs = [" + newPosition.positionMs + "], "
                    + "discontinuityReason = [" + discontinuityReason + "]");
        }
        if (playQueue == null) {
            return;
        }
        queueCheckpoint.request();

        if (oldPosition.mediaItemIndex != newPosition.mediaItemIndex) {
            sponsorBlockController.clearEditing();
        }

        // Refresh the playback if there is a transition to the next video
        final int newIndex = newPosition.mediaItemIndex;
        if (discontinuityReason == DISCONTINUITY_REASON_SEEK
                || discontinuityReason == DISCONTINUITY_REASON_SEEK_ADJUSTMENT) {
            bulletCommentsController.seek(newPosition.positionMs);
        }
        switch (discontinuityReason) {
            case DISCONTINUITY_REASON_AUTO_TRANSITION:
            case DISCONTINUITY_REASON_REMOVE:
                // When player is in single repeat mode and a period transition occurs,
                // we need to register a view count here since no metadata has changed
                if (getRepeatMode() == RepeatMode.ONE && newIndex == playQueue.getIndex()) {
                    registerStreamViewed();
                    break;
                }
            case DISCONTINUITY_REASON_SEEK:
                if (DEBUG) {
                    Log.d(TAG, "ExoPlayer - onSeekProcessed() called");
                }
                if (isPrepared) {
                    saveStreamProgressState();
                }
            case DISCONTINUITY_REASON_SEEK_ADJUSTMENT:
            case DISCONTINUITY_REASON_INTERNAL:
                // Source replacement may still report the previous ExoPlayer index after an
                // explicit queue selection. Only playback navigation can adopt a new index.
                if (!getCurrentState().isBlocked() && newIndex != playQueue.getIndex()
                        && shouldAdoptPlayerIndex(discontinuityReason)) {
                    saveStreamProgressStateCompleted(); // current stream has ended
                    playQueue.setIndex(newIndex);
                }
                break;
            case DISCONTINUITY_REASON_SKIP:
                break; // only makes Android Studio linter happy, as there are no ads
        }
        if (isPrepared && getCurrentState().isPaused()) {
            final long positionMs = Math.max(0, newPosition.positionMs);
            transportController.updatePlayBackElementsCurrentDuration(
                    (int) Math.min(positionMs, Integer.MAX_VALUE));
        } else {
            transportController.updatePlaybackEndTime(newPosition.positionMs);
        }
    }

    static boolean shouldAdoptPlayerIndex(@DiscontinuityReason final int reason) {
        return reason == DISCONTINUITY_REASON_AUTO_TRANSITION
                || reason == DISCONTINUITY_REASON_SEEK
                || reason == DISCONTINUITY_REASON_SEEK_ADJUSTMENT;
    }

    void onRenderedFirstFrame() {
        PlaybackStartupTrace.finish(startupTraceId);
        layoutController.onRenderedFirstFrame();
    }

    void onCues(@NonNull final CueGroup cueGroup) {
        layoutController.onCues(cueGroup);
    }

    boolean retryFailedItem() {
        return playerErrorHandler.retryOnRequest();
    }

    public void onPrepare() {
        if (!exoPlayerIsNull() && !retryFailedItem()) {
            playbackStateController.prepare();
        }
    }

    void setPlayWhenReady(final boolean playWhenReady) {
        playbackStateController.setPlayWhenReady(playWhenReady);
    }
    //endregion



    /*//////////////////////////////////////////////////////////////////////////
    // Errors
    //////////////////////////////////////////////////////////////////////////*/
    //region Errors

    /**
     * Process exceptions produced by ExoPlayer. The playback error policy lives in
     * {@link PlayerErrorHandler}.
     */
    void onPlayerError(@NonNull final PlaybackException error) {
        playerErrorHandler.onPlayerError(error);
    }
    //endregion



    /*//////////////////////////////////////////////////////////////////////////
    // Playback position and seek
    //////////////////////////////////////////////////////////////////////////*/
    //region Playback position and seek

    /**
     * Sets the current duration into the corresponding elements.
     * @param currentProgress
     */
    void updatePlayBackElementsCurrentDuration(final int currentProgress) {
        transportController.updatePlayBackElementsCurrentDuration(currentProgress);
    }

    void onPlaybackProgress() {
        queueCheckpoint.tick();
        if (playQueueManager != null) {
            playQueueManager.onPlaybackProgress();
        }
    }

    boolean isApproachingPlaybackEdge(final long timeToEndMillis) {
        return transportController.isApproachingPlaybackEdge(timeToEndMillis);
    }

    /**
     * Checks if the current playback is a livestream AND is playing at or beyond the live edge.
     *
     * @return whether the livestream is playing at or beyond the edge
     */
    @SuppressWarnings("BooleanMethodIsAlwaysInverted")
    public boolean isLiveEdge() {
        return transportController.isLiveEdge();
    }

    void onPlaybackSynchronize(@NonNull final PlayerMediaItem item, final boolean wasBlocked) {
        playerErrorHandler.onItemSynchronized(item.getUuid());
        transportController.onPlaybackSynchronize(item, wasBlocked);
    }

    public boolean shouldSeek() {
        return !prefs.getBoolean(context.getString(R.string.always_start_from_beginning_key), false);
    }

    boolean isCurrentStreamSabr() {
        return sourceController.isCurrentStreamSabr();
    }

    public void seekTo(final long positionMillis) {
        transportController.seekTo(positionMillis);
    }

    /**
     * Seeks an explicit playback link in the current queue without starting a replacement queue.
     * The caller has already matched the link to the selected queue entry.
     */
    public boolean seekActiveQueueFromLink(final long positionMillis) {
        if (isStopped() || playQueue == null || playQueue.isDisposed()
                || playQueue.size() < 2 || playQueue.getItem() == null
                || !playQueue.getItem().equals(getCurrentItem())
                || playQueue.getIndex() != simpleExoPlayer.getCurrentMediaItemIndex()) {
            return false;
        }
        final long duration = simpleExoPlayer.getDuration();
        final long position = duration == C.TIME_UNSET
                ? positionMillis : Math.min(positionMillis, duration);
        playQueue.setRecovery(playQueue.getIndex(), position);
        simpleExoPlayer.seekTo(playQueue.getIndex(), position);
        setPlayWhenReady(true);
        return true;
    }

    public void seekToDefault() {
        transportController.seekToDefault();
    }

    /**
     * Sets the video duration time into all control components (e.g. seekbar).
     *
     * @param duration
     */
    void setVideoDurationToControls(final int duration) {
        transportController.setVideoDurationToControls(duration);
    }
    //endregion



    /*//////////////////////////////////////////////////////////////////////////
    // Player actions (play, pause, previous, fast-forward, ...)
    //////////////////////////////////////////////////////////////////////////*/
    //region Player actions (play, pause, previous, fast-forward, ...)

    public void play() {
        transportController.play();
    }

    public void pause() {
        transportController.pause();
    }

    public void playPause() {
        transportController.playPause();
    }

    public void setSponsorBlockEditing(@NonNull final Object owner,
                                      @NonNull final String videoUrl,
                                      final boolean editing) {
        sponsorBlockController.setEditing(owner, videoUrl, editing);
    }

    public void playPrevious() {
        transportController.playPrevious();
    }

    public void playNext() {
        transportController.playNext();
    }

    public void fastForward() {
        transportController.fastForward();
    }

    public void fastRewind() {
        transportController.fastRewind();
    }
    //endregion



    /*//////////////////////////////////////////////////////////////////////////
    // StreamInfo history: views and progress
    //////////////////////////////////////////////////////////////////////////*/
    //region StreamInfo history: views and progress

    private void registerStreamViewed() {
        historyController.registerStreamViewed();
    }

    public void saveStreamProgressState() {
        historyController.saveStreamProgressState();
    }

    public void saveStreamProgressStateCompleted() {
        historyController.saveStreamProgressStateCompleted();
    }
    //endregion



    /*//////////////////////////////////////////////////////////////////////////
    // Metadata
    //////////////////////////////////////////////////////////////////////////*/
    //region Metadata
    // What is being played and the fan out of a new StreamInfo live in
    // PlayerMetadataController, these are only delegates.
    @NonNull
    String getVideoUrl() {
        return metadataController.getVideoUrl();
    }

    @NonNull
    String getVideoUrlAtCurrentTime() {
        return metadataController.getVideoUrlAtCurrentTime();
    }

    @NonNull
    public String getVideoTitle() {
        return metadataController.getVideoTitle();
    }

    @NonNull
    public String getUploaderName() {
        return metadataController.getUploaderName();
    }

    @Nullable
    public Bitmap getThumbnail() {
        return thumbnailController.getThumbnail();
    }
    //endregion



    /*//////////////////////////////////////////////////////////////////////////
    // Play queue, segments and streams
    //////////////////////////////////////////////////////////////////////////*/
    //region Play queue, segments and streams

    public void selectQueueItem(final PlayerMediaItem item) {
        if (playQueue == null || exoPlayerIsNull()) {
            return;
        }

        final int index = playQueue.indexOf(item);
        if (index == -1) {
            return;
        }

        if (playQueue.getIndex() == index && simpleExoPlayer.getCurrentMediaItemIndex() == index) {
            seekToDefault();
        } else {
            saveStreamProgressState();
        }
        playQueue.setIndex(index);
    }

    void onPlayQueueEdited() {
        autoQueueController.onAllMusicQueueEdited();
        updateBufferAheadWindow();
        notifyPlaybackUpdateToListeners();
        showOrHideButtons();
        NotificationUtil.getInstance().createNotificationIfNeededAndUpdate(this, false);
    }

    public void closeItemsList() {
        queueController.closeItemsList();
    }

    int getNearestStreamSegmentPosition(final long playbackPosition) {
        return queueController.getNearestStreamSegmentPosition(playbackPosition);
    }

    @Nullable
    MediaSource sourceOf(final PlayerMediaItem item, final StreamInfo info) {
        final long recoveryPosition = playQueue == null
                ? PlayQueue.RECOVERY_UNSET : playQueue.getRecoveryPosition(item);
        final long initialPositionMs = (shouldSeek()
                || item.equals(sourceController.getSourceSwitchRecoveryItem()))
                && recoveryPosition != PlayQueue.RECOVERY_UNSET
                ? recoveryPosition : 0;
        final boolean musicQueue = service instanceof PlayerServiceForAuto
                || (playQueue != null && playQueue.isMusicMode());
        if (bufferAhead == null) {
            return sourceResolver.resolve(playerType, isAudioOnly, info, initialPositionMs,
                    startupTraceId, musicQueue);
        }
        final BufferAheadSession.Source scope = bufferAhead.source(item.getUuid(),
                !StreamTypeUtil.isLiveStream(info.getStreamType()) && info.getDuration() > 0);
        final MediaSource resolved = dataSource.withBufferAheadSource(scope,
                () -> sourceResolver.resolve(playerType, isAudioOnly, info, initialPositionMs,
                        startupTraceId, musicQueue));
        return resolved == null ? null : scope.wrap(resolved);
    }

    void updateBufferAheadWindow() {
        if (bufferAhead == null || playQueue == null || exoPlayerIsNull()) {
            return;
        }
        final PlayQueueAdapter adapter = getPlayQueueAdapter();
        final PlayerMediaItem current = playQueue.getItem();
        if (current == null) {
            bufferAhead.setWindow(null, null, false);
            if (adapter != null) {
                adapter.setNextBuffer(C.INDEX_UNSET, 0);
            }
            return;
        }
        final MediaItem playing = simpleExoPlayer.getCurrentMediaItem();
        final boolean sameItem = playing != null && current.getUuid().equals(playing.mediaId);
        final int nextIndex = sameItem && !playQueue.hasMusicNext()
                && getRepeatMode() != RepeatMode.ONE
                ? simpleExoPlayer.getNextMediaItemIndex() : C.INDEX_UNSET;
        final PlayerMediaItem next = playQueue.getItem(nextIndex);
        final boolean complete = sameItem && isCurrentFullyBuffered();
        if (bufferAhead.setWindow(current.getUuid(), next == null ? null : next.getUuid(), complete)) {
            if (complete && next != null && bufferAhead.canExtendCurrent(current.getUuid())) {
                Log.d("BufferAhead", "Current item is fully buffered; remainingMillis="
                        + (simpleExoPlayer.getDuration() - simpleExoPlayer.getCurrentPosition()));
            }
            if (playQueueManager != null) {
                playQueueManager.requestSourceLoad();
            }
        }
        if (adapter != null) {
            int percent = 0;
            if (complete && next != null) {
                // The player timeline can briefly lag behind a queue edit. Match the slot ID.
                simpleExoPlayer.getCurrentTimeline().getWindow(nextIndex, nextBufferWindow);
                percent = bufferAhead.nextBufferPercent(nextBufferWindow.mediaItem.mediaId,
                        nextBufferWindow.getDurationMs(),
                        simpleExoPlayer.getDuration() - simpleExoPlayer.getCurrentPosition(),
                        simpleExoPlayer.getTotalBufferedDuration());
            }
            adapter.setNextBuffer(nextIndex, percent);
        }
    }

    boolean canPrepareQueueItem(final PlayerMediaItem item) {
        if (bufferAhead == null || playQueue == null || item.equals(playQueue.getItem())) {
            return true;
        }
        final PlayerMediaItem current = playQueue.getItem();
        // stop() retains the old timeline during a source reload. Wait for the replacement
        // before deciding whether the next item can start writing to the buffer cache.
        if (isStopped() || current == null) {
            return false;
        }
        final MediaItem playing = simpleExoPlayer.getCurrentMediaItem();
        if (playing == null || !current.getUuid().equals(playing.mediaId)) {
            return false;
        }
        if (!bufferAhead.canExtendCurrent(current.getUuid())) {
            return true;
        }
        return getRepeatMode() != RepeatMode.ONE
                && item.equals(playQueue.getItem(simpleExoPlayer.getNextMediaItemIndex()))
                && isCurrentFullyBuffered();
    }

    private boolean isCurrentFullyBuffered() {
        final long duration = simpleExoPlayer.getDuration();
        return duration > 0 && !simpleExoPlayer.isCurrentMediaItemLive()
                && simpleExoPlayer.getBufferedPosition() >= duration;
    }

    public void disablePreloadingOfCurrentTrack() {
        loadController.disablePreloadingOfCurrentTrack();
    }

    void updateStreamRelatedViews() {
        layoutController.updateStreamRelatedViews();
    }

    //endregion



    /*//////////////////////////////////////////////////////////////////////////
    // Popup menus
    //////////////////////////////////////////////////////////////////////////*/
    //region Popup menus

    void setSelectedStream(@NonNull final VideoStream stream) {
        sourceResolver.setSelectedStream(stream);
    }

    void closeAllPopupMenus() {
        if (menuController != null) {
            menuController.closeAllPopupMenus();
        }
    }
    //endregion



    /*//////////////////////////////////////////////////////////////////////////
    // Captions (text tracks)
    //////////////////////////////////////////////////////////////////////////*/
    //region Captions (text tracks)

    void setAudioTrack(@Nullable final String audioTrackId) {
        tracksController.setAudioTrack(audioTrackId);
    }

    int getCaptionRendererIndex() {
        return tracksController.getCaptionRendererIndex();
    }
    //endregion



    /*//////////////////////////////////////////////////////////////////////////
    // Click listeners
    //////////////////////////////////////////////////////////////////////////*/
    //region Click listeners

    /**
     * Manages the controls after a click occurred on the player UI.
     * @param v - The view that was clicked
     */
    public void manageControlsAfterOnClick(@NonNull final View v) {
        clickController.manageControlsAfterOnClick(v);
    }

    public boolean onKeyDown(final int keyCode) {
        return gestureController.onKeyDown(keyCode);
    }
    //endregion



    /*//////////////////////////////////////////////////////////////////////////
    // Video size, resize, orientation, fullscreen
    //////////////////////////////////////////////////////////////////////////*/
    //region Video size, resize, orientation, fullscreen
    // The fullscreen and orientation decisions live in PlayerUiModeController, these are only
    // delegates.

    /**
     * Enter or leave fullscreen, letting the screen orientation follow the player. This is the
     * entry point for everything outside the player.
     */
    public void cancelPendingFullscreen() {
        uiModeController.cancelPendingFullscreen();
    }

    public void changeFullscreen(final boolean fullscreen) {
        uiModeController.changeFullscreen(fullscreen);
    }

    /**
     * Leaves the fullscreen layout without requesting another screen orientation, so the screen
     * stays as the user has it (e.g. landscape while minimizing by swiping down).
     */
    public void exitFullscreenLayoutOnly() {
        uiModeController.setFullscreen(false);
    }

    void setResizeMode(@AspectRatioFrameLayout.ResizeMode final int resizeMode) {
        menuController.setResizeMode(resizeMode);
    }

    void onVideoSizeChanged(@NonNull final VideoSize videoSize) {
        uiModeController.onVideoSizeChanged(videoSize);
    }

    //endregion



    /*//////////////////////////////////////////////////////////////////////////
    // Gestures
    //////////////////////////////////////////////////////////////////////////*/
    //region Gestures

    public boolean isInsideClosingRadius(@NonNull final MotionEvent popupMotionEvent) {
        return popupWindowController.isInsideClosingRadius(popupMotionEvent);
    }
    //endregion



    /*//////////////////////////////////////////////////////////////////////////
    // Activity / fragment binding
    //////////////////////////////////////////////////////////////////////////*/
    //region Activity / fragment binding

    public void setFragmentListener(final PlayerServiceEventListener listener) {
        listeners.setFragmentListener(listener);
    }

    public void removeFragmentListener(final PlayerServiceEventListener listener) {
        listeners.removeFragmentListener(listener);
    }

    void setActivityListener(final PlayerEventListener listener) {
        listeners.setActivityListener(listener);
    }

    void removeActivityListener(final PlayerEventListener listener) {
        listeners.removeActivityListener(listener);
    }

    void stopActivityBinding() {
        listeners.stopActivityBinding();
    }

    /**
     * This will be called when a user goes to another app/activity, turns off a screen.
     * We don't want to interrupt playback and don't want to see notification so
     * next lines of code will enable audio-only playback only if needed
     */
    void onFragmentStopped() {
        if (videoPlayerSelected() && (isPlaying() || isLoading())) {
            switch (getMinimizeOnExitAction(context)) {
                case MINIMIZE_ON_EXIT_MODE_BACKGROUND:
                    useVideoSource(false);
                    break;
                case MINIMIZE_ON_EXIT_MODE_POPUP:
                    NavigationHelper.switchPlayerMode(context, this, PlayerType.POPUP);
                    break;
                case MINIMIZE_ON_EXIT_MODE_NONE: default:
                    pause();
                    break;
            }
        }
    }

    void notifyQueueUpdateToListeners() {
        listeners.notifyQueueUpdateToListeners();
    }

    void notifyMetadataUpdateToListeners() {
        listeners.notifyMetadataUpdateToListeners();
    }

    void notifyPlaybackUpdateToListeners() {
        listeners.notifyPlaybackUpdateToListeners();
    }

    void notifyProgressUpdateToListeners(final int currentProgress,
                                         final int duration,
                                         final int bufferPercent) {
        listeners.notifyProgressUpdateToListeners(currentProgress, duration, bufferPercent);
    }

    @Nullable
    public AppCompatActivity getParentActivity() {
        // ! instanceof ViewGroup means that view was added via windowManager for Popup
        if (binding == null || !(binding.getRoot().getParent() instanceof ViewGroup)) {
            return null;
        }

        return (AppCompatActivity) ((ViewGroup) binding.getRoot().getParent()).getContext();
    }

    public void setMainPlayerDetailsBrowsing(final boolean browsing) {
        sourceController.setDetailsBrowsing(browsing);
    }

    PlayerSourceController getSourceController() {
        return sourceController;
    }

    void useVideoSource(final boolean videoEnabled) {
        sourceController.useVideoSource(videoEnabled);
    }

    //endregion


    /*//////////////////////////////////////////////////////////////////////////
    // Getters
    //////////////////////////////////////////////////////////////////////////*/
    //region Getters

    public Optional<StreamInfo> getCurrentStreamInfo() {
        return Optional.ofNullable(getCurrentMetadata())
                .flatMap(PlayerMediaItem::getMaybeStreamInfo);
    }

    public PlayerPlaybackState getCurrentState() {
        return currentState;
    }

    void setCurrentState(final PlayerPlaybackState state) {
        currentState = state;
    }

    public boolean exoPlayerIsNull() {
        return simpleExoPlayer == null;
    }

    public boolean isStopped() {
        return exoPlayerIsNull() || simpleExoPlayer.getPlaybackState() == ExoPlayer.STATE_IDLE;
    }

    public boolean isPlaying() {
        return !exoPlayerIsNull() && simpleExoPlayer.isPlaying();
    }

    public boolean getPlayWhenReady() {
        return !exoPlayerIsNull() && simpleExoPlayer.getPlayWhenReady();
    }

    boolean isLoading() {
        return !exoPlayerIsNull() && simpleExoPlayer.isLoading();
    }

    boolean isLive() {
        try {
            return !exoPlayerIsNull() && simpleExoPlayer.isCurrentMediaItemDynamic();
        } catch (final IndexOutOfBoundsException e) {
            // Why would this even happen =(... but lets log it anyway, better safe than sorry
            if (DEBUG) {
                Log.d(TAG, "player.isCurrentWindowDynamic() failed: ", e);
            }
            return false;
        }
    }


    @NonNull
    public Context getContext() {
        return context;
    }

    @NonNull
    public SharedPreferences getPrefs() {
        return prefs;
    }

    @Nullable
    public MediaSessionManager getMediaSessionManager() {
        return mediaSessionManager;
    }


    public PlayerType getPlayerType() {
        return playerType;
    }

    public boolean audioPlayerSelected() {
        return playerType == PlayerType.AUDIO;
    }

    public boolean videoPlayerSelected() {
        return playerType == PlayerType.VIDEO;
    }

    public boolean popupPlayerSelected() {
        return playerType == PlayerType.POPUP;
    }


    @Nullable
    public PlayQueue getPlayQueue() {
        return playQueue;
    }

    public AudioReactor getAudioReactor() {
        return audioReactor;
    }

    public boolean isFullscreen() {
        return uiModeController.isFullscreen();
    }

    public boolean isPopupClosing() {
        return popupWindowController.isPopupClosing();
    }


    public boolean isSomePopupMenuVisible() {
        return menuController.isSomePopupMenuVisible();
    }

    public ImageButton getPlayPauseButton() {
        return binding.playPauseButton;
    }

    public View getClosingOverlayView() {
        return binding.closingOverlay;
    }

    public FloatingActionButton getCloseOverlayButton() {
        return popupWindowController.getCloseOverlayButton();
    }

    public View getLoadingPanel() {
        return binding.loadingPanel;
    }

    public TextView getCurrentDisplaySeek() {
        return binding.currentDisplaySeek;
    }

    @Nullable
    public WindowManager.LayoutParams getPopupLayoutParams() {
        return popupWindowController.getPopupLayoutParams();
    }

    @Nullable
    public WindowManager getWindowManager() {
        return popupWindowController.getWindowManager();
    }

    public float getScreenWidth() {
        return popupWindowController.getScreenWidth();
    }

    public float getScreenHeight() {
        return popupWindowController.getScreenHeight();
    }

    public View getRootView() {
        return binding.getRoot();
    }

    public ExpandableSurfaceView getSurfaceView() {
        return binding.surfaceView;
    }

    public PlayQueueAdapter getPlayQueueAdapter() {
        return queueController.getPlayQueueAdapter();
    }

    public PlayerBinding getBinding() {
        return binding;
    }

    @NonNull
    DefaultTrackSelector getTrackSelector() {
        return trackSelector;
    }

    @NonNull
    PlayerMenuController getMenuController() {
        return menuController;
    }

    @NonNull
    LiveQualityController getLiveQualityController() {
        return liveQualityController;
    }

    @NonNull
    public PlayerGestureController getGestureController() {
        return gestureController;
    }

    @NonNull
    public boolean isScreenLocked() {
        return controlsVisibilityController.isLocked();
    }

    public void showUnlockButtonTemporarily() {
        controlsVisibilityController.showUnlockButtonTemporarily();
    }

    PlayerControlsVisibilityController getControlsVisibilityController() {
        return controlsVisibilityController;
    }

    @NonNull
    AutoQueueController getAutoQueueController() {
        return autoQueueController;
    }

    public void onMusicAutoQueuePreferenceChanged() {
        autoQueueController.onMusicAutoQueuePreferenceChanged();
    }

    @NonNull
    PlayerQueueController getQueueController() {
        return queueController;
    }

    @NonNull
    RepeatShuffleController getRepeatShuffleController() {
        return repeatShuffleController;
    }

    @NonNull
    PlayerHistoryController getHistoryController() {
        return historyController;
    }

    @NonNull
    PlayerUiModeController getUiModeController() {
        return uiModeController;
    }

    @NonNull
    PlayerClickController getClickController() {
        return clickController;
    }

    @NonNull
    PlayerTransportController getTransportController() {
        return transportController;
    }

    @NonNull
    PlayerLayoutController getLayoutController() {
        return layoutController;
    }

    @NonNull
    PlayerThumbnailController getThumbnailController() {
        return thumbnailController;
    }

    @NonNull
    PlayerTracksController getTracksController() {
        return tracksController;
    }

    void setPlayerType(final PlayerType type) {
        playerType = type;
    }

    boolean isAudioOnly() {
        return isAudioOnly;
    }

    void setAudioOnly(final boolean audioOnly) {
        isAudioOnly = audioOnly;
    }

    void setStartupTraceId(final long id) {
        startupTraceId = id;
    }

    void setPlayQueue(@Nullable final PlayQueue queue) {
        playQueue = queue;
        if (bufferAhead != null) {
            bufferAhead.invalidate();
            updateBufferAheadWindow();
        }
    }

    @NonNull
    SourceResolver getSourceResolver() {
        return sourceResolver;
    }

    @NonNull
    PlayerListeners getListeners() {
        return listeners;
    }

    @NonNull
    PlayerProgressController getProgressController() {
        return progressController;
    }

    @NonNull
    QueueCheckpoint getQueueCheckpoint() {
        return queueCheckpoint;
    }

    @NonNull
    public BulletCommentsController getBulletCommentsController() {
        return bulletCommentsController;
    }

    long getStartupTraceId() {
        return startupTraceId;
    }

    @NonNull
    SponsorBlockController getSponsorBlockController() {
        return sponsorBlockController;
    }

    @NonNull
    StreamSegmentAdapter getSegmentAdapter() {
        return queueController.getSegmentAdapter();
    }

    boolean isQueueVisible() {
        return queueController.isQueueVisible();
    }

    boolean areSegmentsVisible() {
        return queueController.areSegmentsVisible();
    }

    boolean isPrepared() {
        return isPrepared;
    }

    void setPrepared(final boolean prepared) {
        isPrepared = prepared;
    }

    @Nullable
    PlayerMediaItem getCurrentItem() {
        return metadataController.getCurrentItem();
    }

    @Nullable
    public PlayerMediaItem getCurrentMetadata() {
        return metadataController.getCurrentMetadata();
    }

    public long getCurrentPosition() {
        return exoPlayerIsNull() ? 0 : simpleExoPlayer.getCurrentPosition();
    }

    public long getDuration() {
        return exoPlayerIsNull() ? 0 : simpleExoPlayer.getDuration();
    }

    //endregion


    /*//////////////////////////////////////////////////////////////////////////
    // SponsorBlock
    //////////////////////////////////////////////////////////////////////////*/
    //region

    public SponsorBlockMode getSponsorBlockMode() {
        return sponsorBlockController.getMode();
    }

    public void setSponsorBlockMode(final SponsorBlockMode mode) {
        sponsorBlockController.setMode(mode);
    }

    public void onMarkSeekbarRequested(@NonNull final StreamInfo streamInfo) {
        sponsorBlockController.markSeekbarSegments(streamInfo);
    }
    //endregion


    public void onBufferingFailed() {
        pause();
        bulletCommentsController.pause();
        setCurrentState(PlayerPlaybackState.PAUSED);
        notifyPlaybackUpdateToListeners();
        dataSource.disconnectWebSocketClients();
    }
}
