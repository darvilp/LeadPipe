> [!WARNING]
> **Keep full LeadPipe backups out of PipePipe.** PipePipe 5.7.1 can overwrite its library before it discovers that it cannot open a LeadPipe database. This includes scheduled backups. Older LeadPipe versions even named their backups `PipePipeData-…zip` or `PipePipeData-auto-…zip`. Renaming a ZIP does not convert it.

[Moving from LeadPipe to PipePipe?](#move-from-leadpipe-to-pipepipe) For an import **into LeadPipe**, open **Settings → Backup** and choose what to bring over.

| I want to… | Choose | File | What changes |
| --- | --- | --- | --- |
| Add channels | **Import subscriptions** | Subscriptions JSON | Adds channels to your current list. Existing playlists, history and settings stay in place. |
| Copy preferences | **Import settings** | Settings JSON or a full backup ZIP | Replaces settings. Your current library stays in place. |
| Restore a library | **Import database** | Full backup ZIP | Replaces subscriptions, groups, playlists and history. You choose whether to replace settings too. |

## Before updating or changing apps

1. In LeadPipe, choose **Export database** and save the ZIP somewhere you can still access if you uninstall the app. Keep this copy separate from later exports.
2. If you’re moving from NewPipe or PipePipe, export the database or subscriptions in that app. Keep the original export and open it in LeadPipe using the matching command above.
3. For a normal LeadPipe update, install the new APK over your current copy. You can skip the import steps.

[LeadPipe 5.7.1.80](https://github.com/darvilp/LeadPipe/releases/tag/leadpipe/v5.7.1.80) uses database version 907, the same as the .79 test build. Opening .80 after .78 or earlier upgrades your database even if subscription sync is off. Those older builds cannot open the upgraded database. Keep your pre-upgrade ZIP if you might go back.

## Move from LeadPipe to PipePipe

**If you only need channels**, choose **Export subscriptions** in LeadPipe and **Import subscriptions** in PipePipe. Choose the JSON file. PipePipe keeps its existing library. This also works on LeadPipe 5.7.1.80.

**For a full library transfer**, look for **Export for PipePipe** in LeadPipe. This option is in development and is absent from 5.7.1.80. If you don’t see it, use the subscriptions method above or wait for a build that includes it.

1. In **PipePipe 5.7.1**, open **Settings → Backup → Export database**. Save that recovery copy separately. The transfer will replace your PipePipe library.
2. In **LeadPipe**, open **Settings → Backup → Export for PipePipe**. Confirm and save the ZIP. Keep the suggested `For-PipePipe-5.7.1-…zip` filename.
3. In **PipePipe**, open **Settings → Backup → Import database**. Choose the transfer ZIP from step 2 and confirm the replacement. PipePipe restarts with its own settings.
4. Open **Subscriptions** and **Bookmarks**. Check your groups and the order of tracks in a playlist. Install any plugins needed for channels from other services.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/d79e18620e76fc451e3a95c793c12eb4410ab8bf/docs/wiki/images/guides/backup-sheet.png" alt="LeadPipe Backup settings with Export for PipePipe below Export database" width="192"> <img src="https://raw.githubusercontent.com/darvilp/LeadPipe/d79e18620e76fc451e3a95c793c12eb4410ab8bf/docs/wiki/images/guides/pp-pick.png" alt="PipePipe file picker with the For-PipePipe-5.7.1 ZIP selected for import" width="192"> <img src="https://raw.githubusercontent.com/darvilp/LeadPipe/d79e18620e76fc451e3a95c793c12eb4410ab8bf/docs/wiki/images/guides/pp-playlist.png" alt="The restored Morning mix playlist in PipePipe with saved playback positions" width="192">

*From left to right, the separate export option, the transfer ZIP and the restored playlist. The example uses a sample library on Android 10.*

<details>
<summary>Watch the export in LeadPipe (12 seconds, development build)</summary>

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/d79e18620e76fc451e3a95c793c12eb4410ab8bf/docs/wiki/images/guides/export-for-pipepipe.gif" alt="Open Backup, tap Export for PipePipe, confirm the transfer and save the ZIP" width="280">

</details>

<details>
<summary>Watch the restore in PipePipe 5.7.1 (14 seconds)</summary>

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/d79e18620e76fc451e3a95c793c12eb4410ab8bf/docs/wiki/images/guides/restore-in-pipepipe.gif" alt="Import the transfer ZIP in PipePipe and check subscriptions, groups and playlist order after restart" width="280">

</details>

| Moves to PipePipe | Stays in LeadPipe |
| --- | --- |
| Subscriptions, bell choices, channel groups and membership | Refresh pauses, group content filters, channel exceptions and sync ownership |
| Local playlists, track order and bookmarked playlists | Music pins, artist collections and saved play queues |
| Watch and search history, playback positions and cached feed entries | App preferences, plugin files and the record of previously sent alerts |

Paused channels can refresh in PipePipe. A channel added through subscription sync becomes an ordinary subscription there. Your original LeadPipe library is unchanged.

## Add channels without replacing your library

Choose **Export subscriptions** in the source app. In LeadPipe choose **Import subscriptions** and select that JSON file. New channels start with refresh enabled. Importing an existing channel again keeps its [refresh and notification choices](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups#choose-which-channels-refresh).

A subscription export contains channel names, service IDs and URLs. Use a full LeadPipe backup to carry over group membership, pauses and bells. If a channel came from [subscription sync](https://github.com/darvilp/LeadPipe/wiki/Subscription-Sync), importing it from JSON also keeps a local subscription on this device.

## Copy settings only

Use **Export settings** for a standalone settings JSON file. You can also select a full backup ZIP directly in **Import settings**. LeadPipe reads the settings and leaves your subscriptions, playlists and history alone. A subscriptions JSON file belongs under **Import subscriptions**.

## Replace your library

**Export your current database first.** A full restore replaces the current library with the one in the ZIP.

1. Choose **Import database** and select the original ZIP.
2. At **This will override your current setup**, choose **Cancel** to stop or **OK** to continue. LeadPipe checks and upgrades a temporary copy before replacing the current database.
3. If the ZIP includes settings, you’ll see **Do you want to also import settings?** Choose **OK** to restore them too. **Cancel at this second prompt still restores the library** and keeps your current settings.
4. After LeadPipe restarts, check your subscriptions, groups, playlist order and watch history. Channels from plugin services require the corresponding plugins.

If the backup fails validation, your existing library stays in place. Check the file type and try a fresh export from the source app. If you only need the channels, export them separately as JSON.

## Schedule backups

Scheduled backups are for restoring LeadPipe. Turn on **Scheduled backup**, choose a **Scheduled backup folder** and set the **Scheduled backup interval**. Each backup creates a new ZIP. LeadPipe keeps older files, so review the folder occasionally to free up space.
