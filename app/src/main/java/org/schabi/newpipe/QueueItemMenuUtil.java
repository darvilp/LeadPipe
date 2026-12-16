package org.schabi.newpipe;

import static org.schabi.newpipe.util.SparseItemUtil.fetchStreamInfoAndSaveToDatabase;
import static org.schabi.newpipe.util.external_communication.ShareUtils.shareText;

import android.content.Context;
import android.view.ContextThemeWrapper;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.appcompat.widget.PopupMenu;
import androidx.fragment.app.FragmentManager;

import org.schabi.newpipe.database.stream.model.StreamEntity;
import org.schabi.newpipe.download.DownloadDialog;
import org.schabi.newpipe.local.dialog.PlaylistDialog;
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem;
import org.schabi.newpipe.player.playqueue.SinglePlayQueue;
import org.schabi.newpipe.util.NavigationHelper;
import org.schabi.newpipe.util.SparseItemUtil;

import java.util.Collections;

public final class QueueItemMenuUtil {
    private QueueItemMenuUtil() {
    }

    public static void openPopupMenu(final PlayerMediaItem item,
                                     final View view,
                                     final boolean hideDetails,
                                     @Nullable final FragmentManager fragmentManager,
                                     final Context context,
                                     final boolean music,
                                     final Runnable onRemove,
                                     @Nullable final Runnable onMoveToPlayNext) {
        final ContextThemeWrapper themeWrapper =
                new ContextThemeWrapper(context, R.style.DarkPopupMenu);

        final PopupMenu popupMenu = new PopupMenu(themeWrapper, view);
        popupMenu.inflate(R.menu.menu_play_queue_item);
        popupMenu.setForceShowIcon(true);
        popupMenu.getMenu().add(music ? R.string.queue_add_video : R.string.queue_add_music)
                .setIcon(music ? R.drawable.ic_tv : R.drawable.ic_music_note)
                .setOnMenuItemClickListener(action -> {
                    NavigationHelper.addToOtherQueue(context, new SinglePlayQueue(item, !music));
                    return true;
                });
        popupMenu.getMenu().findItem(R.id.menu_item_move_to_play_next)
                .setVisible(onMoveToPlayNext != null);

        if (hideDetails) {
            popupMenu.getMenu().findItem(R.id.menu_item_details).setVisible(false);
        }

        if (fragmentManager == null) {
            // Popup player has no host activity to show dialogs from
            popupMenu.getMenu().findItem(R.id.menu_item_append_playlist).setVisible(false);
            popupMenu.getMenu().findItem(R.id.menu_item_download).setVisible(false);
        }

        popupMenu.setOnMenuItemClickListener(menuItem -> {
            if (menuItem.getItemId() == R.id.menu_item_move_to_play_next
                    && onMoveToPlayNext != null) {
                onMoveToPlayNext.run();
                return true;
            } else if (menuItem.getItemId() == R.id.menu_item_remove) {
                onRemove.run();
                return true;
            } else if (menuItem.getItemId() == R.id.menu_item_details) {
                NavigationHelper.openVideoDetail(context, item.getServiceId(),
                        item.getUrl(), item.getTitle(), null,
                        false);
                return true;
            } else if (menuItem.getItemId() == R.id.menu_item_append_playlist) {
                PlaylistDialog.createCorrespondingDialog(
                        context,
                        Collections.singletonList(new StreamEntity(item)),
                        dialog -> dialog.show(
                                fragmentManager,
                                "QueueItemMenuUtil@append_playlist"
                        )
                );

                return true;
            } else if (menuItem.getItemId() == R.id.menu_item_channel_details) {
                SparseItemUtil.fetchUploaderUrlIfSparse(context, item.getServiceId(),
                        item.getUrl(), item.getUploaderUrl(),
                        uploaderUrl -> NavigationHelper.openChannelFragmentUsingIntent(
                                context, item.getServiceId(), uploaderUrl, item.getUploader()
                        ));
                return true;
            } else if (menuItem.getItemId() == R.id.menu_item_share) {
                shareText(context, item.getTitle(), item.getUrl(),
                        item.getThumbnailUrl());
                return true;
            } else if (menuItem.getItemId() == R.id.menu_item_download) {
                fetchStreamInfoAndSaveToDatabase(context, item.getServiceId(), item.getUrl(),
                        info -> {
                            final DownloadDialog downloadDialog = DownloadDialog.newInstance(context, info);
                            downloadDialog.show(fragmentManager, "downloadDialog");
                        });
                return true;
            } else {
                return false;
            }
        });

        popupMenu.show();
    }
}
