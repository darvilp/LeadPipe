package org.schabi.newpipe.player;

import static org.schabi.newpipe.player.helper.PlayerHelper.formatSpeed;
import static org.schabi.newpipe.util.Localization.assureCorrectAppLanguage;

import android.annotation.SuppressLint;
import android.content.*;
import android.os.Bundle;
import android.os.IBinder;
import android.provider.Settings;
import android.util.Log;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.SeekBar;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.view.menu.MenuBuilder;
import androidx.appcompat.widget.TooltipCompat;
import androidx.recyclerview.widget.ItemTouchHelper;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.schabi.newpipe.R;
import org.schabi.newpipe.databinding.ActivityPlayerQueueControlBinding;
import org.schabi.newpipe.databinding.PlayQueueUpNextActionBinding;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.fragments.OnScrollBelowItemsListener;
import org.schabi.newpipe.player.event.PlayerEventListener;
import org.schabi.newpipe.player.helper.PlaybackParameterDialog;
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem;
import org.schabi.newpipe.player.playqueue.DurableQueueStore;
import org.schabi.newpipe.player.playqueue.PlayQueue;
import org.schabi.newpipe.player.playqueue.PlayQueueAdapter;
import org.schabi.newpipe.player.playqueue.PlayQueueItemBuilder;
import org.schabi.newpipe.player.playqueue.PlayQueueItemHolder;
import org.schabi.newpipe.player.playqueue.PlayQueueItemTouchCallback;
import org.schabi.newpipe.util.*;

public final class PlayQueueActivity extends AppCompatActivity
        implements PlayerEventListener, SeekBar.OnSeekBarChangeListener,
        View.OnClickListener, PlaybackParameterDialog.Callback {

    private static final String TAG = PlayQueueActivity.class.getSimpleName();

    private static final int SMOOTH_SCROLL_MAXIMUM_DISTANCE = 80;

    protected Player player;

    private boolean serviceBound;
    private ServiceConnection serviceConnection;

    private boolean seeking;

    ////////////////////////////////////////////////////////////////////////////
    // Views
    ////////////////////////////////////////////////////////////////////////////

    private ActivityPlayerQueueControlBinding queueControlBinding;

    private ItemTouchHelper itemTouchHelper;

    private Menu menu;

    ////////////////////////////////////////////////////////////////////////////
    // Activity Lifecycle
    ////////////////////////////////////////////////////////////////////////////

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        assureCorrectAppLanguage(this);
        super.onCreate(savedInstanceState);
        ThemeHelper.setTheme(this, ServiceHelper.getSelectedServiceId(this));

        queueControlBinding = ActivityPlayerQueueControlBinding.inflate(getLayoutInflater());
        setContentView(queueControlBinding.getRoot());

        setSupportActionBar(queueControlBinding.toolbar);

        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(R.string.title_activity_play_queue);
        }

        serviceConnection = getServiceConnection();
        setQueueContentVisible(false);
        queueControlBinding.queueEmptyState.restoreSavedQueue
                .setOnClickListener(view -> restoreSavedQueue());
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (player == null) {
            setQueueContentVisible(false);
        }
        connectOrShowSavedQueue();
    }

    @Override
    protected void onNewIntent(final Intent intent) {
        super.onNewIntent(intent);
        connectOrShowSavedQueue();
    }

    @Override
    @SuppressLint("RestrictedApi")
    public boolean onCreateOptionsMenu(final Menu m) {
        this.menu = m;
        getMenuInflater().inflate(R.menu.menu_play_queue, m);
        getMenuInflater().inflate(R.menu.menu_play_queue_bg, m);
        if (m instanceof MenuBuilder) {
            ((MenuBuilder) m).setOptionalIconsVisible(true);
        }
        onMaybeMuteChanged();
        // to avoid null reference
        if (player != null) {
            onPlaybackParameterChanged(player.getPlaybackParameters());
        }
        return true;
    }

    // Allow to setup visibility of menuItems
    @Override
    public boolean onPrepareOptionsMenu(final Menu m) {
        m.findItem(R.id.action_cast_pipepipe)
                .setVisible(!org.schabi.newpipe.util.DeviceUtils.isTv(this));
        final boolean ready = player != null && player.isModeSwitchReady();
        final PlayQueue queue = player == null ? null : player.getPlayQueue();
        m.findItem(R.id.action_append_playlist).setVisible(ready);
        m.findItem(R.id.action_playback_speed).setVisible(ready);
        m.findItem(R.id.action_mute).setVisible(ready);
        m.findItem(R.id.action_add_from_up_next).setVisible(ready);
        m.findItem(R.id.action_music_queue_mode).setEnabled(ready)
                .setChecked(queue != null && queue.isMusicMode());
        final View upNext = m.findItem(R.id.action_add_from_up_next).getActionView();
        if (upNext != null) {
            final PlayQueueUpNextActionBinding action = PlayQueueUpNextActionBinding.bind(upNext);
            action.getRoot().setEnabled(ready);
            if (ready) {
                player.getQueueController().bindUpNextAction(action);
            }
        }
        m.findItem(R.id.action_remove_before_current)
                .setEnabled(ready && queue != null && queue.getIndex() > 0);
        m.findItem(R.id.action_clear_queue).setEnabled(ready);
        m.findItem(R.id.action_switch_popup).setEnabled(ready)
                .setVisible(ready && !player.popupPlayerSelected());
        m.findItem(R.id.action_switch_main).setEnabled(ready)
                .setVisible(ready && !player.videoPlayerSelected());
        m.findItem(R.id.action_switch_background).setEnabled(ready)
                .setVisible(ready && !player.audioPlayerSelected());
        return super.onPrepareOptionsMenu(m);
    }

    @Override
    public boolean onOptionsItemSelected(final MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        } else if (item.getItemId() == R.id.action_settings) {
            NavigationHelper.openSettings(this);
            return true;
        } else if (item.getItemId() == R.id.action_clear_queue) {
            QueueClearDialog.show(this, () -> player);
            return true;
        } else if (item.getItemId() == R.id.action_remove_before_current) {
            confirmRemoveBeforeCurrent();
            return true;
        } else if (item.getItemId() == R.id.action_append_playlist) {
            player.onAddToPlaylistClicked(getSupportFragmentManager());
            return true;
        } else if (item.getItemId() == R.id.action_playback_speed) {
            openPlaybackParameterDialog();
            return true;
        } else if (item.getItemId() == R.id.action_mute) {
            player.onMuteUnmuteButtonClicked();
            return true;
        } else if (item.getItemId() == R.id.action_system_audio) {
            startActivity(new Intent(Settings.ACTION_SOUND_SETTINGS));
            return true;
        } else if (item.getItemId() == R.id.action_cast_pipepipe) {
            org.schabi.newpipe.cast.CastDialogs.INSTANCE.open(this);
            return true;
        } else if (item.getItemId() == R.id.action_music_queue_mode) {
            if (player != null && player.isModeSwitchReady()) {
                player.getQueueController().toggleMusicQueueMode();
            }
            return true;
        } else if (item.getItemId() == R.id.action_switch_main) {
            NavigationHelper.switchPlayerMode(this, player, PlayerService.PlayerType.VIDEO);
            return true;
        } else if (item.getItemId() == R.id.action_switch_popup) {
            NavigationHelper.switchPlayerMode(this, player, PlayerService.PlayerType.POPUP);
            return true;
        } else if (item.getItemId() == R.id.action_switch_background) {
            NavigationHelper.switchPlayerMode(this, player, PlayerService.PlayerType.AUDIO);
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void confirmRemoveBeforeCurrent() {
        final Player active = player;
        if (active == null || !active.isModeSwitchReady()) {
            return;
        }
        final PlayQueue queue = active.getPlayQueue();
        final PlayQueue.PrefixRemoval preview = queue == null
                ? null : queue.previewRemoveBeforeCurrent();
        if (preview == null) {
            return;
        }
        final int count = preview.getCount();
        new AlertDialog.Builder(this)
                .setTitle(R.string.play_queue_remove_before_current)
                .setMessage(getResources().getQuantityString(
                        R.plurals.play_queue_remove_before_current_confirmation, count, count))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.play_queue_remove, (dialog, which) -> {
                    if (player == active && active.getPlayQueue() == queue
                            && queue.removeBeforeCurrent(preview)) {
                        active.getQueueController().dismissRemovalUndo();
                    } else {
                        Toast.makeText(this, R.string.play_queue_remove_before_current_stale,
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    @Override
    protected void onStop() {
        unbind();
        super.onStop();
    }

    ////////////////////////////////////////////////////////////////////////////
    // Service Connection
    ////////////////////////////////////////////////////////////////////////////

    private boolean bind() {
        if (serviceBound) {
            return true;
        }
        final Intent bindIntent = new Intent(this, DeviceUtils.getPlayerServiceClass());
        bindIntent.setAction(PlayerIntentConstants.BIND_PLAYER_HOLDER_ACTION);
        // Even with no active playback, get a connection so the screen can offer a saved queue.
        serviceBound = bindService(bindIntent, serviceConnection, BIND_AUTO_CREATE);
        return serviceBound;
    }

    private void connectOrShowSavedQueue() {
        if (!bind()) {
            showInactiveQueue();
        }
    }

    private void restoreSavedQueue() {
        queueControlBinding.queueEmptyState.restoreSavedQueue.setEnabled(false);
        DurableQueueStore.restorePaused(this, started -> {
            if (!isFinishing() && !isDestroyed() && (!started || !bind())) {
                showInactiveQueue();
            }
        });
    }

    private void showInactiveQueue() {
        setQueueContentVisible(false);
        final var empty = queueControlBinding.queueEmptyState;
        empty.restoreSavedQueue.setVisibility(View.GONE);
        empty.queueEmptyMessage.setText(R.string.play_queue_empty);
        invalidateOptionsMenu();
        DurableQueueStore.hasSavedQueue(this, saved -> {
            if (!isFinishing() && !isDestroyed()
                    && empty.getRoot().getVisibility() == View.VISIBLE) {
                empty.queueEmptyMessage.setText(saved
                        ? R.string.play_queue_saved : R.string.play_queue_empty);
                empty.restoreSavedQueue.setEnabled(saved);
                empty.restoreSavedQueue.setVisibility(saved ? View.VISIBLE : View.GONE);
            }
        });
    }

    private void setQueueContentVisible(final boolean visible) {
        final int visibility = visible ? View.VISIBLE : View.GONE;
        queueControlBinding.queueEmptyState.getRoot()
                .setVisibility(visible ? View.GONE : View.VISIBLE);
        queueControlBinding.queuePlaytime.setVisibility(visibility);
        queueControlBinding.playQueue.setVisibility(visibility);
        queueControlBinding.metadata.setVisibility(visibility);
        queueControlBinding.progressBar.setVisibility(visibility);
        queueControlBinding.playbackControls.setVisibility(visibility);
        if (!visible) {
            queueControlBinding.seekDisplay.setVisibility(View.GONE);
        }
    }

    private boolean showConnectedQueue() {
        if (player == null || player.getPlayQueue() == null || player.getPlayQueue().isEmpty()
                || player.getPlayQueueAdapter() == null || player.exoPlayerIsNull()) {
            return false;
        }
        if (queueControlBinding.queueEmptyState.getRoot().getVisibility() == View.VISIBLE) {
            setQueueContentVisible(true);
            buildComponents();
        }
        return true;
    }

    private void unbind() {
        queueControlBinding.queuePlaytime.clearQueue();
        if (serviceBound) {
            unbindService(serviceConnection);
            serviceBound = false;
            if (player != null) {
                player.removeActivityListener(this);
            }

            if (player != null && player.getPlayQueueAdapter() != null) {
                player.getPlayQueueAdapter().unsetSelectedListener();
            }
            queueControlBinding.playQueue.setAdapter(null);
            if (itemTouchHelper != null) {
                itemTouchHelper.attachToRecyclerView(null);
            }

            itemTouchHelper = null;
            player = null;
        }
    }

    private ServiceConnection getServiceConnection() {
        return new ServiceConnection() {
            @Override
            public void onServiceDisconnected(final ComponentName name) {
                Log.d(TAG, "Player service is disconnected");
                unbind();
                showInactiveQueue();
            }

            @Override
            public void onServiceConnected(final ComponentName name, final IBinder service) {
                Log.d(TAG, "Player service is connected");

                if (service instanceof PlayerServiceBinder) {
                    player = ((PlayerServiceBinder) service).getPlayerInstance();
                } else if (service instanceof PlayerService.LocalBinder) {
                    player = ((PlayerService.LocalBinder) service).getPlayer();
                } else if (service instanceof PlayerServiceForAuto.LocalBinder) {
                    player = ((PlayerServiceForAuto.LocalBinder) service).getService().getPlayer();
                }

                if (player == null) {
                    unbind();
                    showInactiveQueue();
                    return;
                }
                if (!showConnectedQueue()) {
                    showInactiveQueue();
                }
                player.setActivityListener(PlayQueueActivity.this);
                invalidateOptionsMenu();
            }
        };
    }

    ////////////////////////////////////////////////////////////////////////////
    // Component Building
    ////////////////////////////////////////////////////////////////////////////

    private void buildComponents() {
        buildQueue();
        queueControlBinding.queuePlaytime.update(player);
        buildMetadata();
        buildSeekBar();
        buildControls();
    }

    private void buildQueue() {
        queueControlBinding.playQueue.setLayoutManager(new LinearLayoutManager(this));
        queueControlBinding.playQueue.setAdapter(player.getPlayQueueAdapter());
        queueControlBinding.playQueue.setClickable(true);
        queueControlBinding.playQueue.setLongClickable(true);
        queueControlBinding.playQueue.clearOnScrollListeners();
        queueControlBinding.playQueue.addOnScrollListener(getQueueScrollListener());

        itemTouchHelper = new ItemTouchHelper(getItemTouchCallback());
        itemTouchHelper.attachToRecyclerView(queueControlBinding.playQueue);

        player.getPlayQueueAdapter().setSelectedListener(getOnSelectedListener());
    }

    private void buildMetadata() {
        queueControlBinding.metadata.setOnClickListener(this);
        TooltipCompat.setTooltipText(queueControlBinding.metadata,
                getString(R.string.show_stream_details));
        queueControlBinding.songName.setSelected(true);
        queueControlBinding.artistName.setSelected(true);
    }

    private void buildSeekBar() {
        queueControlBinding.seekBar.setOnSeekBarChangeListener(this);
        queueControlBinding.liveSync.setOnClickListener(this);
    }

    private void buildControls() {
        queueControlBinding.controlRepeat.setOnClickListener(this);
        queueControlBinding.controlBackward.setOnClickListener(this);
        queueControlBinding.controlFastRewind.setOnClickListener(this);
        queueControlBinding.controlPlayPause.setOnClickListener(this);
        queueControlBinding.controlFastForward.setOnClickListener(this);
        queueControlBinding.controlForward.setOnClickListener(this);
        queueControlBinding.controlShuffle.setOnClickListener(this);
    }

    ////////////////////////////////////////////////////////////////////////////
    // Component Helpers
    ////////////////////////////////////////////////////////////////////////////

    private OnScrollBelowItemsListener getQueueScrollListener() {
        return new OnScrollBelowItemsListener() {
            @Override
            public void onScrolledDown(final RecyclerView recyclerView) {
                if (player != null && player.getPlayQueue() != null
                        && !player.getPlayQueue().isComplete()) {
                    player.getPlayQueue().fetch();
                } else {
                    queueControlBinding.playQueue.clearOnScrollListeners();
                }
            }
        };
    }

    private ItemTouchHelper.SimpleCallback getItemTouchCallback() {
        return new PlayQueueItemTouchCallback() {
            @Override
            public void onMove(final int sourceIndex, final int targetIndex) {
                if (player != null) {
                    player.getPlayQueue().move(sourceIndex, targetIndex);
                }
            }

            @Override
            public void onSwiped(final int index) {
                final Player active = player;
                final PlayQueue queue = active == null ? null : active.getPlayQueue();
                if (queue != null) {
                    active.getQueueController().removeWithUndo(queue, index,
                            queueControlBinding.getRoot());
                }
            }
        };
    }

    private PlayQueueItemBuilder.OnSelectedListener getOnSelectedListener() {
        return new PlayQueueItemBuilder.OnSelectedListener() {
            @Override
            public void selected(final PlayerMediaItem item, final View view) {
                if (player != null) {
                    player.selectQueueItem(item);
                }
            }

            @Override
            public void held(final PlayerMediaItem item, final View view) {
                final Player active = player;
                if (active != null) {
                    active.getQueueController().openQueueItemMenu(
                            item, view, false, getSupportFragmentManager(),
                            queueControlBinding.getRoot());
                }
            }

            @Override
            public void onStartDrag(final PlayQueueItemHolder viewHolder) {
                if (itemTouchHelper != null) {
                    itemTouchHelper.startDrag(viewHolder);
                }
            }
        };
    }

    private void scrollToSelected() {
        if (player == null) {
            return;
        }

        final int currentPlayingIndex = player.getPlayQueue().getIndex();
        final int currentVisibleIndex;
        if (queueControlBinding.playQueue.getLayoutManager() instanceof LinearLayoutManager) {
            final LinearLayoutManager layout =
                    (LinearLayoutManager) queueControlBinding.playQueue.getLayoutManager();
            currentVisibleIndex = layout.findFirstVisibleItemPosition();
        } else {
            currentVisibleIndex = 0;
        }

        final int distance = Math.abs(currentPlayingIndex - currentVisibleIndex);
        if (distance < SMOOTH_SCROLL_MAXIMUM_DISTANCE) {
            queueControlBinding.playQueue.smoothScrollToPosition(currentPlayingIndex);
        } else {
            queueControlBinding.playQueue.scrollToPosition(currentPlayingIndex);
        }
    }

    ////////////////////////////////////////////////////////////////////////////
    // Component On-Click Listener
    ////////////////////////////////////////////////////////////////////////////

    @Override
    public void onClick(final View view) {
        if (player == null) {
            return;
        }

        if (view.getId() == queueControlBinding.controlRepeat.getId()) {
            player.onRepeatClicked();
        } else if (view.getId() == queueControlBinding.controlBackward.getId()) {
            player.playPrevious();
        } else if (view.getId() == queueControlBinding.controlFastRewind.getId()) {
            player.fastRewind();
        } else if (view.getId() == queueControlBinding.controlPlayPause.getId()) {
            player.playPause();
        } else if (view.getId() == queueControlBinding.controlFastForward.getId()) {
            player.fastForward();
        } else if (view.getId() == queueControlBinding.controlForward.getId()) {
            player.playNext();
        } else if (view.getId() == queueControlBinding.controlShuffle.getId()) {
            player.onShuffleClicked();
        } else if (view.getId() == queueControlBinding.metadata.getId()) {
            player.getClickController().openPlayingVideoDetails(this);
        } else if (view.getId() == queueControlBinding.liveSync.getId()) {
            player.seekToDefault();
        }
    }

    ////////////////////////////////////////////////////////////////////////////
    // Playback Parameters
    ////////////////////////////////////////////////////////////////////////////

    private void openPlaybackParameterDialog() {
        if (player == null) {
            return;
        }
        PlaybackParameterDialog.newInstance(player.getPlaybackSpeed(), player.getPlaybackPitch(),
                player.getPlaybackSkipSilence(), this).show(getSupportFragmentManager(), TAG);
    }

    @Override
    public void onPlaybackParameterChanged(final float playbackTempo, final float playbackPitch,
                                           final boolean playbackSkipSilence) {
        if (player != null) {
            player.setPlaybackParameters(playbackTempo, playbackPitch, playbackSkipSilence);
            onPlaybackParameterChanged(player.getPlaybackParameters());
        }
    }

    ////////////////////////////////////////////////////////////////////////////
    // Seekbar Listener
    ////////////////////////////////////////////////////////////////////////////

    @Override
    public void onProgressChanged(final SeekBar seekBar, final int progress,
                                  final boolean fromUser) {
        if (fromUser) {
            final String seekTime = Localization.getDurationString(progress / 1000);
            queueControlBinding.currentTime.setText(seekTime);
            queueControlBinding.seekDisplay.setText(seekTime);
        }
    }

    @Override
    public void onStartTrackingTouch(final SeekBar seekBar) {
        seeking = true;
        queueControlBinding.seekDisplay.setVisibility(View.VISIBLE);
    }

    @Override
    public void onStopTrackingTouch(final SeekBar seekBar) {
        if (player != null) {
            player.seekTo(seekBar.getProgress());
        }
        queueControlBinding.seekDisplay.setVisibility(View.GONE);
        seeking = false;
    }

    ////////////////////////////////////////////////////////////////////////////
    // Binding Service Listener
    ////////////////////////////////////////////////////////////////////////////

    @Override
    public void onQueueUpdate(final PlayQueue queue) {
        showConnectedQueue();
        queueControlBinding.queuePlaytime.update(player);
        invalidateOptionsMenu();
    }

    @Override
    public void onPlaybackUpdate(final PlayerPlaybackState state, final RepeatMode repeatMode,
                                 final boolean shuffled,
                                 final PlayerPlaybackParameters parameters) {
        invalidateOptionsMenu();
        onStateChanged(state);
        onPlayModeChanged(repeatMode, shuffled);
        onPlaybackParameterChanged(parameters);
        onMaybePlaybackAdapterChanged();
        onMaybeMuteChanged();
    }

    @Override
    public void onProgressUpdate(final int currentProgress, final int duration,
                                 final int bufferPercent) {
        queueControlBinding.queuePlaytime.update(player);

        queueControlBinding.seekBar.setMax(duration);
        queueControlBinding.seekBar.setSecondaryProgress((int) (queueControlBinding.seekBar.getMax()
                * ((float) bufferPercent / 100)));
        queueControlBinding.endTime.setText(Localization.getDurationString(duration / 1000));

        // Set current time if not seeking
        if (!seeking) {
            queueControlBinding.seekBar.setProgress(currentProgress);
            queueControlBinding.currentTime.setText(Localization
                    .getDurationString(currentProgress / 1000));
        }

        if (player != null) {
            queueControlBinding.liveSync.setClickable(!player.isLiveEdge());
        }

        // Keep the elapsed time visible for live streams and before the first layout pass.
        final ViewGroup.LayoutParams currentTimeParams =
                queueControlBinding.currentTime.getLayoutParams();
        final int endWidth = queueControlBinding.endTime.getWidth();
        final int width = queueControlBinding.endTime.getVisibility() == View.VISIBLE && endWidth > 0
                ? endWidth : ViewGroup.LayoutParams.WRAP_CONTENT;
        if (currentTimeParams.width != width) {
            currentTimeParams.width = width;
            queueControlBinding.currentTime.setLayoutParams(currentTimeParams);
        }
    }

    @Override
    public void onMetadataUpdate(final StreamInfo info, final PlayQueue queue) {
        if (info != null) {
            queueControlBinding.songName.setText(info.getName());
            queueControlBinding.artistName.setText(info.getUploaderName());

            queueControlBinding.endTime.setVisibility(View.GONE);
            queueControlBinding.liveSync.setVisibility(View.GONE);
            switch (info.getStreamType()) {
                case LIVE_STREAM:
                case AUDIO_LIVE_STREAM:
                    queueControlBinding.liveSync.setVisibility(View.VISIBLE);
                    break;
                default:
                    queueControlBinding.endTime.setVisibility(View.VISIBLE);
                    break;
            }

            scrollToSelected();
        }
    }

    @Override
    public void onServiceStopped() {
        unbind();
        showInactiveQueue();
    }

    ////////////////////////////////////////////////////////////////////////////
    // Binding Service Helper
    ////////////////////////////////////////////////////////////////////////////

    private void onStateChanged(final PlayerPlaybackState state) {
        switch (state) {
            case PAUSED:
                queueControlBinding.controlPlayPause
                        .setImageResource(R.drawable.ic_play_arrow);
                break;
            case PLAYING:
                queueControlBinding.controlPlayPause
                        .setImageResource(R.drawable.ic_pause);
                break;
            case COMPLETED:
                queueControlBinding.controlPlayPause
                        .setImageResource(R.drawable.ic_replay);
                break;
            default:
                break;
        }

        switch (state) {
            case PAUSED:
            case PLAYING:
            case COMPLETED:
                queueControlBinding.controlPlayPause.setClickable(true);
                queueControlBinding.controlPlayPause.setVisibility(View.VISIBLE);
                queueControlBinding.controlProgressBar.setVisibility(View.GONE);
                break;
            default:
                queueControlBinding.controlPlayPause.setClickable(false);
                queueControlBinding.controlPlayPause.setVisibility(View.INVISIBLE);
                queueControlBinding.controlProgressBar.setVisibility(View.VISIBLE);
                break;
        }
    }

    private void onPlayModeChanged(final RepeatMode repeatMode, final boolean shuffled) {
        switch (repeatMode) {
            case OFF:
                queueControlBinding.controlRepeat
                        .setImageResource(R.drawable.exo_controls_repeat_off);
                break;
            case ONE:
                queueControlBinding.controlRepeat
                        .setImageResource(R.drawable.exo_controls_repeat_one);
                break;
            case ALL:
                queueControlBinding.controlRepeat
                        .setImageResource(R.drawable.exo_controls_repeat_all);
                break;
        }

        final int shuffleAlpha = shuffled ? 255 : 77;
        queueControlBinding.controlShuffle.setImageAlpha(shuffleAlpha);
    }

    private void onPlaybackParameterChanged(@Nullable final PlayerPlaybackParameters parameters) {
        if (parameters != null) {
            if (menu != null && player != null) {
                final MenuItem item = menu.findItem(R.id.action_playback_speed);
                item.setTitle(formatSpeed(parameters.speed));
            }
        }
    }

    private void onMaybePlaybackAdapterChanged() {
        if (player == null) {
            return;
        }
        final PlayQueueAdapter maybeNewAdapter = player.getPlayQueueAdapter();
        if (maybeNewAdapter != null
                && queueControlBinding.playQueue.getAdapter() != maybeNewAdapter) {
            queueControlBinding.playQueue.setAdapter(maybeNewAdapter);
        }
    }

    private void onMaybeMuteChanged() {
        if (menu != null && player != null) {
            final MenuItem item = menu.findItem(R.id.action_mute);

            //Change the mute-button item in ActionBar
            //1) Text change:
            item.setTitle(player.isMuted() ? R.string.unmute : R.string.mute);

            //2) Icon change accordingly to current App Theme
            // using rootView.getContext() because getApplicationContext() didn't work
            item.setIcon(player.isMuted() ? R.drawable.ic_volume_off : R.drawable.ic_volume_up);
        }
    }
}
