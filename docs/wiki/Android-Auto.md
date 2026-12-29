Android Auto uses LeadPipe’s [Music queue](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#video-and-music-queues). You can use it without adding the Music tab on your phone.

**[Experimental 5.7.1.89](https://github.com/darvilp/LeadPipe/releases/tag/leadpipe/v5.7.1.89)** adds [subscriptions and group playback](#listen-to-subscriptions) and [playback speed](#change-playback-speed).

## Connect and play

### Allow LeadPipe in Android Auto

**Installed the APK from GitHub?** While parked, enable **Unknown sources** in **Android Auto** on your phone so LeadPipe can appear in the car. Android Auto has its own developer mode. You can leave the phone’s system developer options and USB debugging off.

1. Search the phone’s **Settings** for **Android Auto** and open it. Scroll to **About** and tap **Version**.
2. Tap the expanded **Version and permission info** section 10 times. Tap **OK** when asked to allow development settings. If **Developer settings** already appears in the menu, skip this step.
3. In Android Auto settings, open **⋮ → Developer settings** and check **Unknown sources**. This also allows other supported apps installed outside Google Play. Only install apps you trust.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/f58f00dac2f929289494e26fcc131ccf0eef83a6/docs/wiki/images/controls/auto-route.png" alt="Android Auto menu guide. Open Version, tap the expanded information ten times, confirm, then enable Unknown sources in Developer settings." width="406">

[Google’s instructions for Android Auto developer mode](https://developer.android.com/training/cars/testing#developer-mode) · [Which apps can use Unknown sources](https://developer.android.com/training/cars/testing#unknown-sources)

### Start listening

1. In **LeadPipe → Settings → Advanced**, turn **Disable Android Auto** off. On Android 12 and earlier it defaults to on.
2. Restart LeadPipe if you changed its switch. Connect or reconnect the phone to the car.
3. Select **LeadPipe** on the car display. For a first session, try **Playlists**, **History** or a song search. If you already have a Music queue, [press Play to resume it](#resume-music).

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/ff5cc3824ffb9619b46f43e7265602b95de88361/docs/wiki/images/walkthroughs/aa-active.png" alt="LeadPipe Advanced settings with Disable Android Auto switched off." width="260">

*Leave **Disable Android Auto** off so the car can find LeadPipe.*

Disconnecting Android Auto stops the car session and saves your place. Playback should stay paused on the phone.

### Can’t find the app or the Music menu?

- **LeadPipe is missing from the car display.** Check [Unknown sources in Android Auto](#allow-leadpipe-in-android-auto) and [Disable Android Auto in LeadPipe](#start-listening). On the phone, open **Android Auto → Customize launcher**. If LeadPipe is listed, select it and reconnect.
- **LeadPipe opens but Music is missing.** Start a song, [pin a playlist](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#pin-playlists-for-music-and-android-auto) or [follow an artist](https://github.com/darvilp/LeadPipe/wiki/My-Artists). The Music menu appears when you have a saved Music queue, a playable pin or a followed artist.
- **Music is there but Resume Music is missing.** Start a track first. Resume appears once there’s a saved Music queue.

## Listen to subscriptions

**[Experimental 5.7.1.89](https://github.com/darvilp/LeadPipe/releases/tag/leadpipe/v5.7.1.89)** · While parked, refresh **What’s New** or a [channel group](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups#set-up-a-group-feed) on your phone. LeadPipe reads that saved feed in the car. Browsing doesn’t refresh channels or download videos for offline playback.

Open **LeadPipe → Subscriptions** on the car display. If you see only suggestions, open the full LeadPipe library.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/d1cfabcd66d7004ca6845646ee1f02515485e793/docs/wiki/images/feed-and-auto/auto-home.png" alt="Menu preview with What’s New, Channel groups and Channels under Subscriptions." width="640">

*The previews here use LeadPipe’s Android Auto menus with a sample library. Your car controls the layout.*

| Choose | What opens |
| --- | --- |
| **What’s New** | The phone’s main feed, with its saved order and per-channel limit. |
| **Channel groups** | Your groups. Each keeps its own content rules, order and limit. |
| **Channels** | Channels with saved feed items, listed alphabetically. Open one for its newest items, even if you’ve limited a group to one per channel. |

Each feed, group or channel shows up to **30** items. Use **More groups** or **More channels** for longer directories. **Show watched items** on the phone affects all three views.

### Play a group or add it to Music

1. On the phone, pick a group and [show one short upload per channel](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups#sort-and-limit-a-feed).
2. On the car display, open **Subscriptions → Channel groups** and choose your group. Here we use **Road trip**.
3. Pick a single upload or use one of the two group actions. The number in parentheses counts the items shown. Queue rules can skip duplicates.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/d1cfabcd66d7004ca6845646ee1f02515485e793/docs/wiki/images/feed-and-auto/auto-list.png" alt="Road trip menu preview. Play all (4) and Enqueue all (4) appear above the four shortest uploads." width="640">

| Choose | What happens to Music |
| --- | --- |
| A single upload | Plays it now and keeps the rest of your Music queue. |
| **Play all (4)** | Replaces Music with these four items and starts playback. |
| **Enqueue all (4)** | Adds the selection to the end in feed order. Current playback continues. A paused queue stays paused. |

Even a video from **Subscriptions** plays as audio in **Music**. Your **Video** queue keeps its place. If you’re partway through an upload, leave watch history and playback resume enabled to continue from that point.

<details>
<summary>Watch · Play a group or add it to Music (16 seconds)</summary>

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/d1cfabcd66d7004ca6845646ee1f02515485e793/docs/wiki/images/feed-and-auto/group-in-the-car.gif" alt="Menu preview from Subscriptions through Channel groups to the four uploads in Road trip, with Play all and Enqueue all." width="640">

</details>

**Missing an upload?** Refresh on the phone, then reopen the list in the car. Check **Show watched items**, the group’s [content settings](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups#if-an-item-is-missing) and **Sort and limit**. Use **Channels** to look beyond a group’s limit. **Play all** and **Enqueue all** appear only inside a group with items.

## Change playback speed

On **[Experimental 5.7.1.89](https://github.com/darvilp/LeadPipe/releases/tag/leadpipe/v5.7.1.89)**, open the car player’s actions while using **Music**. Select **Playback speed**. Each press advances through **1× → 1.25× → 1.5× → 1.75× → 2× → 1×**.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/d1cfabcd66d7004ca6845646ee1f02515485e793/docs/wiki/images/feed-and-auto/auto-speed.png" alt="Playback speed preview showing the 1.25× icon and the five available steps." width="622">

<details>
<summary>Watch · Cycle through the car playback speeds (12 seconds)</summary>

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/d1cfabcd66d7004ca6845646ee1f02515485e793/docs/wiki/images/feed-and-auto/speed.gif" alt="Preview of the Playback speed action stepping from 1× to 2× and back to 1×." width="622">

</details>

Look in the extra controls if the button is missing on a compact card. The car decides which actions it displays. The speed change applies to Music. Video has its own speed setting.

## Audio focus and media buttons

LeadPipe asks Android for media focus before starting or resuming audio when focus is enabled. This can help when playback advances silently on wireless Android Auto. Spotify or another media app may pause.

To request focus only in the car, open **Settings → Advanced** and turn **Require audio focus** off. Leave **Audio focus in Android Auto** on. You’ll see the car switch when Android Auto is enabled and general audio focus is off.

| Settings | Phone and Bluetooth only | Android Auto |
| --- | --- | --- |
| **Require audio focus** on | Requests focus | Requests focus |
| **Require audio focus** off, **Audio focus in Android Auto** on | Skips focus | Requests focus |
| Both off | Skips focus | Skips focus |

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/ff5cc3824ffb9619b46f43e7265602b95de88361/docs/wiki/images/walkthroughs/carfocus.png" alt="Require audio focus off and Audio focus in Android Auto on in LeadPipe." width="260">

*With these settings, LeadPipe requests audio focus only in the car.*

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
| **Subscriptions** on Experimental | [Play a group or a single upload](#listen-to-subscriptions) from your saved feed. |
| **Playlists** | Browse individual tracks. Pinned lists come first and other saved lists remain available. |
| **Search** | Browse YouTube Music song results while playback continues. A direct request to play a search starts the first matching song. |

If a playlist changed, reopen it. LeadPipe follows the selected track after a reorder and reports an error if it was removed.

While parked, use the phone to [filter automatic suggestions](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#keep-disclosed-ai-content-out-of-auto-enqueue) or [turn off SponsorBlock skipping for one channel](https://github.com/darvilp/LeadPipe/wiki/SponsorBlock#turn-off-skipping-for-one-channel). These settings also apply in the car. You can still play a song directly from search.

### Resume Music

With a saved Music queue and no other playback active, LeadPipe gives Android Auto the current track and queue while paused. If the car shows the playback screen, press **Play** to continue. If it opens the library instead, choose **Music → Resume Music**. This shortcut works even without pinned playlists.

Connecting alone leaves LeadPipe paused. The car or Android Auto can send a Play command automatically. **Resume playing** in LeadPipe handles interruptions such as calls. Disconnect before resuming **Video** on the phone.

### Shuffle on the compact card

While parked, open **LeadPipe → Settings → Advanced** on your phone and turn on **Prioritize Shuffle in Android Auto**. This switch starts off.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/574c6c0310a47e168e03faa2f8fb5b146fecc5f2/docs/wiki/images/queue-and-playlists/shuffle.png" alt="Advanced settings on the phone with Prioritize Shuffle in Android Auto" width="265">

This asks the car to show **Shuffle** in place of **Previous**. Look for **Previous** in the extra controls. If you use **Rewind/fast-forward instead of previous/next**, those buttons take priority and the Shuffle preference stays hidden. The car decides which buttons fit on each card.

## All Music

With at least two playable pins, choose **Music → All Music** to play them in saved order. [All Music](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#all-music) loads more tracks as you listen and skips repeats across the pins. This works with **Auto-enqueue music** off. Individual playlists remain available below it.

## Artist radio

After you [follow an artist](https://github.com/darvilp/LeadPipe/wiki/My-Artists) on the phone, **Music** also appears without a saved queue or playlist pins.

- Choose **Music → All Artists** to hear one random song per available artist each round.
- For a smaller selection, open **Music → My Artists** on the phone, open a group’s menu and choose **Pin to Android Auto**. Add members if the group is empty. Select the group under **Music** in the car to start radio.
- **Unpin from Android Auto** removes the shortcut and keeps the group. Artist groups and follows don’t count toward the two playlists needed for **All Music**.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/ff5cc3824ffb9619b46f43e7265602b95de88361/docs/wiki/images/walkthroughs/group-menu.png" alt="Weekend group menu with Pin to Android Auto." width="228"> <img src="https://raw.githubusercontent.com/darvilp/LeadPipe/f58f00dac2f929289494e26fcc131ccf0eef83a6/docs/wiki/images/controls/artist-pin.png" alt="A music note appears beside the pinned Weekend group." width="250">

*On the phone, use the menu on the **Weekend** row. The note at the left confirms the pin.*
