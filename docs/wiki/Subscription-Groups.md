In LeadPipe, channel groups make separate feeds from your subscriptions. Use **Configure content** to choose which types a group shows. A channel exception lets one or more channels in the group use a different selection.

## Choose which channels refresh

Starting with 5.7.1.79, tap the refresh icon beside a subscription to pause or resume that channel immediately. **Undo** reverses the change. A crossed-out icon marks a paused channel. You can still open it directly and see cached items.

To change several channels together, open **Subscriptions → Manage → Refresh**. Pick a group or search for channels. If you start from a group’s channel list, **Manage** opens with that group selected. **Pause all** and **Include all** apply to every matching channel, including those off screen.

A group limits which channels you edit. If you pause Studio in Tech, LeadPipe also skips Studio in All and any other group it belongs to. Group content rules stay in place. New subscriptions start enabled. A refresh already running can finish.

Switch to **Notifications** to set the bells for the same channels. **Settings → Feed → Channels** opens this tab directly. Paused rows keep their bell choice and are skipped by bulk notification changes. On resuming, the first complete refresh is silent. Use **Settings → Feed** to change the master switch, network or schedule.

Tap **Save** to apply edits across both tabs and all groups. Closing the screen lets you discard unsaved changes. Subscription sync leaves these preferences on each device. A full database backup includes them.

## Sort subscriptions

Open **Subscriptions** or a group’s channel list. Tap the sort icon or open **⋮ → Sort subscriptions**. The choice applies to both lists.

| Order | How it works |
| --- | --- |
| **Name (ascending)** | Lists channels alphabetically. |
| **Most subscribers** | Uses saved subscriber counts, with unknown counts last. |
| **Recently added** | Shows the most recent additions to this installation first. Imported channels follow their import order. |

Sorting changes the channel list. To control which uploads appear in a feed, use **Configure content**.

## Set up a group feed

This walkthrough makes a **Tech** group that shows regular videos from all its channels and livestreams from **Studio Live**. The screenshots show LeadPipe 5.6.0.24 with sample subscriptions.

### 1. Create a group

Open **Subscriptions** and tap **New** under **Channel groups**. Name the group **Tech**. Tap **Select subscriptions**, pick the channels you want in its feed, and tap **OK**.

To start with a group you already have, press and hold its card.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/88af3d387fa3b0a424b81f59f55853faa2b2d954/docs/wiki/images/subscription-groups/01-channel-groups.png" alt="Subscriptions screen with the New card under Channel groups" width="400">

### 2. Set the group default

Tap **Configure content** in the group editor. Under **Default content**, leave **Videos** checked and turn off **Shorts** and **Live**. Every channel in the group follows this default unless it has an exception.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/88af3d387fa3b0a424b81f59f55853faa2b2d954/docs/wiki/images/subscription-groups/02-group-default.png" alt="Content rules screen with Videos checked and Shorts and Live unchecked" width="400">

### 3. Make an exception for one channel

Tap **Add channel exception**, choose **Videos, Live**, and tap **OK**. Select **Studio Live** on the next screen, then tap **OK** again.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/88af3d387fa3b0a424b81f59f55853faa2b2d954/docs/wiki/images/subscription-groups/03-exception-types.png" alt="Add channel exception dialog with Videos and Live selected together" width="400">
<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/88af3d387fa3b0a424b81f59f55853faa2b2d954/docs/wiki/images/subscription-groups/04-exception-channel.png" alt="Channel picker with Studio Live selected for the exception" width="400">

An exception sets the full list of types for that channel. Choose **Videos, Live** to keep its regular videos and add livestreams. Choosing **Live** alone shows only its livestreams. A channel can have different rules in another group.

### 4. Save and open the feed

Under **Channel exceptions**, check that the rule shows **Videos, Live** and one channel. Tap **OK**, then **Create** to save the new group. If you opened an existing group, tap **OK** in the group editor to save it.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/88af3d387fa3b0a424b81f59f55853faa2b2d954/docs/wiki/images/subscription-groups/05-saved-rules.png" alt="Content rules showing Videos as the default and Videos and Live for one channel" width="400">

Tap the **Tech** card to open the feed. In this example it shows regular videos from all three channels and the live Studio Q&A from **Studio Live**. Shorts and livestreams from the other channels are filtered out.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/88af3d387fa3b0a424b81f59f55853faa2b2d954/docs/wiki/images/subscription-groups/06-filtered-feed.png" alt="Tech feed showing a Studio Live livestream and regular videos from the group" width="400">

## Change or remove an exception

Press and hold the group card and reopen **Configure content**. Tap the exception to change which channels it applies to. Deselecting a channel restores its group default. Use the delete button next to the exception to restore the default for every channel on that rule. Tap **OK** on each screen to save.

## Choose how to fetch updates

LeadPipe checks full channel pages by default. This gives the feed more information to distinguish Videos, Shorts, Live and Tracks. To try faster updates, turn on **Settings → Advanced → Fetch from dedicated feed when available**. YouTube RSS can return fewer items and less detail. Switching back leaves your group rules and channel exceptions intact.

## Browse while the feed refreshes

Tap the refresh icon and keep scrolling or opening videos. When you open a feed during a refresh, LeadPipe can show its saved items while it loads new ones. The header shows refresh progress. If a refresh fails and the feed has saved items, those items stay visible.

## If an item is missing

- Check that the channel belongs to the group and that the group default or the channel’s exception includes the item’s type.
- For full channel updates, check **Settings → Feed → Fetch channel tabs** and enable the tabs you need. This setting has no effect when a channel uses a fast feed.
- If Shorts or livestreams are missing or show up as regular videos, turn off **Settings → Advanced → Fetch from dedicated feed when available** and refresh the group. Fast feeds can omit items or leave out the details LeadPipe uses to classify them.
- Clear any feed search and turn on **Show watched items** if you are looking for something you already played.

## Feed alerts and retry

When you first upgrade from 5.6.2.69 or earlier, or turn on alerts for a channel, the first complete refresh quietly records that channel’s current uploads. You can still see those uploads in the feed. If the refresh was incomplete, try again to finish this step.

Later refreshes count new uploads for alerts and badges. If a channel briefly returns fewer videos, the missing videos can reappear without generating another round of alerts. LeadPipe remembers video URLs for each channel for 13 weeks. Unsubscribing clears that channel’s notification history.

If all refresh errors are DNS failures, Android couldn’t look up the servers’ addresses. Check your connection and tap **Retry** to refresh the same feed. You can keep browsing saved items.

[Subscription sync](https://github.com/darvilp/LeadPipe/wiki/Subscription-Sync) shares supported channel subscriptions. Set up groups, content filters and alerts separately on each device.
