package org.schabi.newpipe.player;

import static org.junit.Assert.assertNotNull;

import android.app.Instrumentation;
import android.content.Context;
import android.content.res.Configuration;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.schabi.newpipe.R;
import org.schabi.newpipe.databinding.ActivityPlayerQueueControlBinding;

import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class PlayQueueLayoutTest {
    @Test
    public void queueViewsArePresentInBothOrientations() {
        checkLayout(Configuration.ORIENTATION_PORTRAIT);
        checkLayout(Configuration.ORIENTATION_LANDSCAPE);
    }

    private void checkLayout(final int orientation) {
        final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        final Context target = instrumentation.getTargetContext();
        final Configuration config = new Configuration(target.getResources().getConfiguration());
        config.orientation = orientation;
        final Context themed = new ContextThemeWrapper(target.createConfigurationContext(config),
                R.style.DarkTheme);
        final AtomicReference<View> root = new AtomicReference<>();
        instrumentation.runOnMainSync(() -> root.set(ActivityPlayerQueueControlBinding
                .inflate(LayoutInflater.from(themed)).getRoot()));

        // Activity creation hides the controls before the playback service can connect.
        final String mode = orientation == Configuration.ORIENTATION_LANDSCAPE
                ? "landscape" : "portrait";
        for (final int id : new int[]{R.id.queue_empty_state, R.id.queue_empty_message,
                R.id.restore_saved_queue, R.id.queue_playtime, R.id.play_queue, R.id.metadata,
                R.id.progress_bar, R.id.playback_controls, R.id.seek_display}) {
            assertNotNull(themed.getResources().getResourceEntryName(id) + " missing in " + mode,
                    root.get().findViewById(id));
        }
    }
}
