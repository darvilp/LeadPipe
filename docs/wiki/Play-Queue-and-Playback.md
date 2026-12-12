## Add items without leaving your screen

- Tap the small enqueue button on a video, album, or playlist row to append it. Press and hold to put it immediately after the playing item. A finite album or playlist is inserted as one batch in its listed order. For an endless Mix, quick enqueue takes the first page.
- With an empty queue, Quick Enqueue from regular browsing starts playback in the mini-player on the current screen. To start audio-first playback from Music search, tap the song itself.
- The usual **Enqueue** actions are also available in row menus. You can long-press **Background**, **Popup**, or a playback button in a list header to append while keeping your current player mode.

## Browse, switch players, or open details

Open another video's details while the current queue plays. When LeadPipe asks what to do with an active queue, choose **Play now and keep queue**, **Add to end of queue**, or **Replace queue and play** as available. Use the **Switch to Main**, **Switch to Background**, or **Switch to Popup** actions to move a session and keep the queue, position, and play/pause state.

Tap the title bar in the full Play Queue screen or in fullscreen to open the playing video's details. You can also expand the mini-player from other screens.

## Add a batch of suggestions

Open Play Queue and find **Add from Up Next** beside **Add to playlist**.

- Tap to append suggestions from the current video.
- Press and hold to also use a limited selection of other queued items as seeds.
- Review the new entries in the queue. Swipe any unwanted item away. This action skips videos already in the queue and duplicates within the batch. Regular enqueue still allows intentional repeats.

In a [Music queue](https://github.com/darvilp/LeadPipe/wiki/Music-Mode), the same button gets songs from YouTube Music instead of from the regular related videos list.

## Edit or resume the queue

| Control | What it does |
| --- | --- |
| **Undo** | After swiping away an item or choosing **Remove**, tap **Undo** while it is visible to put that item back near its previous neighbors. |
| **Move to play next** | Press and hold an existing row and choose this action to move it directly after the current item. |
| **Remove before current** | Open the queue menu and confirm the number of earlier entries to remove. The current item and the items after it stay queued. |
| **Clear queue** | Use the queue menu to discard the queue and its saved checkpoint. |

Reopen LeadPipe after a restart to restore the saved queue paused at its saved position. Use **Play** to resume.

## Read the time displays

Tap the playtime summary above the queue to switch between elapsed and remaining media time. Elapsed time counts entries before the current item at their full durations, plus the current position. Partially loaded queues show totals for loaded items. A plus sign means the displayed value is a lower bound because a duration is unknown. These figures show media time at 1× speed.

Tap the time on the right of the player's seek bar to toggle the current video's total duration and remaining media time.

While playing, the remaining-time displays also estimate when the current item or queue will finish at your playback speed. For example, 45 minutes of media at 1.5× takes about 30 minutes. The queue estimate covers the items currently queued. It updates when you add songs or change speed. Silence skipping and SponsorBlock can make playback finish earlier.

The estimate disappears when playback pauses, repeat is on or the current item is live. A queue also needs to be fully loaded with known remaining durations.

## Buffer ahead

The [5.6.2.52 release](https://github.com/darvilp/LeadPipe/releases/tag/leadpipe/v5.6.2.52) includes Buffer ahead. Once a finite item has finished buffering, LeadPipe can preload the start of the next queued item. This can help during a weak connection. It works automatically in builds that enable it. Use **Download** if you need a complete copy for offline playback.
