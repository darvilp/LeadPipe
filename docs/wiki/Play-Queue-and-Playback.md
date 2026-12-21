## Now playing

Open another video’s details while you listen. Look for the **Now playing** bar with the current title and playback controls. It stays in reach as you scroll and follows the queue if you skip a track.

- Tap the **thumbnail or title** to return to the current track’s details. The bar disappears once you’re there.
- Tap **Pause** or **Play** on the right to keep your place on the page you’re reading.

| Where you are | How to return to the current track |
| --- | --- |
| Search, a channel or a playlist | Tap the mini-player title or thumbnail, or swipe up on the mini-player. |
| A screen with the navigation drawer | Open the drawer and tap **Now playing** above **Play queue**. It appears when a track is playing or paused. |
| Fullscreen video or the full Play queue screen | Tap the title bar. |

Opening details keeps the queue, playback position and player mode. A paused track stays paused. If you’re listening in Background mode and want to see the video, choose **Switch to Main**.

Open **Play queue** from the mini-player to see what’s playing and what comes next.

## Video and Music queues

LeadPipe saves **Video** and **Music** separately. When you upgrade from a version with one queue, its [Music mode setting](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#tell-which-queue-you-are-using) determines which tab gets the saved queue.

You can leave a video partway through, listen to music in the car and pick up the video later.

1. Open **Play queue** from the drawer. Tap **Music** to inspect the list. The video keeps playing while you change tabs, drag tracks to reorder them, swipe to remove them or clear the other list.
2. Tap **Resume Music** to continue from the saved position, or tap a different track to start it from the beginning. If the list is empty, start a song from **Music** or a [pinned playlist](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#pin-playlists-for-music-and-android-auto).
3. In [Android Auto](https://github.com/darvilp/LeadPipe/wiki/Android-Auto#resume-music), choose **Music → Resume Music**. After disconnecting, open **Play queue → Video → Resume Video** on the phone to return to your video.

Each queue remembers its place, track order, shuffle, repeat, playback speed, pitch and silence skipping. Only one queue plays at a time. **All Music** remembers which playlists to load next. Other online playlists retain the tracks already loaded. Live streams resume at the live edge.

[My Artists](https://github.com/darvilp/LeadPipe/wiki/My-Artists) also saves the remaining selection, so the next batch can load after you resume.

### Choose where a track goes

Regular browsing adds to **Video**. Music search, artist albums, music-tagged playlists and All Music add to **Music**. Watch for the message naming the destination. To choose the other queue, hold a track and select **Add to Music queue** or **Add to Video queue**. This copies the track and keeps the current queue playing.

## Add items without leaving your screen

- Tap the small enqueue button on a video, album, or playlist row to append it. Press and hold to put it immediately after the playing item. A finite album or playlist is inserted as one batch in its listed order. For an endless Mix, quick enqueue takes the first page.
- Quick Enqueue adds tracks to their [destination queue](#choose-where-a-track-goes) even if you’re listening to the other one. To start background playback from Music search, tap the song itself.
- The usual **Enqueue** actions are also available in row menus. You can long-press **Background**, **Popup**, or a playback button in a list header to append while keeping your current player mode.

## Browse, switch players, or open details

When you open another video’s details, you can [play it now, choose **Enqueue next**, add it to the end or replace the queue](#playlist-and-video-controls). To move the same session to another player, choose **Switch to Main**, **Switch to Background** or **Switch to Popup**. These actions keep your queue, position and play/pause state.

### Keep listening when you press Home

Check **Settings → Player → Minimize on app switch**. Select **Minimize to background player** to keep listening when you leave the main video player. **None** pauses playback. **Minimize to popup player** moves the video to a floating window.

Both the Video and Music queues can keep the current item buffered when you press Home or browse another video’s details. When you return to the main player, the picture can come back without interrupting the audio. If the queue advances while you’re away, LeadPipe keeps video quality controls available for the next item. Keeping a combined audio and video file open can use extra data and battery.

Choose **Switch to Background** to use an audio-only stream when available. Opening the app or browsing details keeps that choice until you switch players.

## Choose when to add suggestions

With repeat off, LeadPipe can add a suggestion when you reach the end of a queue. Each queue has its own switch.

| Queue | Where to change it | Default |
| --- | --- | --- |
| Video | **Settings → Player → Auto-enqueue next stream** | Off |
| Music | **Auto-enqueue music** on the Music tab or beside the **Next** list | On |

Turning these off still lets you [add a batch yourself](#add-a-batch-of-suggestions). [All Music](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#how-the-queue-fills) and [Artist radio](https://github.com/darvilp/LeadPipe/wiki/My-Artists#artist-radio) keep loading tracks from your selection.

## Keep disclosed AI content out of auto-enqueue

Turn on **Settings → Player → Exclude AI content from auto-enqueue** to skip YouTube suggestions labeled as AI-generated or altered. This filter starts off. It applies to both queues and leaves their auto-enqueue switches as you set them.

- **What changes** — LeadPipe rechecks the next automatic suggestion when you enable the filter. The current track keeps playing. You can still play search results, enqueue tracks, use playlists and choose **Add from Up Next**.
- **Where to look** — Open a video’s **Description** to see YouTube’s disclosure at the top. Search results can show **Made with AI** when YouTube supplies the label or LeadPipe has recently seen it for that video. Search makes no extra requests for labels. You can see them with the filter off.
- **What the label means** — YouTube can flag altered audio or visuals even when only part of a video uses AI. LeadPipe relies on YouTube’s disclosure. It ignores automatic dubbing alone and can miss undisclosed content.

If a suggestion has no label, LeadPipe can check its video details in the background. Each round can use extra data for up to three new checks, with a five-second limit overall. LeadPipe skips suggestions it can’t check. If none qualifies, the queue ends after the current track.

## Add a batch of suggestions

Open Play Queue and find **Add from Up Next** beside **Add to playlist**.

- Tap to append suggestions from the current video.
- Press and hold to also use a limited selection of other queued items as seeds.
- LeadPipe skips videos already in the queue and duplicates within the batch. Swipe to remove anything you don’t want. You can still enqueue repeats yourself.

In a [Music queue](https://github.com/darvilp/LeadPipe/wiki/Music-Mode), the same button gets songs from YouTube Music instead of from the regular related videos list.

## Edit or resume the queue

| Control | What it does |
| --- | --- |
| **Undo** | After swiping away an item or choosing **Remove**, tap **Undo** while it is visible to put that item back near its previous neighbors. |
| **Move to play next** | Press and hold an existing row and choose this action to move it directly after the current item. |
| **Remove before current** | Open the queue menu and confirm the number of earlier entries to remove. The current item and the items after it stay queued. |
| **Clear queue** | Use the queue menu to discard the queue and its saved checkpoint. |

Reopen LeadPipe after a restart to restore the saved queue paused at its saved position. Use **Play** to resume.

### Open, stop or clear the queue

Open **Play queue** from the navigation drawer or choose **Open full queue** in the player’s queue panel.

- Tap **×** on the mini-player to stop. Open the [queue tab](#video-and-music-queues) and tap **Resume Video** or **Resume Music** to play again.
- Hold **×** and confirm **Stop and clear queue** to discard the saved queue too. Cancel to keep listening.

## Read the time displays

Tap the playtime summary above the queue to switch between elapsed and remaining media time. Elapsed time counts entries before the current item at their full durations, plus the current position. Partially loaded queues show totals for loaded items. A plus sign means the displayed value is a lower bound because a duration is unknown. These figures show media time at 1× speed.

Tap the time on the right of the player's seek bar to toggle the current video's total duration and remaining media time.

In remaining-time view, the approximate finish time uses your playback speed. For example, 45 minutes of media at 1.5× takes about 30 minutes. The estimate can change when you add tracks, skip segments or change speed. It disappears while paused, with repeat on or during a live stream. A queue estimate also needs a fully loaded queue with known remaining durations. While [All Music](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#how-the-queue-fills) is loading more playlists, the remaining time covers only the tracks already in the queue.

## Buffer ahead

Once the current item is fully buffered, LeadPipe can preload the start of the next one. This happens automatically when both items are finite and support caching. Memory and cache limits can restrict how much loads. Use **Download** for a complete offline copy.

Watch the thin bar on the **next item’s thumbnail** in the queue. It estimates how much of that track is buffered. The current player’s seek bar still describes the current track. The next bar appears only after some of the next track has buffered and its duration is known. You won’t see it with repeat-one, during a live stream or when there’s no eligible next item.

## Stable volume

Under **Settings → Advanced → Player**, turn on **Stable volume for Music** or **Stable volume for Video** to reduce the difference between loud and quiet passages. Both start off. Android Auto uses Music. Moving a video to the background keeps the Video queue setting.

LeadPipe chooses YouTube’s processed audio when available for your language. Otherwise it keeps the regular track. Changing a switch leaves the current track and already buffered items alone. The new setting applies as LeadPipe loads more items.

Downloads have their own choice. For audio, choose a format marked **Stable volume**. For video, tick **Stable volume** when a compatible alternate track is available. Automatic downloads prefer regular audio.

## Playlist and video controls

### Play a shared video now or next

Suppose **A** is playing in the main player and **C** is next in your Video queue. A friend sends you **B**. To read its description first, open **Settings → Player**, set **Preferred 'open' action** to **Show info** and set **Autoplay** to **Never**.

Open the link in LeadPipe. Tap **B**’s large thumbnail to bring up **Play this video**. Here’s what each choice does with shuffle and repeat off. The bold letter marks the item playing.

| Choice | Queue after your choice | What happens |
| --- | --- | --- |
| **Play now and keep queue** | A → **B** → C | B starts on screen. C still comes next. |
| **Enqueue next** | **A** → B → C | A keeps playing. B starts when A ends. |
| **Add to end of queue** | **A** → C → B | A keeps playing. B waits until after C. |
| **Replace queue and play** | **B** | B starts a new queue. A and C leave this queue. |

To go back to **A** without adding **B**, tap the title or thumbnail in the [Now playing bar](#now-playing). If the queue changes while the dialog is open, press **Play** again to choose from the updated queue.

**Music shortcut.** With a Music queue active, tapping Play on a different single video can insert it after the current song and start it immediately, skipping the dialog. To add it for later, check the [destination queue](#choose-where-a-track-goes), then tap [Quick Enqueue](#add-items-without-leaving-your-screen) to append or hold it to put the video next.

### Choose a queue for an open playlist

Tap the count, such as **12 videos**, on a local or online playlist, including one opened from a link. The TV means Video and the note means Music. This sets the destination for **Play All** and Quick Enqueue. In Music, **Shuffle** takes the place of **Background**.

The choice survives refresh and rotation. Reopening the playlist restores the usual destination for that link or pin. To keep a playlist in Music and show it in the car, [pin it in Bookmarked Playlists](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#pin-playlists-for-music-and-android-auto). Neither action interrupts playback.
