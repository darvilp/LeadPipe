package org.schabi.newpipe.util;

import org.junit.Test;
import org.schabi.newpipe.extractor.stream.AudioStream;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.schabi.newpipe.util.StreamFilters.filterAudioStreamsByLanguage;

public class StreamFiltersLanguageTest {
    private static AudioStream track(final String id, final String name) {
        return new AudioStream.Builder()
                .setId("audio")
                .setContent("https://example.org/audio", true)
                .setAudioTrackId(id)
                .setAudioTrackName(name)
                .build();
    }

    @Test
    public void preferRequestedLanguageThenEveryFormatOfTheOriginal() {
        final AudioStream dub = track("es.1", "Spanish (default)");
        final AudioStream low = track("en.1", "English (original)");
        final AudioStream high = track("en.1", "English (Original)");
        final List<AudioStream> streams = Arrays.asList(dub, track(null, null), low, high);

        assertEquals(Collections.singletonList(dub), filterAudioStreamsByLanguage(streams, "es"));
        assertEquals(Arrays.asList(low, high), filterAudioStreamsByLanguage(streams, "fr"));
        assertEquals(Arrays.asList(low, high), filterAudioStreamsByLanguage(streams, "original"));
    }

    @Test
    public void keepDefaultAndUntaggedFallbacksWhenNoOriginalIsMarked() {
        final AudioStream dub = track("es.1", "Spanish (default)");
        final AudioStream unknown = track(null, null);
        assertEquals(Collections.singletonList(dub),
                filterAudioStreamsByLanguage(Arrays.asList(unknown, dub), "fr"));
        assertEquals(Collections.singletonList(unknown),
                filterAudioStreamsByLanguage(Collections.singletonList(unknown), "fr"));
    }
}
