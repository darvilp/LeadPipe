# LeadPipe 5.7.1.83

**Installing for the first time?** Open **Assets** below and choose the file ending in `-arm64-v8a.apk` for most recent Android phones. [Installation help](https://github.com/darvilp/LeadPipe/wiki/Getting-Started#install-leadpipe).

## Fixes

- **Bookmarked Playlists** remembers successive moves in **Music & Auto** and **Video**. You can switch filters and keep dragging without reopening the screen. Hidden playlists keep their places in **All**.
- **YouTube playback** retries setup if LeadPipe started offline. If you switch accounts during startup, playback uses the new session.
- **Subscription exports** finish writing the JSON file before LeadPipe reports success. Replacing a longer export with a shorter one no longer leaves old data at the end.
- **Subtitles** clear when you switch videos, including when the next video has no captions.
- **Upcoming livestreams** show the scheduled time when YouTube puts the year first or uses a single digit for the hour.
- **DeArrow** keeps responding to changes in your title and thumbnail settings during long sessions.
- Corrected error messages in Japanese, Italian and Vietnamese.
