Android Auto uses LeadPipe’s [Music queue](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#video-and-music-queues). You can use it without adding the Music tab on your phone.

## Connect and play

1. While parked, open **Settings → Advanced** in LeadPipe on the phone. Turn **Disable Android Auto** off. On Android 12 and earlier it defaults to on.
2. If you changed that switch, restart LeadPipe and reconnect the phone to the car.
3. Select **LeadPipe** on the car display. For a first session, try **Playlists**, **History** or a song search. Once you’ve saved a Music queue, choose **Music → Resume Music** to pick up where you left off.

Disconnecting Android Auto stops the car session and saves your place. Playback should stay paused on the phone.

### Can’t find the app or the Music menu?

- **LeadPipe is missing from the car display.** Check **Disable Android Auto** on the phone. It must be off. Restart the app and reconnect after changing it. Check that LeadPipe is selected in Android Auto’s launcher settings if it appears there.
- **LeadPipe opens but Music is missing.** Start a song, [pin a playlist](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#pin-playlists-for-music-and-android-auto) or [follow an artist](https://github.com/darvilp/LeadPipe/wiki/My-Artists). The Music menu appears when you have a saved Music queue, a playable pin or a followed artist.
- **Music is there but Resume Music is missing.** Start a track first. Resume appears once there’s a saved Music queue.

## Audio focus and media buttons

LeadPipe asks Android for media focus before starting or resuming audio when focus is enabled. This can help when playback advances silently on wireless Android Auto. Spotify or another media app may pause.

To request focus only in the car, open **Settings → Advanced** and turn **Require audio focus** off. Leave **Audio focus in Android Auto** on. You’ll see the car switch when Android Auto is enabled and general audio focus is off.

| Settings | Phone and Bluetooth only | Android Auto |
| --- | --- | --- |
| **Require audio focus** on | Requests focus | Requests focus |
| **Require audio focus** off, **Audio focus in Android Auto** on | Skips focus | Requests focus |
| Both off | Skips focus | Skips focus |

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/ff5cc3824ffb9619b46f43e7265602b95de88361/docs/wiki/images/walkthroughs/aa-active.png" alt="Advanced settings with Disable Android Auto switched off" width="235"> <img src="https://raw.githubusercontent.com/darvilp/LeadPipe/ff5cc3824ffb9619b46f43e7265602b95de88361/docs/wiki/images/walkthroughs/carfocus.png" alt="Require audio focus off and Audio focus in Android Auto on" width="235">

*These are phone settings. To request focus only in the car, turn off the two switches labeled **Disable Android Auto** and **Require audio focus**. Leave **Audio focus in Android Auto** on.*

The car switch defaults to on. If you’ve used LeadPipe before, check your saved setting.

With audio focus enabled, Android 8 and later handle temporary volume changes during navigation prompts and notifications. On Android 7, LeadPipe lowers playback to 20% of its previous level and restores it afterward. If you mute or adjust the player during a prompt, LeadPipe keeps your change.

**Resume playing** controls whether playback resumes after a temporary pause, such as a call. The car still controls which media source is selected.

If the player pauses after losing its connection, reconnect and press **Play** to retry the current track.

### If the timer moves but you hear nothing

1. While parked, pause LeadPipe. On the phone, open **Settings → Advanced**.
2. If **Require audio focus** is off, turn **Audio focus in Android Auto** on. If general focus is on, the car is already covered.
3. Select **LeadPipe** on the car display and press **Play** again. Changing the focus switch requires no reconnect. If Android declines the focus request, playback stays paused. Try **Play** after the interruption ends.
4. If playback advances silently, select **Android Auto** directly as the car’s audio source if available. Check which media app is shown before using a steering-wheel button. Cycling through sources can bring up another app.

When you [report a problem](https://github.com/darvilp/LeadPipe/issues), include your LeadPipe version, phone and Android version, head unit, connection type (wireless Android Auto, wired Android Auto or Bluetooth only), focus settings and whether pausing and playing restored audio. Mention if you had to change the car’s source.

## Music shortcuts and search

Before driving, open **Bookmarked Playlists → All** on the phone. Tap the **TV** on a playlist thumbnail to [pin it to Music](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#pin-playlists-for-music-and-android-auto). Check **Music & Auto** to see your saved pins. Some head units also show them as suggestions.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/d79e18620e76fc451e3a95c793c12eb4410ab8bf/docs/wiki/images/guides/music-auto.png" alt="Bookmarked Playlists on the phone with Music and Auto selected, All Music and two pinned playlists" width="260">

*On the phone, **Music & Auto** shows both pinned playlists. With two playable pins, **All Music** appears above them.*

If you tapped the video count inside a playlist, the [queue choice](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#choose-a-queue-for-an-open-playlist) lasts only for that visit. Use the thumbnail in **Bookmarked Playlists** to keep the shortcut in the car.

| In the car | What to expect |
| --- | --- |
| **Music** | Appears first when you have a saved Music queue, a playable pin or a followed artist. Tap a playlist to start at its first track. |
| **Playlists** | Browse individual tracks. Pinned lists come first and other saved lists remain available. |
| **Search** | Browse YouTube Music song results while playback continues. A direct request to play a search starts the first matching song. |

If a playlist changed, reopen it. LeadPipe follows the selected track after a reorder and reports an error if it was removed.

While parked, use the phone to [filter automatic suggestions](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#keep-disclosed-ai-content-out-of-auto-enqueue) or [turn off SponsorBlock skipping for one channel](https://github.com/darvilp/LeadPipe/wiki/SponsorBlock#turn-off-skipping-for-one-channel). These settings also apply in the car. You can still play a song directly from search.

### Resume Music

Choose **Music → Resume Music** to pick up where you left off. It appears first when a saved Music queue exists, even without pins. Connecting alone leaves playback stopped. Disconnect before resuming **Video** on the phone.

## All Music

With at least two playable pins, choose **Music → All Music** to play them in saved order. [All Music](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#all-music) loads more tracks as you listen and skips repeats across the pins. This works with **Auto-enqueue music** off. Individual playlists remain available below it.

## Artist radio

After you [follow an artist](https://github.com/darvilp/LeadPipe/wiki/My-Artists) on the phone, **Music** also appears without a saved queue or playlist pins.

- Choose **Music → All Artists** to hear one random song per available artist each round.
- For a smaller selection, open **Music → My Artists** on the phone, open a group’s menu and choose **Pin to Android Auto**. Add members if the group is empty. Select the group under **Music** in the car to start radio.
- **Unpin from Android Auto** removes the shortcut and keeps the group. Artist groups and follows don’t count toward the two playlists needed for **All Music**.
