# LeadPipe 5.6.2.70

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

Based on PipePipe v5.6.2. Includes Buffer ahead and uses the existing LeadPipe signing certificate. Room schema 905 adds notification history. It keeps stream URLs for 13 weeks and removes them when you unsubscribe.
