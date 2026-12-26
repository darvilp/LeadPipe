**Pairing a phone and TV?** [Start with pairing](#pair-two-devices-on-a-local-network). You can [move your queue](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#move-a-queue-between-a-phone-and-an-android-tv) and use your phone as a remote without sharing any subscriptions.

**Subscription sync is experimental.** Sync is manual and off by default. Use **Settings → Backup → Export database** on each device before starting. See [backup and upgrade guidance](https://github.com/darvilp/LeadPipe/wiki/Backup-and-Restore#before-updating-or-changing-apps) before updating an older installation.

## What gets shared

LeadPipe shares the YouTube, BiliBili and NicoNico channels you subscribe to locally. Each device keeps its own playlists, queues, history, My Artists, feed groups, [refresh and notification choices](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups#choose-which-channels-refresh) and plugin subscriptions.

For example, if you send your phone’s subscriptions to your tablet, the tablet shows both lists. If you unsubscribe on the phone, the next successful transfer from that phone removes the channel from the tablet only if no other device supplies it and you haven’t kept it locally.

A device only sends its own subscriptions. To keep a received channel independently and include it in that device’s outgoing list, open the channel and choose **Keep on this device**.

## Enable sync

Use LeadPipe on both devices. For a one-time move from another app, [import your subscriptions or backup](https://github.com/darvilp/LeadPipe/wiki/Backup-and-Restore#move-from-pipepipe-or-newpipe-to-leadpipe).

Open **Settings → Paired devices** on each device. You can also get there from **Settings → Backup → Experimental subscription sync**.

Choose **Enable subscription sync** to use a local network or a private shared folder. Playback and queue transfers work with subscription sync turned off.

## Pair two devices on a local network

1. Connect both devices to the same trusted network. Open **Settings → Paired devices → Pair device** on both. On Android TV, **Pair phone** on the home screen opens pairing directly.
2. Select the other device under **Nearby devices** on one screen. If the two-minute window closes, start pairing again.
3. Compare the codes on both screens. On the TV, leave **Allow this device to control playback and move queues** checked to use your phone as a remote. The phone can keep its own incoming controls off.
4. Choose **Codes match** on both screens only if the codes agree. Each device saves the other device’s identity. No subscriptions move during pairing.

A device paired for subscription sync in an earlier version keeps its sharing settings. To use it as a remote, open its entry under **Saved devices** on the receiving device and allow remote control. If you only used a four-digit playback PIN before, pair once with this version on both devices.

## Manage a saved device

Open **Settings → Paired devices** and select a device under **Saved devices**. You can change its permissions even when it’s offline.

To use your phone as a remote, turn on **Receive remote control** on the TV and allow the phone to control it. You can leave incoming control blocked on the phone and still bring the TV’s queue back. **Block remote control and queue transfers** disconnects just that remote. Turning off **Receive remote control** disconnects all remotes.

Choose [Settings sync](https://github.com/darvilp/LeadPipe/wiki/Settings-Sync) to copy or mirror selected preferences, or to share changes both ways. Pairing alone leaves settings independent.

Choose **Subscriptions** on each device to set a sharing direction. Both devices must allow each direction.

| On this device | What happens when you sync |
| --- | --- |
| **Sharing paused** | New pairs start here. The pairing and existing subscriptions stay in place. |
| **Combine both lists** | Exchange subscriptions in both directions. |
| **Send only** | Share your own subscriptions without importing any. |
| **Receive only** | Import the other device’s subscriptions without sending yours. |

For example, choose **Send only** on your phone and **Receive only** on the TV to add your phone’s channels to the TV while keeping TV-only channels private.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/ece6819c77dc0812a1b3eca8b8f82a503ce756d2/docs/wiki/images/controls/paired-phone.png" alt="The phone sends subscriptions to the TV and offers to allow incoming remote control." width="210"> <img src="https://raw.githubusercontent.com/darvilp/LeadPipe/ece6819c77dc0812a1b3eca8b8f82a503ce756d2/docs/wiki/images/controls/paired-tv.png" alt="The TV receives subscriptions from the phone and offers to block its remote control and queue transfers." width="405">

Choose **Start local network sync** on both devices. Keep both screens open. On either device, select the other under **Saved devices** and choose **Sync now**. Tap **Stop local network sync** or leave the screen to stop subscription discovery and incoming sync requests.

## Use a shared folder

**The files are unencrypted.** Anyone who can read the folder can see your subscription lists. Anyone who can write there can change them. Use a private folder that your storage provider actually synchronizes between devices. Two local folders with the same name won’t exchange files. Local network pairing and direction settings don’t apply to folder sync.

1. On both devices, tap **Choose shared folder** and grant read and write access to the same folder using Android’s folder picker.
2. Tap **Sync shared folder now** on your phone. Wait for the files to reach the tablet through your storage provider.
3. Run **Sync shared folder now** on the tablet. Once its changes reach the phone, run it on the phone again to complete the exchange.

The result counts updated **device lists**. One list can contain many channels. Check the separate counts for unsupported subscriptions and unreadable files if a channel is missing.

## Stop sharing or remove received channels

| Action | What happens on this device |
| --- | --- |
| **Pause subscription sync** | Stops sync and keeps all subscriptions, pairings and folder settings. |
| **Forget pairing** | Disconnects that remote and removes its local access for both features. Existing subscriptions and queues stay in place. Forget on both devices before pairing again. |
| **Remove synced subscriptions** | Shows how many channels would be removed. Confirm to pause sync and remove channels supplied only by other devices. |

Keep any channels you want before removing synced subscriptions. Removal leaves other devices and existing shared files alone. Syncing again can bring those channels back.
