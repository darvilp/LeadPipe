# LeadPipe 5.7.1.80

## Restore backups from NewPipe and PipePipe

LeadPipe checks a copy of your backup before replacing your library. This fixes imports from older NewPipe versions and preserves the order of bookmarked playlists from newer versions.

Use **Settings → Backup → Import settings** to read just the settings from a backup ZIP or settings JSON file. Choosing a subscription export here leaves your settings untouched.

## Choose which subscriptions refresh

You can now skip channels during a feed refresh without unsubscribing ([#13](https://github.com/darvilp/LeadPipe/issues/13)). Tap the refresh icon beside a channel to pause or resume it. Open **Subscriptions → Manage** to change a group or search results together. Switch between **Refresh** and **Notifications**, then tap **Save** to apply both sets of changes.

A pause applies across feeds on this device. Your subscription, cached videos and notification choice stay in place. When you resume, the first complete refresh is silent so older uploads won’t trigger a burst of alerts.

## Smoother fullscreen playback

Fixed a cause of lag when entering or leaving fullscreen and when adjusting volume or brightness. Hidden comments could keep loading more pages while you watched. LeadPipe now takes the details tabs out of the fullscreen layout and brings them back when you exit.

## Subscription feeds

LeadPipe continues to fetch full channel pages by default. If you opted into faster RSS feeds, your choice stays in place. If recent uploads are missing, turn off **Settings → Advanced → Fetch from dedicated feed when available** and refresh the feed.

Based on PipePipe v5.7.1. Buffer ahead stays enabled. **Before updating, use Settings → Backup → Export database.** This build uses Room 907, the same database version as 5.7.1.79. Builds before .79 cannot open the upgraded database.
