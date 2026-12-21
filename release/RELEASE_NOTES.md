# LeadPipe 5.7.1.80

**Before updating**, use **Settings → Backup → Export database**. Keep the ZIP if you might go back. This release uses Room 907, the same database version as the .79 test build. Builds before .79 cannot open the upgraded database.

## Restore backups from NewPipe and PipePipe

LeadPipe checks a copy of your backup before replacing your library. This fixes imports from older NewPipe versions and preserves the order of bookmarked playlists from newer versions.

Use **Settings → Backup → Import settings** to copy preferences from a backup ZIP or settings JSON file. To add channels to your current library, choose **Import subscriptions** and select a subscriptions JSON file. [Compare import options](https://github.com/darvilp/LeadPipe/wiki/Backup-and-Restore).

## Choose which subscriptions refresh

You can now skip channels during a feed refresh without unsubscribing ([#13](https://github.com/darvilp/LeadPipe/issues/13)). Tap the refresh icon beside a channel to pause or resume it. Open **Subscriptions → Manage** to change a group or search results together. Switch between **Refresh** and **Notifications**, then tap **Save** to apply both sets of changes.

A pause applies across feeds on this device. Your subscription, cached videos and notification choice stay in place. When you resume, the first complete refresh is silent so older uploads won’t trigger a burst of alerts. [See the channel controls](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups#choose-which-channels-refresh).

## Smoother fullscreen playback

Fixed a cause of lag when entering or leaving fullscreen and when adjusting volume or brightness. Hidden comments could keep loading more pages while you watched. LeadPipe now takes the details tabs out of the fullscreen layout and brings them back when you exit.

## Subscription feeds

LeadPipe continues to fetch full channel pages by default. If you opted into faster RSS feeds, your choice stays in place. If recent uploads are missing, turn off **Settings → Advanced → Fetch from dedicated feed when available** and refresh the feed.

Based on PipePipe v5.7.1. Buffer ahead stays enabled.
