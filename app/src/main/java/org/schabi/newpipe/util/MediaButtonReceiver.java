package org.schabi.newpipe.util;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.view.KeyEvent;

import androidx.core.content.IntentCompat;

import org.schabi.newpipe.App;
import org.schabi.newpipe.player.Player;
import org.schabi.newpipe.player.helper.MediaSessionManager;

/** Fallback for media keys delivered by broadcast instead of directly to the media session. */
public final class MediaButtonReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(final Context context, final Intent intent) {
        if (!Intent.ACTION_MEDIA_BUTTON.equals(intent.getAction())) {
            return;
        }
        final KeyEvent event = IntentCompat.getParcelableExtra(
                intent, Intent.EXTRA_KEY_EVENT, KeyEvent.class);
        if (event == null || event.getAction() != KeyEvent.ACTION_DOWN) {
            return;
        }

        // Preserve ACTION_MEDIA_BUTTON for AndroidX. A stale key must never start an empty service.
        final Player player = App.getApp().getCarConnectionState().getActivePlayer();
        if (player == null || player.getPlayQueue() == null || player.getPlayQueue().isEmpty()) {
            return;
        }
        final MediaSessionManager session = player.getMediaSessionManager();
        if (session != null) {
            session.handleMediaButtonIntent(intent);
        }
    }
}
