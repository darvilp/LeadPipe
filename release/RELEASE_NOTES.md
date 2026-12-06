# LeadPipe 5.6.2.52 CI candidate

Music auto-enqueue, **Add from Up Next**, and the **Next** panel now accept songs by different artists from YouTube Music Songs search. Automatic additions still skip tracks already in the queue.

Try the Music prototype from **Settings → Appearance → Content of main page → Add → Music**.

- Search YouTube Music for songs, albums, artists, or playlists. Tap a song to start background audio from the list. Albums offer **Play all** and **Shuffle**.
- The toolbar search opens YouTube Music with Songs selected when the Music tab is active.
- The Music tab has shortcuts for Songs, Albums, Artists, and Playlists.
- Tap quick enqueue on an album or playlist to append its tracks in order. Hold to put the tracks immediately after the playing item.
- **Add from Up Next** sits next to **Add to playlist**. Tap to add suggestions from the current item, or hold to draw suggestions from across the queue.
- Automatic suggestions skip entries already in the queue. Explicit enqueues can add the same entry again.
- YouTube album headers show the generated **Album** label in place of **I-albhamu**.
- When SponsorBlock is enabled and a track has **Music: Non-Music Section** markers, a Music queue skips those sections automatically.
- **Auto-enqueue music** extends a Music queue with unqueued songs from YouTube Music search, using the current artist as the search term. The Music tab has a switch for this setting and an entry point to the existing play queue.
- The current Music queue restores paused in the background player after an app restart.
- The mini-player follows the active track when background playback advances while another video's details are open.
- Opening a YouTube Music artist result shows a Songs search for that artist.
- A music note marks Music queues in the player and miniplayer. Use **Music mode** in the play queue overflow menu to change the current queue's mode.
- In Music mode, the **Next** panel and **Add from Up Next** draw from YouTube Music Songs. Starting a new queue in Android Auto defaults to Music mode.
- This CI candidate enables **Buffer ahead** for testing. It can preload the start of the next item once the current item is fully buffered.

Built on LeadPipe 5.6.2.46 and PipePipe v5.6.2. This build uses the existing signing certificate and Room schema 903.
