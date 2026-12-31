[Create a group](#set-up-a-group-feed) to choose which uploads appear together. **Manage** changes which channels refresh and send alerts across all your feeds. **Configure content** changes the types of uploads shown in one group.

[Sort each feed and limit items per channel](#sort-and-limit-a-feed). The same choices carry over to [Android Auto](https://github.com/darvilp/LeadPipe/wiki/Android-Auto#listen-to-subscriptions).

## Choose which channels refresh

The icon **beside a channel** pauses or resumes that channel. The refresh icon **at the top of a feed** checks for new uploads. Pausing a channel keeps its subscription, page and cached items.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/f58f00dac2f929289494e26fcc131ccf0eef83a6/docs/wiki/images/controls/subscriptions.png" alt="Subscriptions with the sort button in the top toolbar, Manage above the channels and a refresh button beside each channel." width="291">

**One channel** — Open **Subscriptions** and tap the refresh icon beside the channel. A crossed-out icon means refresh is paused. Tap it again to resume. This change takes effect immediately, and **Undo** reverses it. A refresh already in progress can finish.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/f58f00dac2f929289494e26fcc131ccf0eef83a6/docs/wiki/images/controls/paused.png" alt="A crossed-out red arrow and Refresh paused appear for Aurora Sessions and Kitchen Radio." width="342">

*Aurora Sessions is paused. City Sketchbook still refreshes.*

<details>
<summary>Watch how to resume one channel (5 seconds)</summary>

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/d79e18620e76fc451e3a95c793c12eb4410ab8bf/docs/wiki/images/guides/resume-channel.gif" alt="Tap the crossed-out refresh icon beside City Sketchbook to change the count from seven to eight enabled channels" width="280">

</details>

**Several channels** — Open **Subscriptions → Manage → Refresh**.

1. Choose **All channels** or a group. Enter a search term to narrow the list further. Opening **Manage** from a group’s channel list selects that group for you.
2. Select individual channels, or tap **Pause all** or **Include all**. The number on the button counts every match, including channels off screen.
3. Tap **Save**. One save applies edits across both tabs and all groups. If you leave without saving, you can discard your changes.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/f58f00dac2f929289494e26fcc131ccf0eef83a6/docs/wiki/images/controls/scope.png" alt="Manage channels, Refresh tab. The Music group has three channels and Pause all 3 is available." width="285">

Pausing applies to the channel across all feeds on this device. For example, pausing all three channels in Music leaves five of eight enabled in All. LeadPipe skips those same three channels in any other groups they belong to. Use **Configure content** below if you only want to hide certain upload types in one group. New subscriptions start with refresh enabled.

<details>
<summary>Watch how to pause a group (12 seconds)</summary>

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/d79e18620e76fc451e3a95c793c12eb4410ab8bf/docs/wiki/images/guides/pause-group.gif" alt="Open Manage, select Music under Refresh, pause all three channels and save" width="280">

</details>

### Choose which channels send notifications

Open **Subscriptions → Manage → Notifications** or **Settings → Feed → Channels**. Set the bells for individual channels or use **Turn on all** or **Turn off all** for the filtered list. Tap **Save**. Use **Settings → Feed** to change the master switch, network or schedule.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/d79e18620e76fc451e3a95c793c12eb4410ab8bf/docs/wiki/images/guides/bells.png" alt="Manage on the Notifications tab with three channels selected and the master switch off" width="260">

*Three channels have bells enabled here. Tap **Settings** to turn on feed notifications for the app.*

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/f58f00dac2f929289494e26fcc131ccf0eef83a6/docs/wiki/images/controls/feed-alerts.png" alt="Feed settings with New streams notifications off and the frequency and network controls dimmed." width="254">

*If the schedule is dimmed, turn on **New streams notifications** here.*

Paused channels keep their bell setting. Bulk notification changes skip them. When you resume a channel, its first complete refresh is silent so older uploads won’t trigger a burst of alerts.

[Subscription sync](https://github.com/darvilp/LeadPipe/wiki/Subscription-Sync) leaves refresh and bell choices on each device. A [full LeadPipe database backup](https://github.com/darvilp/LeadPipe/wiki/Backup-and-Restore) includes both.

## Sort subscriptions

Open **Subscriptions** or a group’s channel list. Tap the sort icon or open **⋮ → Sort subscriptions**. The choice applies to both lists.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/f58f00dac2f929289494e26fcc131ccf0eef83a6/docs/wiki/images/controls/ic_sort.png" alt="Sort subscriptions icon" width="32"> Look for the three lines that get shorter from top to bottom, beside the magnifying glass in the toolbar.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/f58f00dac2f929289494e26fcc131ccf0eef83a6/docs/wiki/images/controls/sort-menu.png" alt="Sort subscriptions with Name (ascending), Most subscribers and Recently added." width="280">

| Order | How it works |
| --- | --- |
| **Name (ascending)** or **Name (descending)** | Lists channels A to Z or Z to A. |
| **Most subscribers** or **Fewest subscribers** | Uses saved subscriber counts, with unknown counts last. |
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

### Export one group

Open the group’s feed and choose **⋮ → Export channel group**. Save the JSON file to share those channels. Importing the file adds the subscriptions. Group membership, filters and alerts stay on the original device.

## Change or remove an exception

Press and hold the group card and reopen **Configure content**. Tap the exception to change which channels it applies to. Deselecting a channel restores its group default. Use the delete button next to the exception to restore the default for every channel on that rule. Tap **OK** on each screen to save.

## Choose how to fetch updates

LeadPipe checks full channel pages by default. This gives the feed more information to distinguish Videos, Shorts, Live and Tracks. To try faster updates, turn on **Settings → Advanced → Fetch from dedicated feed when available**. YouTube RSS can return fewer items and less detail. Switching back leaves your group rules and channel exceptions intact.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/f58f00dac2f929289494e26fcc131ccf0eef83a6/docs/wiki/images/controls/rss.png" alt="Fetch from dedicated feed when available is off in Advanced settings." width="320">

## Sort and limit a feed

Want one short upload from every channel? Open **What’s New** or tap a group under **Subscriptions**. Each feed remembers its own settings.

1. Tap **⋮ → Sort and limit**.
2. Choose **Shortest first**. Set **Items per channel** to **1**.
3. Tap **OK**. The feed updates using the items already on the phone.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/d1cfabcd66d7004ca6845646ee1f02515485e793/docs/wiki/images/feed-and-auto/feed-menu.png" alt="Road trip feed with Sort and limit in the overflow menu." width="262"> <img src="https://raw.githubusercontent.com/darvilp/LeadPipe/d1cfabcd66d7004ca6845646ee1f02515485e793/docs/wiki/images/feed-and-auto/feed-choice.png" alt="Sort and limit set to Shortest first and one item per channel." width="262">

**Order matters.** LeadPipe sorts the eligible uploads first, then takes up to the number you chose from each channel. Below, **Valley Sessions** has several uploads. Only **Golden Hour** remains because it’s the shortest. Choose **Newest first** with the same limit to see **Above the Clouds** instead.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/d1cfabcd66d7004ca6845646ee1f02515485e793/docs/wiki/images/feed-and-auto/feed-before.png" alt="Before the limit, the newest uploads in Road trip include multiple videos from Valley Sessions." width="262"> <img src="https://raw.githubusercontent.com/darvilp/LeadPipe/d1cfabcd66d7004ca6845646ee1f02515485e793/docs/wiki/images/feed-and-auto/feed-after.png" alt="After sorting, four channels each have one upload, starting with Golden Hour." width="262">

<details>
<summary>Watch · Show the shortest upload from each channel (16 seconds)</summary>

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/d1cfabcd66d7004ca6845646ee1f02515485e793/docs/wiki/images/feed-and-auto/sort-and-limit.gif" alt="Open Sort and limit in Road trip, select Shortest first and one item per channel, then see four uploads." width="306">

</details>

| To see… | Choose | Items per channel |
| --- | --- | --- |
| The latest upload from each channel | Newest first | 1 |
| Earlier uploads first | Oldest first | No limit |
| Two recent uploads together for each channel | Channel (A–Z) | 2 |
| Longer episodes for a trip | Longest first | 3 |

You can choose **1**, **2**, **3**, **5**, **10** or **No limit**. Both duration sorts put items with unknown lengths last. **Newest first** and **No limit** restore the default view.

Changing this view leaves channel membership, refresh and notifications alone. Group content rules and **Show watched items** still apply. The watched-items switch is shared across feeds. Sorting channels in **Subscriptions** changes the channel list separately.

[Listen to this group in Android Auto](https://github.com/darvilp/LeadPipe/wiki/Android-Auto#listen-to-subscriptions)

## Browse while the feed refreshes

Tap the refresh icon and keep scrolling or opening videos. When you open a feed during a refresh, LeadPipe can show its saved items while it loads new ones. The header shows refresh progress. If a refresh fails and the feed has saved items, those items stay visible.

## Where live streams appear

With **Newest first**, **What’s New** puts an ongoing broadcast among uploads using the time it started. For example, a stream that began on Monday appears below a Wednesday upload even if it’s still live on Thursday.

If the start time is missing, LeadPipe uses the first time it saw that broadcast. Refreshing the feed won’t send the same stream back to the top. To leave live streams out of a group entirely, [change the group default](#2-set-the-group-default).

## If an item is missing

- Look for a crossed-out refresh icon beside the channel in **Subscriptions**. Tap it to resume, then refresh the feed.
- Check that the channel belongs to the group and that the group default or the channel’s exception includes the item’s type.
- For full channel updates, check **Settings → Feed → Fetch channel tabs** and enable the tabs you need. This setting has no effect when a channel uses a fast feed.
- If Shorts or livestreams are missing or show up as regular videos, turn off **Settings → Advanced → Fetch from dedicated feed when available** and refresh the group. Fast feeds can omit items or leave out the details LeadPipe uses to classify them.
- Choose **⋮ → Sort and limit** and set **Items per channel** to **No limit** to see more from the same channel.
- Clear any feed search and turn on **Show watched items** if you are looking for something you already played.

## Feed alerts and retry

### Why didn’t I get an alert?

1. Check Android’s notification permission for LeadPipe. In LeadPipe, open **Settings → Feed** and turn on **New streams notifications**.
2. Check **Checking frequency** and **Required network connection**. For example, a Wi-Fi-only check waits until the phone is on Wi-Fi.
3. In **Subscriptions → Manage**, check that the channel is enabled under **Refresh** and its bell is on under **Notifications**. Tap **Save** after changes.
4. The first complete refresh after you turn on alerts or resume a channel is silent. Older uploads still appear in the feed. Later refreshes alert you to new uploads.

A video that briefly disappears and comes back usually won’t trigger a second alert. Unsubscribing clears that channel’s notification history.

### Refresh failed

If only a few channels fail to refresh, you can still read the updates that came through. If the whole refresh fails, check your connection and tap **Retry** to refresh the same feed. You can keep browsing saved items. Rotating the phone during fullscreen playback won’t bring back an old feed error.

[Subscription sync](https://github.com/darvilp/LeadPipe/wiki/Subscription-Sync) shares supported channel subscriptions. Set up groups, content filters, refresh choices and alerts separately on each device.
