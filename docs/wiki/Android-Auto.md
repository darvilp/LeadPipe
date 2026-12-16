You can play LeadPipe in Android Auto without adding a Music tab on your phone. Check **About** for your version. The public release is [5.6.2.63](https://github.com/darvilp/LeadPipe/releases/tag/leadpipe/v5.6.2.63). The separate car audio setting first appeared in test build 5.6.2.64.

## Connect and play

1. While parked, open **Settings → Advanced** in LeadPipe on the phone. Turn **Disable Android Auto** off. On Android 12 and earlier it defaults to on.
2. If you changed that switch, restart LeadPipe and reconnect the phone to the car.
3. Select **LeadPipe** as the media app in Android Auto. Open **Playlists** and choose a list, then a track. You can also start from **History**.

Disconnecting Android Auto stops the car session and saves your place. Playback should stay paused on the phone.

## Audio focus and media buttons

Audio focus lets Android coordinate media apps. When LeadPipe requests it, Spotify or another app may pause. You can keep **Require audio focus** off for phone playback and still request focus in the car on builds with the separate switch.

| Version in **About** | What to expect under **Settings → Advanced** |
| --- | --- |
| **5.6.2.63** | **Require audio focus** applies to both phone and car. There is no separate car switch. |
| **5.6.2.64–5.6.2.65** test builds | **Audio focus in Android Auto** defaults to off. Turn it on to request focus only in Android Auto when general focus is off. |
| **5.6.2.66** test build | The car switch still defaults to off. With focus enabled, LeadPipe requests it before starting or resuming audio. |
| **In development after 5.6.2.66** | The car switch starts **on** unless a value is already saved. If you used .64–.66, check the switch once. Those builds may have saved **off** even if you never touched it. |

The car switch appears only when Android Auto is enabled and **Require audio focus** is off. With general focus on, LeadPipe already requests focus for the phone and car. With both switches off, another app can keep playing. A Bluetooth-only connection uses the phone setting.

**Resume playing** controls whether to continue after a temporary interruption, such as a call. After a brief volume reduction, LeadPipe restores the previous level and respects an intentional mute. The car still controls which media source is selected.

### If the timer moves but you hear nothing

1. While parked, pause LeadPipe. On the phone, open **Settings → Advanced**.
2. If you use a build with the car switch and keep **Require audio focus** off, turn **Audio focus in Android Auto** on. You can leave the phone setting alone.
3. Select **LeadPipe** on the car display and press **Play** again. Changing the focus switch requires no reconnect. If Android declines the focus request, playback stays paused. Try **Play** after the interruption ends.
4. If playback advances silently, select **Android Auto** directly as the car’s audio source if available. Check which media app is shown before using a steering-wheel button. Cycling through sources can bring up another app.

When you [report a problem](https://github.com/darvilp/LeadPipe/issues), include your LeadPipe version, phone and Android version, head unit, connection type (wireless Android Auto, wired Android Auto or Bluetooth only), focus settings and whether pausing and playing restored audio. Mention if you had to change the car’s source.

## Music shortcuts and search

[Pin playlists on the phone](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#pin-playlists-for-music-and-android-auto) before driving. Some head units also show these shortcuts as suggestions.

| In the car | What to expect |
| --- | --- |
| **Music** | Appears first when you have a playable pin. Tap a playlist to start at its first track. In .65 and .66 a saved Music queue also makes this menu available. |
| **Playlists** | Browse individual tracks. Pinned lists come first and other saved lists remain available. |
| **Search** | Browse YouTube Music song results while playback continues. A direct request to play a search starts the first matching song. |

If a playlist changed, reopen it. LeadPipe follows the selected track after a reorder and reports an error if it was removed.

### Resume Music

In **5.6.2.65 and 5.6.2.66**, Android Auto uses the [Music queue](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#video-and-music-queues). Choose **Music → Resume Music** to pick up where you left off. It appears first when a saved Music queue exists, even without pins. Connecting alone leaves playback stopped. Disconnect before resuming **Video** on the phone.

## All Music

With at least two playable pins, choose **Music → All Music** to play them in saved order. [All Music](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#all-music) loads more tracks as you listen and skips repeats across the pins. This works with **Auto-enqueue music** off. Individual playlists remain available below it.
