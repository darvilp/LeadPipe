# LeadPipe 5.7.1.84

**Back up your library before installing.** Open **Settings → Backup → Export database**. This update upgrades your library. Earlier versions cannot open the upgraded database.

## Phone and Android TV

- **Pair once** on your local network. Choose which devices can receive playback, settings and subscriptions. You can change access later.
- **Move a queue** from your phone to the TV or back. Pick up the current track and position on the other device.
- **Choose what to share.** Mirror selected settings with local overrides, combine subscription lists, or use a shared library. With a shared library, unsubscribing removes the channel on both devices. Open LeadPipe on both devices to sync.
- **Use the remote** to reach player controls, return to the item you opened and manage playlists.

## Updates

Open **Settings → Updates → Release channel** on each device. Experimental includes early builds and stable releases. Stable waits for a compatible version and never downgrades your library. You can now read update notes and start installation inside LeadPipe. Android may ask you to allow installs from LeadPipe once.

**Installing manually?** Choose the APK for your device under **Assets**. Most recent phones use arm64-v8a. Many Android TV devices use armeabi-v7a even with a 64-bit processor.

## Fixes

- **Bookmarked Playlists** remembers successive moves in **Music & Auto** and **Video**. You can switch filters and keep dragging without reopening the screen. Hidden playlists keep their places in **All**.
- **YouTube playback** retries setup if LeadPipe started offline. If you switch accounts during startup, playback uses the new session.
- **Subscription exports** finish writing the JSON file before LeadPipe reports success. Replacing a longer export with a shorter one no longer leaves old data at the end.
- **Subtitles** clear when you switch videos, including when the next video has no captions.
- **Upcoming livestreams** show the scheduled time when YouTube puts the year first or uses a single digit for the hour.
- **DeArrow** keeps responding to changes in your title and thumbnail settings during long sessions.
- Corrected error messages in Japanese, Italian and Vietnamese.

<!-- leadpipe-room: 910 -->
