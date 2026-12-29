**Want to watch on the TV and control it from the couch?** [Pair once](#pair-two-devices-on-a-local-network) and [move a queue](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#move-a-queue-between-a-phone-and-an-android-tv). You can leave subscription and settings sync off.

These steps are for **[Experimental 5.7.1.89](https://github.com/darvilp/LeadPipe/releases/tag/leadpipe/v5.7.1.89)** on both devices. [Back up each library](https://github.com/darvilp/LeadPipe/wiki/Backup-and-Restore#before-updating-or-changing-apps) before updating or combining lists. If you’re on Stable 5.7.1.82, [manual subscription sync](#sync-on-stable-57182) is still available.

## Pair two devices on a local network

1. Connect the phone and TV to the same trusted network. Open LeadPipe on both. On the TV, choose **Pair phone** on the home screen. You can also open **Settings → Paired devices** on either device.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/2dedfff2a193dbcb13ef1a77750589be32955adc/docs/wiki/images/phone-and-tv/phone-settings.png" alt="Paired devices in phone Settings" width="213"> <img src="https://raw.githubusercontent.com/darvilp/LeadPipe/2dedfff2a193dbcb13ef1a77750589be32955adc/docs/wiki/images/phone-and-tv/tv-settings.png" alt="Paired devices in TV Settings" width="463">

2. Choose **Pair device** on the phone. If you came through Settings on the TV, choose **Pair device** there too. Select the other device under **Nearby devices** on just one screen. If the two-minute window ends, start again.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/2dedfff2a193dbcb13ef1a77750589be32955adc/docs/wiki/images/phone-and-tv/pair-phone.png" alt="Pair device on the phone" width="213"> <img src="https://raw.githubusercontent.com/darvilp/LeadPipe/2dedfff2a193dbcb13ef1a77750589be32955adc/docs/wiki/images/phone-and-tv/pair-tv.png" alt="TV waiting for another device to pair" width="463">

3. Compare the full codes. Choose **Codes match** on both screens only if they agree. On the TV, check **Allow this device to control playback and move queues** to use the phone as a remote. The phone can keep incoming control off.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/2dedfff2a193dbcb13ef1a77750589be32955adc/docs/wiki/images/phone-and-tv/confirm-phone.png" alt="Phone displaying the pairing code with incoming control off" width="213"> <img src="https://raw.githubusercontent.com/darvilp/LeadPipe/2dedfff2a193dbcb13ef1a77750589be32955adc/docs/wiki/images/phone-and-tv/confirm-tv.png" alt="TV showing the same code with control allowed" width="463">

4. Check **Saved devices** on both screens. Pairing saves the connection. Your queues, subscriptions and preferences stay where they are until you choose to share them.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/2dedfff2a193dbcb13ef1a77750589be32955adc/docs/wiki/images/phone-and-tv/saved-phone.png" alt="The TV saved on the phone" width="213"> <img src="https://raw.githubusercontent.com/darvilp/LeadPipe/2dedfff2a193dbcb13ef1a77750589be32955adc/docs/wiki/images/phone-and-tv/saved-tv.png" alt="The phone saved on the TV with remote control allowed" width="463">

<details>
<summary>Watch · Pair a phone and TV (14 seconds)</summary>

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/2dedfff2a193dbcb13ef1a77750589be32955adc/docs/wiki/images/phone-and-tv/pairing.gif" alt="Pair a phone and TV with the phone on the left and Android TV on the right" width="780">

</details>

**Can’t find the TV?** Keep both pairing screens open. Guest Wi-Fi may prevent devices from seeing each other. Try the same home network and restart pairing. If the codes differ, cancel both prompts.

## Manage a saved device

Open **Settings → Paired devices** and select a device under **Saved devices**. You can change its permissions even when it’s offline.

To use your phone as a remote, turn on **Receive remote control** on the TV and allow the phone to control it. You can leave incoming control blocked on the phone and still bring the TV’s queue back. **Block remote control and queue transfers** disconnects just that remote. Turning off **Receive remote control** disconnects all remotes.

Choose [Settings sync](https://github.com/darvilp/LeadPipe/wiki/Settings-Sync) to copy or mirror selected preferences, or to share changes both ways. Pairing alone leaves settings independent.

A device paired for subscription sync in an earlier version keeps its sharing settings. To use it as a remote, open its entry under **Saved devices** on the receiving device and allow remote control. If you only used a four-digit playback PIN before, pair once with this version on both devices.

## What gets shared

LeadPipe shares the YouTube, BiliBili and NicoNico channels you subscribe to locally. Each device keeps its own playlists, queues, history, My Artists, feed groups, [refresh and notification choices](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups#choose-which-channels-refresh) and plugin subscriptions.

For example, you can follow your phone’s channels on the TV, keep one TV-only channel, and use a different blocklist. Choose the relationship for subscriptions separately from [settings sync](https://github.com/darvilp/LeadPipe/wiki/Settings-Sync).

## Enable sync

Open **Settings → Paired devices** on each device and choose **Enable subscription sync**. Under **Saved devices**, select the other device, then **Subscriptions**. You can also reach Paired devices from **Settings → Backup → Experimental subscription sync**.

## Choose how subscriptions sync

Open **Relationship** on both devices. You can reverse the phone and TV choices.

| Goal | Phone | TV |
| --- | --- | --- |
| Transfer subscriptions once and keep a local copy | Send a copy once | Receive a copy once |
| Have the TV follow the phone | Mirror my subscriptions | Follow paired device |
| See both lists but keep separate subscriptions | Combine both lists | Combine both lists |
| Subscribe and unsubscribe together | Shared library | Shared library |
| Stop sharing this pair’s subscriptions | Independent | Independent |

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/2dedfff2a193dbcb13ef1a77750589be32955adc/docs/wiki/images/phone-and-tv/subscription-phone.png" alt="Relationship choices on the phone" width="213"> <img src="https://raw.githubusercontent.com/darvilp/LeadPipe/2dedfff2a193dbcb13ef1a77750589be32955adc/docs/wiki/images/phone-and-tv/subscription-tv.png" alt="Matching subscription options on Android TV" width="463">

**What happens if you unsubscribe?** Suppose you both subscribe to the same channel. With **Combine both lists**, removing your phone’s copy leaves the TV’s subscription in place. The channel can still appear on the phone because the TV supplies it. With **Shared library**, you start with the two lists combined and unsubscribing on either device removes the channel from both after sync.

**Want the TV to match the phone exactly?** Choose **Follow paired device** on the TV and turn off **Allow local overrides**. After review, only the phone’s supported channels appear for those services. Local subscriptions are saved and hidden. With overrides on, you can keep TV-only channels and hide individual incoming channels on the TV.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/2dedfff2a193dbcb13ef1a77750589be32955adc/docs/wiki/images/phone-and-tv/mirror-review.png" alt="TV reviewing channels added, no longer shown and kept when following the phone" width="594">

## Review the first transfer

1. Leave **Subscription sync** open on both devices. Choose **Sync now** on either one.
2. Open **Review subscriptions** on each receiving device. Check the numbers added, no longer shown and kept. Choose **Accept list** to apply. With a shared library, review on both screens.
3. For an ongoing relationship, turn on **Sync when connected** on both devices if you want changes to travel automatically while both apps are open. Otherwise use **Sync now** again.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/2dedfff2a193dbcb13ef1a77750589be32955adc/docs/wiki/images/phone-and-tv/shared-phone.png" alt="Shared library ready for review on the phone" width="213"> <img src="https://raw.githubusercontent.com/darvilp/LeadPipe/2dedfff2a193dbcb13ef1a77750589be32955adc/docs/wiki/images/phone-and-tv/shared-tv.png" alt="Review subscriptions and Sync when connected on TV" width="463">

<details>
<summary>Watch · Set up a shared subscription library (11 seconds)</summary>

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/2dedfff2a193dbcb13ef1a77750589be32955adc/docs/wiki/images/phone-and-tv/subscriptions.gif" alt="Set up a shared subscription library with the phone on the left and Android TV on the right" width="780">

</details>

Changing the relationship discards any pending preview and resets shared removal history. Check the next preview before accepting it.

## Sync on Stable 5.7.1.82

Open **Settings → Backup → Experimental subscription sync** on both devices and choose **Enable subscription sync**.

1. Choose **Start local network sync** on both devices and keep both screens open.
2. On one, choose **Allow incoming pairing**. On the other, select its name under **Nearby devices** and tap **Pair device** within two minutes.
3. Compare the codes and choose **Codes match** on both screens if they agree.
4. Select the nearby device again. Choose **Send my subscriptions** or **Receive this device’s subscriptions**, or both. Tap **Sync now**. Use **Keep on this device** to keep a received channel independently.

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
| **Forget pairing** | Revokes that device’s remote, queue transfer and sync access here. Existing subscriptions and queues stay in place. Forget on both devices before pairing again. |
| **Remove synced subscriptions** | Shows how many channels would be removed. Confirm to pause sync and remove channels supplied only by other devices. |

Keep any channels you want before removing synced subscriptions. Removal leaves other devices and existing shared files alone. Syncing again can bring those channels back.
