**[Experimental 5.7.1.89](https://github.com/darvilp/LeadPipe/releases/tag/leadpipe/v5.7.1.89)** · [Watch the phone and TV demos](https://github.com/darvilp/LeadPipe/wiki/Quick-Demos#phone-and-android-tv)

Set up your TV from your phone, then keep a few TV preferences different. Settings sync is off until you set it up. You can use it with subscription sharing and remote control turned off.

## Set up a phone and TV

1. [Pair the devices](https://github.com/darvilp/LeadPipe/wiki/Subscription-Sync#pair-two-devices-on-a-local-network). On each one, open **Settings → Paired devices → Saved devices**, choose the other device, then choose **Settings sync**.
2. Open **Relationship** on each screen and choose a row from the table below.
3. Under **Settings to share**, open a category to choose individual settings. Only settings selected on **both** devices transfer.
4. Leave both screens open on the same network. Choose **Sync now** on either device.
5. On each receiving device, open **Review incoming settings**. Check the changes, especially list additions and removals, then choose **Apply settings**. Pause playback first.

| What you want | Phone | TV |
| --- | --- | --- |
| Set up the TV once | Send a copy once | Receive a copy once |
| Keep following the phone | Mirror my settings | Follow paired device |
| Let either device make changes | Share changes both ways | Share changes both ways |
| Keep everything separate | Independent | Independent |

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/261bf5c0a255ebb25f14ae1c92633c63bc18d001/docs/wiki/images/controls/settings-chooser-phone.png" alt="Settings relationships on the phone" width="215"> <img src="https://raw.githubusercontent.com/darvilp/LeadPipe/261bf5c0a255ebb25f14ae1c92633c63bc18d001/docs/wiki/images/controls/settings-chooser-tv.png" alt="Settings relationships on Android TV" width="460">

You can reverse the phone and TV choices. Copying and mirroring replace selected lists on the receiver. Leave a list unchecked to keep it, or use two-way sharing to combine lists.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/261bf5c0a255ebb25f14ae1c92633c63bc18d001/docs/wiki/images/controls/settings-linked-phone.png" alt="Phone configured to send its settings" width="215"> <img src="https://raw.githubusercontent.com/darvilp/LeadPipe/2dedfff2a193dbcb13ef1a77750589be32955adc/docs/wiki/images/phone-and-tv/settings-linked-tv.png" alt="TV following the phone with local overrides allowed" width="463">

**On the TV**, review changes before applying them.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/261bf5c0a255ebb25f14ae1c92633c63bc18d001/docs/wiki/images/controls/settings-preview.png" alt="TV review with setting changes and blocklist additions and removals" width="460">

<details>
<summary>Watch · Mirror settings and keep a TV preference (14 seconds)</summary>

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/2dedfff2a193dbcb13ef1a77750589be32955adc/docs/wiki/images/phone-and-tv/settings.gif" alt="Mirror settings and keep a TV preference with the phone on the left and Android TV on the right" width="780">

</details>

## Keep a TV setting different

Suppose your phone hides Shorts, but you want them on the TV. Start with the TV following the phone. Leave **Allow local overrides** on and change the Shorts filter on the TV as usual. The TV keeps your choice when the phone next sends settings. Other settings continue to follow the phone.

A link icon marks inherited preferences. To follow the phone again, open the TV’s **Settings sync → Local overrides** and choose **Use paired device setting** for that preference. It uses the last accepted phone value, even if the phone is offline. For a strict mirror, turn **Allow local overrides** off. The next sync replaces local changes to selected settings.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/261bf5c0a255ebb25f14ae1c92633c63bc18d001/docs/wiki/images/controls/settings-reset.png" alt="TV confirming that Filter short videos should use the paired device setting again" width="600">

## Choose what travels

Choose an [update channel](https://github.com/darvilp/LeadPipe/wiki/Getting-Started#update-without-losing-your-library) separately on each device. You can test early builds on the phone and leave the TV on Stable.

SponsorBlock rules and channel exceptions, content filters, video and comment blocklists, DeArrow, content region, audio and subtitle language preferences, search options and queue preferences are selected initially. **Playback behavior** is optional. It includes autoplay, video auto-queue, seek duration and Stable volume.

Audio focus, Android Auto controls, display layout, storage, download paths, accounts, network credentials and device permissions stay local. This transfer leaves history, playlists and active queues alone. You can [move a queue separately](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#move-a-queue-between-a-phone-and-an-android-tv).

## After the first transfer

- For automatic updates, enable **Sync when connected** on both devices. LeadPipe checks when they find each other with both apps open and waits for playback to pause before applying changes. Newly included settings require review first. Use **Sync now** for another transfer while connected.
- With two-way sharing, review on both devices. A changed preference takes precedence over a default on the first sync. If both edit the same preference between transfers, both use the same tie-breaker. Blocklists and SponsorBlock channel exceptions combine entry by entry. Removing a shared entry also removes it on the other device after sync.
- Choose **Independent** to stop sharing settings. Existing values stay on the device. The previous relationship’s pending changes, overrides and sync history are cleared. Forgetting the pairing also removes its settings access.
