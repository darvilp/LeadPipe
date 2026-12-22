# LeadPipe 5.7.1.80

**Installing for the first time?** Open **Assets** below and choose the file ending in `-arm64-v8a.apk` for most recent Android phones. [Installation help](https://github.com/darvilp/LeadPipe/wiki/Getting-Started#install-leadpipe).

**Updating from .78 or earlier?** Save a backup with **Settings → Backup → Export database** before installing. Older versions can’t open your upgraded library. Keep the ZIP if you might go back.

## Choose which subscriptions refresh

Tap the refresh icon beside a channel in **Subscriptions** to pause it without unsubscribing ([#13](https://github.com/darvilp/LeadPipe/issues/13)). Your saved videos and notification choices stay in place. The first refresh after you resume is silent.

To pause a group or change several notification bells at once, open **Subscriptions → Manage**, choose **Refresh** or **Notifications**, filter the list and tap **Save**. [Watch the channel and group demos](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups#choose-which-channels-refresh).

## Bring your library over from NewPipe or PipePipe

LeadPipe checks a copy of your backup before replacing your library. This fixes imports from older NewPipe versions and preserves bookmarked playlist order from newer versions.

You can also bring over just your channels or settings. [Choose the right import and see both confirmation screens](https://github.com/darvilp/LeadPipe/wiki/Backup-and-Restore#move-from-pipepipe-or-newpipe-to-leadpipe).

## Smoother fullscreen playback

Rotating the phone, switching fullscreen and adjusting volume or brightness should feel smoother. Hidden comments no longer load more pages while you watch in fullscreen.

## Missing uploads in your feed?

LeadPipe uses full channel pages by default and keeps your existing feed preference. If recent uploads are missing, turn off **Settings → Advanced → Fetch from dedicated feed when available** and refresh your feed.
