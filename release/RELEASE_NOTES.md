# LeadPipe 5.7.0.74

**Back up before upgrading from 5.6.2.70 or earlier.** Use **Settings → Backup → Export database**. Opening LeadPipe upgrades the database to Room 906 even if sync is off. Earlier database versions cannot read the upgraded data. Builds from 5.6.2.71 through 5.7.0.73 already use Room 906.

## Playback and audio

- If playback stops after a network error, pressing **Play** retries the current item at the saved position. This works from the app, phone media controls and Android Auto. Temporary failures have a chance to recover before an alert appears.

- **Settings → Advanced → Player** has independent YouTube Stable volume switches for Music and Video. Both start off. Changes take effect when a new source loads. Downloads have a separate choice when an alternate track is available.
- Pressing Home and returning keeps the current source open when possible. Combined video and audio files can continue using video data. Explicit background playback still prefers audio.
- Android 8 and later manage ducking. The Android Auto focus switch remains independent of phone audio focus.
- The Description and SponsorBlock tabs recover after navigation. Holding More keeps fullscreen controls visible.

## Feeds, downloads and accounts

- Full channel fetching stays the default. You can opt into faster RSS fetching in **Settings → Advanced**. Existing choices, channel tab filters, group rules and exceptions are preserved.
- Supported downloads can include the title, uploader and artwork. To add SponsorBlock chapters to YouTube MP4 and WebM videos, turn on **Settings → SponsorBlock → Add chapters to downloads**. It starts off.
- The former BiliBili SponsorBlock server has retired. Enter a compatible HTTPS server to use this feature on BiliBili. YouTube keeps its own server setting.
- Includes YouTube sign-in updates, clearer error messages and retry handling, and plugin API 1.3 support for token sign-in and single or multiple selections.
- Older plugins keep their service IDs and access to saved subscriptions, playlists and history. The extractor restores APIs used by 1.x plugins.
- YouTube session checks ignore stale results and consent redirects. Changing the BiliBili SponsorBlock server updates the tab when you return to the video.

## Music search and queue controls

- YouTube Music results use higher-resolution artwork and show play counts when available. Android Auto also receives song play counts where supported by the car display.
- Tap the item count on an open playlist to choose the Video or Music queue, including on direct playlist links. The TV or note shows the current choice. This leaves your saved pins unchanged and lasts until you leave the playlist.
- Choose **Enqueue next** in the main player’s video dialog to put a video immediately after the current item without interrupting playback.

## Experimental subscription sync

Choose **Settings → Backup → Subscriptions → Experimental subscription sync**. Enable sync on each device. YouTube, BiliBili and NicoNico subscriptions are supported. Playlists, My Artists, feed groups, alert preferences and plugin channels stay on each device.

- **Local network** · Tap **Start local network sync** on both devices. Allow incoming pairing on one and select it under **Nearby devices** on the other. Compare the codes before confirming. Select the device again, choose send or receive directions and tap **Sync now**. Leaving the screen stops discovery and the listener.
- If you paired devices in an earlier experimental build, forget those pairings on both devices and compare the new codes before pairing again.
- **Shared folder** · Choose the same private folder on each device, then tap **Sync shared folder now** on each in turn. Sync the first device again to pick up changes from the second. Files are unencrypted. Anyone with write access can change synced lists.
- Use **Keep on this device** to retain a channel independently of the device that shared it. **Pause subscription sync** keeps everything. **Remove synced subscriptions** pauses sync and removes channels kept only by other devices from this device.

## Feed notifications

- If a channel returns a shorter list and later restores the missing videos, those videos no longer trigger repeat alerts. The badge still counts new videos.
- The first successful refresh after upgrading or enabling alerts quietly records the current uploads. New uploads appear in the feed during this refresh, but alerts start on subsequent refreshes.
- If a feed refresh fails only because Android cannot resolve server names, tap **Retry** to refresh the same feed. Cached items stay available.

## My Artists

Open **Music → Artists**, select an artist and tap **Follow artist**. Find your library under **Music → My Artists**. To bring in existing Topic subscriptions, choose **Import Topic subscriptions** and select the artists you want. Your regular subscriptions and feed groups stay unchanged.

Create an artist group for a drive or use **Select artists** for a temporary mix. Each artist can belong to multiple groups. Use the group menu to edit members and each artist’s menu to change the order.

## Play and enqueue

- **Page order** follows the artist page and expands releases where they appear.
- **Shuffle songs** mixes individual tracks. **Album order** and **Shuffle albums** keep each album’s tracks together.
- **Artist radio** picks one random song per available artist each round. It stays within the selected artists and skips repeated track IDs.
- Tap **Enqueue** to append or hold it to play next. Choose 10 or 25 songs, one or three albums, or everything.

Music starts from the first playable batch. More tracks load as you listen. Switching queues or restarting LeadPipe preserves your place and remaining selections.

Switching queues no longer shares pending media sources between players. This fixes a playback startup error when the old player is still closing.

## Android Auto

Choose **Music → All Artists** to start Artist radio. To make a group available in the car, open its menu on the phone and choose **Pin to Android Auto**. **All Music** continues to use your pinned playlists.

Based on PipePipe v5.7.0. Includes Buffer ahead and uses the existing LeadPipe signing certificate. Notification history keeps stream URLs for 13 weeks and removes them when you unsubscribe.
