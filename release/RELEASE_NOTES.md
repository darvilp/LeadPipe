# LeadPipe 5.7.1.82

**Installing for the first time?** Open **Assets** below and choose the file ending in `-arm64-v8a.apk` for most recent Android phones. [Installation help](https://github.com/darvilp/LeadPipe/wiki/Getting-Started#install-leadpipe).

**Before updating**, save a backup with **Settings → Backup → Export database**. Keep this ZIP if you might go back to an older LeadPipe version. Older versions can’t open the upgraded library.

## What’s new

- **What’s New** places live streams alongside uploads by start time. When the start time is unknown, LeadPipe remembers when it first saw the broadcast so it stays in place across refreshes.
- **Android Auto** shows the saved Music queue and current track while paused. Press Play to resume. If Shuffle is missing from the compact card, try **Settings → Advanced → Prioritize Shuffle in Android Auto**. The car controls which buttons appear.
- **Quick Enqueue** in search can now send results to either queue. Tap the music note or TV to switch destinations for that search. Use the message after adding an item to move it to the other queue or copy it when it’s already playing.
- **Video details** has a Music button. Tap to add to Music or hold to play next. Download moves to the former sleep timer position.
- **Navigation** lets you hold the back arrow in the toolbar to return to your last main tab.
- **Export for PipePipe** in **Settings → Backup** creates a separate library ZIP for PipePipe 5.7.1. Back up PipePipe first because importing replaces its library. Keep regular LeadPipe backups for LeadPipe only.

## Fixes

- **Playlists** can be dragged into a new order in the **Music & Auto** and **Video** filters. Hidden playlists keep their places in **All**.
- **Shorts** show view counts in search when YouTube provides them.
- **Feed errors** no longer reappear when you rotate the screen. Temporary connection and YouTube server errors offer a retry outside fullscreen playback.
- **Downloads** can open again when a saved download points to a missing file or a folder LeadPipe can no longer access. If a drive is disconnected or folder access has changed, reconnect it or restore access and restart LeadPipe before retrying the download.
- **Blocklists** no longer crash when you add an entry while searching. New entries only appear in the filtered list when they match your search.
