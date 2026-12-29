# LeadPipe 5.7.1.89

## Listen to subscriptions in Android Auto

Open **Subscriptions** for **What’s New**, **Channel groups** or **Channels**. These lists use the feed already on your phone. Refresh it there before you drive.

Pick one video to play it now and keep your Music queue. In a group, **Play all** starts a new Music queue and **Enqueue all** adds the displayed items to your current one. The count shows how many will be added, up to 30. Your Video queue stays separate.

Use **Playback speed** in the car player’s actions to cycle from 1× to 2× in quarter steps.

## Tune each feed

In **What’s New** or a channel group, open **Sort and limit**. Choose the order and how many items to show per channel. Each feed remembers its own choices. Changing the view leaves refresh and notifications alone.

## Performance

Playback can start while SponsorBlock looks up segments. Seek previews load as you scrub. Feed refreshes skip unchanged database writes, and playlist rows load progress in batches. Downloads and live chat also use less memory during long sessions.

## Updating

This build uses the same library format as 5.7.1.85 through 5.7.1.88. If you’re updating from 5.7.1.84 or earlier, save a backup first with **Settings → Backup → Export database**. Those versions can’t open the upgraded library.

Choose **Settings → Updates → Release channel → Experimental** on each phone or TV. For a manual install, most recent phones use **arm64-v8a**. Many Android TVs use **armeabi-v7a**.

<!-- leadpipe-room: 910 -->
