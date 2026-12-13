# LeadPipe 5.6.2.62

## Features

- **[All Music](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#all-music)** starts on the phone and [Android Auto](https://github.com/darvilp/LeadPipe/wiki/Android-Auto#all-music) as soon as the first playable batch is ready. Ordered playback starts with up to 32 tracks from a local playlist or one page from an online playlist.
- **Shuffle** mixes tracks from up to three pinned playlists at a time. Large local playlists can start partway through and wrap around, giving tracks near the end a chance to play early.
- **Queue refills** start when eight or fewer tracks remain after the current song. All Music continues through your pins even with **Auto-enqueue music** off. With it on, song recommendations can follow the last playlist.
- **Restore saved queue** keeps your position, the remaining playlists and the tracks already included, so All Music can continue without adding duplicates.

## Fixes

- A single-song playlist can start while the next playlist loads. Empty, unavailable and duplicate-only pages no longer hold up the rest of the selection indefinitely.

**Enqueue** and **Enqueue next** still load the selection as one batch to preserve insertion order. The queue shows loaded time until it has enough information to estimate the finish time.

Based on PipePipe v5.6.2. Includes Buffer ahead and uses the existing LeadPipe signing certificate and Room schema 903.
