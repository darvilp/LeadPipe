# LeadPipe changes since 5.6.2.54

## Features

- **[All Music](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#all-music-in-development)** combines two or more playable Music playlists in saved order and keeps the first occurrence of each track. Start it from Android Auto’s **Music** section, or play, shuffle or enqueue from **Music** or **Bookmarked Playlists → Music & Auto** on the phone. This feature was added after the .60 test build.
- **Music and video playlists** switch with one tap on the TV or music note on a saved playlist thumbnail. Filter Bookmarked Playlists by **All**, **Music & Auto** or **Video**. Existing pins carry over, and the Music tab still lets you change several playlists at once.
- **[Android Auto](https://github.com/darvilp/LeadPipe/wiki/Android-Auto)** offers one-tap Music playlists and suggestions. Open **Playlists** to pick a track. Search uses YouTube Music songs. Browsing leaves playback alone, while a direct play request starts the first playable result.
- **[Artist search](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#play-an-artists-albums)** in Music opens the selected artist’s channel directly. Choose **Play All** or **Enqueue** to play albums in order or shuffle the albums while keeping the tracks on each album in order.
- **Topic channels** show a Featured list of videos, playlists and stations when YouTube supplies a Home page and no Videos tab.
- **[Next item buffering](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#buffer-ahead)** shows an estimate on the next queue thumbnail once the current item is fully buffered and the next one has started loading.
- **Estimated finish times** reflect playback speed in the remaining-time displays for the current item and a fully loaded queue.
- **Open Play queue from the drawer** or from the in-player queue panel. The mini-player queue button has a larger touch target. The full queue can restore a saved queue paused when playback has stopped.
- **Hold the mini-player X to stop and clear the queue** after confirmation. A regular tap stops playback and keeps the saved queue.
- **Icons for queue actions** appear in toolbar and item menus and in the video-details dialog for playing now, appending, or replacing the queue.

## Fixes

- **[Music queues](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#keep-listening-when-you-press-home)** can keep the current song buffered when you press Home and return to the main player. When audio and video share a file, keeping it open can use more data and battery until the song ends. Regular video queues and the Background player keep their existing behavior.
- **The Next tab** can reopen after Android restores the screen even if the cached recommendations are gone.
- **Quick enqueue** starts a new queue in the saved playlist’s mode. Adding tracks to an existing queue keeps its current mode.
- **YouTube labels** display Topic and Favorites in English on artist pages and saved Favorites playlists. Custom playlist titles stay unchanged.
- **Android Auto** follows the selected song after a playlist reorder. Deleted songs and playlists return an error instead of starting another track or leaving the request pending. History works without artwork and plays a repeated entry once.
- **Channel search** reads results from more YouTube layouts and checks recent upload titles when a search returns nothing. Channels without a public uploads playlist can still return an empty search.
- **YouTube Music stations** keep their playlist links when no starting video is provided.
- **Media buttons** now reach the active Android Auto or phone player when Android sends a fallback Play or Pause command. You can leave **Require audio focus** off.
- **Android Auto Now Playing artwork** updates when the current track's thumbnail loads, including after playback has already started.
- **Downloads** retry interrupted transfers and preserve completed tracks when a server ignores a resume request. Older download histories retain file sizes over 2 GB after an upgrade.
- **Previous** skips removed entries and no longer repeats the current track after shuffling. Reopening the queue clears stale rows, and live streams keep the elapsed time visible.
- **Shared links** handle malformed query parameters, Google redirects and YouTube Music links across device languages.

Based on PipePipe v5.6.2. This candidate includes Buffer ahead and uses the existing LeadPipe signing certificate and Room schema 903.
