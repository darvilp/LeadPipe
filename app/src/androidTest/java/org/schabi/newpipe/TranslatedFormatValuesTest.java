package org.schabi.newpipe;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.res.Configuration;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Locale;

@RunWith(AndroidJUnit4.class)
public class TranslatedFormatValuesTest {
    @Test
    public void germanSearchShowsSuggestedQuery() {
        assertShowsArgument("de", R.string.did_you_mean, "Stadtbibliothek");
    }

    @Test
    public void italianYoutubeInstructionsShowTakeoutLink() {
        assertShowsArgument("it", R.string.import_youtube_instructions,
                "https://takeout.google.com/settings/takeout/custom/youtube");
    }

    @Test
    public void italianSoundcloudInstructionsShowProfileLink() {
        assertShowsArgument("it", R.string.import_soundcloud_instructions, "https://soundcloud.com/you");
    }

    @Test
    public void brazilianPortugueseOpenActionSummaryShowsSelection() {
        assertShowsArgument("pt-BR", R.string.preferred_open_action_settings_summary,
                "Reproduzir em segundo plano");
    }

    @Test
    public void brazilianPortugueseMinimizeSummaryShowsSelection() {
        assertShowsArgument("pt-BR", R.string.minimize_on_exit_summary, "Player flutuante");
    }

    private static void assertShowsArgument(final String language, final int stringId,
                                           final String argument) {
        final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        final Configuration config = new Configuration(context.getResources().getConfiguration());
        config.setLocale(Locale.forLanguageTag(language));
        final String text = context.createConfigurationContext(config).getString(stringId, argument);
        assertTrue(text, text.contains(argument));
    }
}
