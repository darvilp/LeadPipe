package org.schabi.newpipe.local.dialog;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;

import org.schabi.newpipe.NewPipeDatabase;
import org.schabi.newpipe.R;
import org.schabi.newpipe.database.playlist.PlaylistDuplicatesEntry;
import org.schabi.newpipe.database.stream.model.StreamEntity;
import org.schabi.newpipe.databinding.DialogPlaylistsBinding;
import org.schabi.newpipe.local.playlist.LocalPlaylistManager;

import java.util.List;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.disposables.CompositeDisposable;

public final class PlaylistAppendDialog extends PlaylistDialog {
    private static final String TAG = PlaylistAppendDialog.class.getCanonicalName();

    private PlaylistDestinations destinations;
    private final CompositeDisposable playlistDisposables = new CompositeDisposable();

    /**
     * Create a new instance of {@link PlaylistAppendDialog}.
     *
     * @param streamEntities    a list of {@link StreamEntity} to be added to playlists
     * @return a new instance of {@link PlaylistAppendDialog}
     */
    public static PlaylistAppendDialog newInstance(final List<StreamEntity> streamEntities) {
        final PlaylistAppendDialog dialog = new PlaylistAppendDialog();
        dialog.setStreamEntities(streamEntities);
        return dialog;
    }

    /*//////////////////////////////////////////////////////////////////////////
    // LifeCycle - Creation
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater, final ViewGroup container,
                             final Bundle savedInstanceState) {
        return inflater.inflate(R.layout.dialog_playlists, container);
    }

    @Override
    public void onViewCreated(@NonNull final View view, @Nullable final Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (getStreamEntities() == null || getStreamEntities().isEmpty()) {
            dismissAllowingStateLoss();
            return;
        }

        final LocalPlaylistManager playlistManager =
                new LocalPlaylistManager(NewPipeDatabase.getInstance(requireContext()));

        final DialogPlaylistsBinding ui = DialogPlaylistsBinding.bind(view);
        ui.playlistList.setLayoutManager(new LinearLayoutManager(requireContext()));
        destinations = new PlaylistDestinations(ui,
                item -> onPlaylistSelected(playlistManager, item, getStreamEntities()),
                this::openCreatePlaylistDialog, savedInstanceState);
        playlistDisposables.add(destinations.bind(
                playlistManager.getPlaylistDuplicates(getStreamEntities().get(0).getUrl()),
                NewPipeDatabase.getInstance(requireContext()).playlistFolderDao().observe(),
                () -> Toast.makeText(requireContext(), R.string.playlist_write_failed,
                        Toast.LENGTH_LONG).show()));
    }

    @Override
    public void onSaveInstanceState(@NonNull final Bundle outState) {
        super.onSaveInstanceState(outState);
        if (destinations != null) {
            destinations.save(outState);
        }
    }

    @Override
    public void onDestroyView() {
        playlistDisposables.clear();
        destinations = null;
        super.onDestroyView();
    }

    private void openCreatePlaylistDialog(final Bundle args) {

        if (getStreamEntities() == null || getStreamEntities().isEmpty() || !isAdded()) {
            return;
        }

        final PlaylistCreationDialog playlistCreationDialog =
                PlaylistCreationDialog.newInstance(getStreamEntities());
        playlistCreationDialog.setArguments(args);
        // Move the dismissListener to the new dialog.
        playlistCreationDialog.setOnDismissListener(this.getOnDismissListener());
        this.setOnDismissListener(null);

        playlistCreationDialog.show(getParentFragmentManager(), TAG);
        requireDialog().dismiss();
    }

    private void onPlaylistSelected(@NonNull final LocalPlaylistManager manager,
                                    @NonNull final PlaylistDuplicatesEntry playlist,
                                    @NonNull final List<StreamEntity> streams) {
        if (getStreamEntities() == null || streams.isEmpty()) {
            return;
        }
        final String toastText;
        if (playlist.timesStreamIsContained > 0) {
            toastText = getString(R.string.playlist_add_stream_success_duplicate,
                    playlist.timesStreamIsContained);
        } else {
            toastText = getString(R.string.playlist_add_stream_success);
        }

        final android.content.Context app = requireContext().getApplicationContext();
        // The confirmed write must outlive the dialog that submitted it.
        manager.appendToPlaylist(playlist.uid, streams)
                .flatMapCompletable(ids -> TextUtils.isEmpty(playlist.thumbnailUrl)
                        || ("drawable://" + R.drawable.dummy_thumbnail_playlist)
                        .equals(playlist.thumbnailUrl)
                        ? manager.changePlaylistThumbnail(playlist.uid, streams.get(0)
                                .getThumbnailUrl()).ignoreElement()
                        : io.reactivex.rxjava3.core.Completable.complete())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(() -> Toast.makeText(app, toastText, Toast.LENGTH_SHORT).show(),
                        error -> Toast.makeText(app, R.string.playlist_write_failed,
                                Toast.LENGTH_LONG).show());
        requireDialog().dismiss();
    }
}
