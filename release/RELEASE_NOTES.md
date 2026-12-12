# LeadPipe 5.6.2.57

## Features

- **Play songs from an artist** in Music search. Plays up to 25 unique matching tracks in search order as background audio, with the existing queue options.
- **Open Play queue from the drawer** or from the in-player queue panel. The mini-player queue button has a larger touch target. The full queue can restore a saved queue paused when playback has stopped.
- **Hold the mini-player X to stop and clear the queue** after confirmation. A regular tap stops playback and keeps the saved queue.
- **Icons for queue actions** appear in toolbar and item menus and in the video-details dialog for playing now, appending, or replacing the queue.

## Fixes

- **Media buttons** now reach the active Android Auto or phone player when Android sends a fallback Play or Pause command. You can leave **Require audio focus** off.
- **Android Auto Now Playing artwork** updates when the current track's thumbnail loads, including after playback has already started.
- **Downloads** retry interrupted transfers and preserve completed tracks when a server ignores a resume request. Older download histories retain file sizes over 2 GB after an upgrade.
- **Previous** skips removed entries and no longer repeats the current track after shuffling. Reopening the queue clears stale rows, and live streams keep the elapsed time visible.
- **Shared links** handle malformed query parameters, Google redirects and YouTube Music links across device languages.

Based on PipePipe v5.6.2. This candidate includes Buffer ahead and uses the existing LeadPipe signing certificate and Room schema 903.
