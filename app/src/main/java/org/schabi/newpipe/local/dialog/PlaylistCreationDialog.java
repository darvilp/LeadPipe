package org.schabi.newpipe.local.dialog;

import android.app.Dialog;
import android.os.Bundle;
import android.text.InputType;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog.Builder;

import org.schabi.newpipe.NewPipeDatabase;
import org.schabi.newpipe.R;
import org.schabi.newpipe.database.stream.model.StreamEntity;
import org.schabi.newpipe.databinding.DialogCreatePlaylistBinding;
import org.schabi.newpipe.local.playlist.LocalPlaylistManager;
import org.schabi.newpipe.player.music.MusicPlaylists;
import org.schabi.newpipe.util.ThemeHelper;

import java.util.List;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;

public final class PlaylistCreationDialog extends PlaylistDialog {

    /**
     * Create a new instance of {@link PlaylistCreationDialog}.
     *
     * @param streamEntities    a list of {@link StreamEntity} to be added to playlists
     * @return a new instance of {@link PlaylistCreationDialog}
     */
    public static PlaylistCreationDialog newInstance(final List<StreamEntity> streamEntities) {
        final PlaylistCreationDialog dialog = new PlaylistCreationDialog();
        dialog.setStreamEntities(streamEntities);
        return dialog;
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Dialog
    //////////////////////////////////////////////////////////////////////////*/

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable final Bundle savedInstanceState) {
        if (getStreamEntities() == null) {
            return super.onCreateDialog(savedInstanceState);
        }

        final DialogCreatePlaylistBinding dialogBinding
                = DialogCreatePlaylistBinding.inflate(getLayoutInflater());
        dialogBinding.getRoot().getContext().setTheme(ThemeHelper.getDialogTheme(requireContext()));
        dialogBinding.dialogEditText.setHint(R.string.name);
        dialogBinding.dialogEditText.setInputType(InputType.TYPE_CLASS_TEXT);

        final Bundle args = getArguments();
        final long folder = args == null ? 0 : args.getLong("folder");
        final Builder dialogBuilder = new Builder(requireContext(),
                ThemeHelper.getDialogTheme(requireContext()))
                .setTitle(folder == 0 ? getString(R.string.create_playlist)
                        : getString(R.string.playlist_create_in, args.getString("folderName")))
                .setView(dialogBinding.getRoot())
                .setCancelable(true)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.create, (dialogInterface, i) -> {
                    final String name = dialogBinding.dialogEditText.getText().toString().trim();
                    if (name.isEmpty()) {
                        return;
                    }
                    final LocalPlaylistManager playlistManager =
                            new LocalPlaylistManager(NewPipeDatabase.getInstance(requireContext()));
                    final Toast successToast = Toast.makeText(getActivity(),
                            R.string.playlist_creation_success,
                            Toast.LENGTH_SHORT);

                    final boolean music = dialogBinding.pinMusic.isChecked();
                    final android.content.Context app = requireContext().getApplicationContext();
                    playlistManager.createInFolder(name, getStreamEntities(), folder)
                            .observeOn(AndroidSchedulers.mainThread())
                            .subscribe(id -> {
                                if (music) {
                                    MusicPlaylists.pinLocal(app, id);
                                }
                                successToast.show();
                            }, error -> Toast.makeText(app, R.string.playlist_write_failed,
                                    Toast.LENGTH_LONG).show());
                });
        final androidx.appcompat.app.AlertDialog dialog = dialogBuilder.create();
        dialog.setOnShowListener(ignored -> {
            final android.widget.Button create = dialog.getButton(Dialog.BUTTON_POSITIVE);
            create.setEnabled(!dialogBinding.dialogEditText.getText().toString().trim().isEmpty());
            dialogBinding.dialogEditText.addTextChangedListener(
                    new android.text.TextWatcher() {
                        @Override public void beforeTextChanged(final CharSequence s,
                                final int start, final int count, final int after) { }
                        @Override public void onTextChanged(final CharSequence s,
                                final int start, final int before, final int count) { }
                        @Override public void afterTextChanged(final android.text.Editable s) {
                            create.setEnabled(!s.toString().trim().isEmpty());
                        }
                    });
        });
        return dialog;
    }
}
