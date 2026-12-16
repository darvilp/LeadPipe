# LeadPipe 5.6.2.67

## Separate Video and Music queues

- Open **Play queue** and tap **Video** or **Music**. You can reorder, remove or clear items in the other list while playback continues. Tap **Resume Video**, **Resume Music** or a track to switch playback.
- Each queue remembers its place, track order, shuffle, repeat, speed, pitch and silence skipping. Your previous saved queue moves to the matching tab based on its Music mode setting.
- Music search, artist albums, music-tagged playlists and All Music use the Music queue. Regular browsing uses Video. Long-press a track to add it to the other queue.
- All Music keeps its remaining pages when you switch. For other online playlists, the saved queue retains the tracks already loaded. Live streams resume at the live edge.

## Android Auto

Android Auto uses the Music queue. **Resume Music** appears first in Music and suggestions when you have a saved queue, even without pinned playlists. Connecting alone leaves playback stopped. Disconnecting saves your place in Music and keeps Video available on the phone.

With audio focus enabled, LeadPipe requests focus before starting or resuming audio in Android Auto. This can help when the car shows a moving timer but you hear nothing. Another media app may pause.

**Audio focus in Android Auto** defaults to on when no value is saved. Your phone’s **Require audio focus** setting stays unchanged. The car switch appears under **Settings → Advanced** when Android Auto is enabled and **Require audio focus** is off.

If you used test builds 5.6.2.64 through 5.6.2.66, the previous off default may still be saved. While parked, pause LeadPipe, turn on the car switch and press **Play** again. See [Android Auto audio settings](https://github.com/darvilp/LeadPipe/wiki/Android-Auto#audio-focus-and-media-buttons).

## All Music

**Add to end of queue**, **Enqueue** and **Enqueue next** now load All Music in batches, even with an active queue. LeadPipe remembers where to insert the remaining songs, skips duplicates and preserves shuffled additions across restarts.

## Playlists and Play queue

- Use the full height of the drag handle at the edge of a playlist row to reorder tracks. Quick Enqueue has its own touch area.
- Fixed a crash when opening Play queue in landscape or rotating the phone with the queue open.
- Fixed a crash when a settings change arrived after leaving Bookmarks.
- Fixed a playback interruption when Android received a notification tied to the previous player.

Based on PipePipe v5.6.2. Includes Buffer ahead and uses the existing LeadPipe signing certificate and Room schema 903.
