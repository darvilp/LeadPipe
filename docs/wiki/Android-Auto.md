Android Auto starts new LeadPipe queues in [Music mode](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#tell-which-queue-you-are-using). You can leave **Require audio focus** off. You can also use Android Auto without adding the Music tab on your phone.

## Connect and play

1. While parked, open **Settings → Advanced** in LeadPipe on the phone. Make sure **Disable Android Auto** is **off**. On Android 12 and earlier it defaults to on.
2. If you changed that switch, restart LeadPipe and reconnect the phone to the car. Select **LeadPipe** as the media app in Android Auto.
3. Open **Playlists** and choose a saved playlist, then a track. **History** also lets you start from a recent item.

Disconnecting Android Auto stops the active car session and saves its queue position. Audio should stay off the phone speaker. Open the saved queue and press **Play** when you want to continue.

## Audio focus and media buttons

**Settings → Advanced → Require audio focus** controls whether LeadPipe asks Android for audio focus when playback starts. With it off, another app can keep playing. If you hear two apps, pause the other one, select LeadPipe on the car display and start a track there. Changing a playlist’s Music tag has no effect on audio focus.

**Resume playing** in the same settings screen controls whether LeadPipe resumes after a temporary loss of focus. It does not control which media app the car selects. After Android briefly lowers the volume, LeadPipe restores the previous level and respects an intentional mute.

If another app starts when you cycle sources, check the app shown on the car display before pressing **Play**. To narrow down a delay, compare tapping a track in LeadPipe with pressing the steering-wheel button. Note which app responds, whether LeadPipe’s timer advances while silent and how long sound takes to arrive.

## Music shortcuts and search

Set up [Music playlists on the phone](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#pin-playlists-for-music-and-android-auto) before driving.

| In the car | What to expect |
| --- | --- |
| **Music** | Appears first when you have a playable pin. Tap a playlist to start at its first track. Some head units also show these shortcuts as suggestions. |
| **Playlists** | Browse the tracks in a saved list. Pinned lists come first and other playlists stay accessible. |
| **Search** | Browsing YouTube Music song results leaves playback alone. When Android Auto sends LeadPipe a direct request to play a search, it starts the first playable song. |

If **Music** is missing, check the version in **About**. Look for the note on the playlist thumbnail and make sure the list contains tracks. If a playlist changed, reopen it. LeadPipe follows the selected track after a reorder and reports an error if it was removed.

LeadPipe routes fallback Play and Pause commands to the active phone or car session. Car and phone behavior can vary by head unit and Android version.

## All Music

With two or more playable pins, [All Music](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#all-music) appears first in **Music** and in suggestions requested by the car. Tap once to start the lists in saved order. The queue loads more tracks as you listen, even with **Auto-enqueue music** off. A song on more than one list plays once. You can still choose an individual playlist below **All Music**.

[Report a playback issue](https://github.com/darvilp/LeadPipe/issues) with the app version, phone and Android version, car or head unit, wired or wireless connection, audio focus setting and the steps that triggered it. Review logs for private information before sharing.
