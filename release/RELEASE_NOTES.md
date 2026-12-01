# LeadPipe 5.6.0.42

- Quick Enqueue starts playback in the bottom mini-player when the queue is empty and keeps the current screen open.
- Use smaller YouTube SABR read-ahead batches during playback setup and streaming.
- Fix local YouTube decoding when player inheritance has not been initialized.
- Choose a comment sort order on YouTube and BiliBili.
- Load seekbar previews on the first drag.
- Report YouTube's HTTP 403 bot-block page as an anti-bot error.
- Recognize YouTube's 35 kbps Opus and 32 kbps M4A audio formats.
- Includes the DNS retry fix from 5.6.0.40.

The PipePipe base is v5.6.0 at client commit `43ef494c1`. The sync includes PipePipeClient through `80661a414` and PipePipeExtractor through `8fa38a4f`. This build uses the existing application ID, signing certificate and Room schema 903 for in-place upgrades.

Use **About → Check for updates** or **Settings → Updates → Check for updates** to find published LeadPipe releases.
