**Experimental.** Sync is manual and off by default. Use **Settings → Backup → Export database** on each device before starting. See [backup and upgrade guidance](https://github.com/darvilp/LeadPipe/wiki/Backup-and-Restore#before-updating-or-changing-apps) before updating an older installation.

## What gets shared

LeadPipe shares the YouTube, BiliBili and NicoNico channels you subscribe to locally. Each device keeps its own playlists, queues, history, My Artists, feed groups, [refresh and notification choices](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups#choose-which-channels-refresh) and plugin subscriptions.

For example, if you send your phone’s subscriptions to your tablet, the tablet shows both lists. If you unsubscribe on the phone, the next successful transfer from that phone removes the channel from the tablet only if no other device supplies it and you haven’t kept it locally.

A device only sends its own subscriptions. To keep a received channel independently and include it in that device’s outgoing list, open the channel and choose **Keep on this device**.

## Enable sync

Use LeadPipe on both devices. For a one-time move from another app, [import your subscriptions or backup](https://github.com/darvilp/LeadPipe/wiki/Backup-and-Restore#move-from-pipepipe-or-newpipe-to-leadpipe).

On each device, open **Settings → Backup**. Scroll to **Subscriptions**, open **Experimental subscription sync** and choose **Enable subscription sync**.

Choose a local network for a direct transfer or a private shared folder for devices that are online at different times.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/ff5cc3824ffb9619b46f43e7265602b95de88361/docs/wiki/images/walkthroughs/sync-row.png" alt="Experimental subscription sync in the Subscriptions section of Backup" width="235"> <img src="https://raw.githubusercontent.com/darvilp/LeadPipe/ff5cc3824ffb9619b46f43e7265602b95de88361/docs/wiki/images/walkthroughs/sync-off.png" alt="Enable subscription sync at the top of the next screen" width="235">

*On the second screen the title still says Backup. Choose **Enable subscription sync** to reveal the network and folder options.*

<details>
<summary>Watch · Find subscription sync (9 seconds)</summary>

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/ff5cc3824ffb9619b46f43e7265602b95de88361/docs/wiki/images/walkthroughs/find-sync.gif" alt="Open Backup and scroll to Experimental subscription sync to find the enable button." width="274">

</details>

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/f58f00dac2f929289494e26fcc131ccf0eef83a6/docs/wiki/images/controls/sync-ready.png" alt="After enabling sync, Start local network sync is under Local network. Choose shared folder is farther down." width="267">

*Choose one method. **Allow incoming pairing** becomes available after you start local network sync. Folder sync works independently.*

## Pair two devices on a local network

1. Connect both devices to the same trusted network. Open the sync screen and tap **Start local network sync** on both. Keep both screens open.
2. On one device, tap **Allow incoming pairing**. On the other, select the first device under **Nearby devices** and tap **Pair device** within two minutes.
3. Compare the codes. Tap **Codes match** on both devices only if the codes are identical.
4. Select the nearby device again, choose how to share, then tap **Sync now**.

Under **Paired devices**, you can also change these preferences while the other device is offline. Both devices must allow each direction. Your own channels stay on your device.

| On this device | What happens when you sync |
| --- | --- |
| **Combine both lists** | Exchange subscriptions in both directions. This is the default for new pairs. |
| **Send only** | Share your own subscriptions without importing any. |
| **Receive only** | Import the other device’s subscriptions without sending yours. |
| **Pause sharing** | Choose **Save** to stop exchanging subscriptions with this device. The pairing and existing subscriptions stay in place. |

For example, choose **Send only** on your phone and **Receive only** on the TV to add your phone’s channels to the TV while keeping TV-only channels private. On the TV, **Pair phone → Experimental subscription sync** opens these settings. Pairing a playback remote alone does not share subscriptions.

Tap **Stop local network sync** or leave the screen to stop discovery and incoming connections. Next time, start local network sync on both devices and select the paired device again.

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
| **Forget pairing** | Removes that network pairing. Existing subscriptions stay in place. |
| **Remove synced subscriptions** | Shows how many channels would be removed. Confirm to pause sync and remove channels supplied only by other devices. |

Keep any channels you want before removing synced subscriptions. Removal leaves other devices and existing shared files alone. Syncing again can bring those channels back.
