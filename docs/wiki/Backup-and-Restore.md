> [!WARNING]
> **Keep full LeadPipe backups out of PipePipe.** PipePipe 5.7.1 can overwrite its library before it discovers that it can’t open a LeadPipe backup. This applies to scheduled backups too. Only use a ZIP created with **Export for PipePipe** to move your LeadPipe library to PipePipe.

**Moving into LeadPipe?** Open **Settings → Backup**. Choose by what you want to keep. [Going the other way?](#move-from-leadpipe-to-pipepipe)

| I want to… | Choose | File | What changes |
| --- | --- | --- | --- |
| Add channels | **Import subscriptions** | Subscriptions JSON | Adds channels to your current list. Existing playlists, history and settings stay in place. |
| Copy preferences | **Import settings** | Settings JSON or a full backup ZIP | Replaces settings. Your current library stays in place. |
| Restore a library | **Import database** | Full backup ZIP | Replaces subscriptions, groups, playlists and history. You choose whether to replace settings too. |

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/f58f00dac2f929289494e26fcc131ccf0eef83a6/docs/wiki/images/controls/backup-choices.png" alt="Backup opens with Import database, Export database and Scheduled backup. Import subscriptions and Import from YouTube are below." width="247"> <img src="https://raw.githubusercontent.com/darvilp/LeadPipe/f58f00dac2f929289494e26fcc131ccf0eef83a6/docs/wiki/images/controls/import-settings.png" alt="Scroll past the subscription options to reach the separate Import settings option." width="247">

*Use **Import database** at the top for a full restore. Scroll down to **Import settings** if you only want preferences.*

## Move from PipePipe or NewPipe to LeadPipe

Install LeadPipe alongside your old app. Leave the old app installed until you’ve checked the result. If you already use LeadPipe, choose **Settings → Backup → Export database** in LeadPipe first and keep that ZIP separately.

1. In **PipePipe**, open **Settings → Backup**. In **NewPipe**, look under **Settings → Content** for the database export, or use the **Subscriptions** export for channels alone. Save the file somewhere you can find it, such as Downloads.
2. In **LeadPipe**, open **Settings → Backup**. To add channels, use **Import subscriptions** with the subscriptions JSON. To bring over the whole library, use **Import database** and pick the backup ZIP.
3. At **This will override your current setup**, **Cancel** stops the import. Tap **OK** only if you want to replace the LeadPipe library. LeadPipe checks the backup before installing it.
4. If the file includes settings, you’ll see **Do you want to also import settings?** Tap **OK** to bring over settings too. **Cancel on this second screen still replaces your library** and keeps your LeadPipe settings.
5. After LeadPipe restarts, check **Subscriptions**, **Bookmarked Playlists** and history. Some services need their plugins installed.

| 1. Replace the library? | 2. Replace settings too? |
| --- | --- |
| <img src="https://raw.githubusercontent.com/darvilp/LeadPipe/ff5cc3824ffb9619b46f43e7265602b95de88361/docs/wiki/images/walkthroughs/import-library.png" alt="First confirmation in LeadPipe asking to override the current setup" width="222"> | <img src="https://raw.githubusercontent.com/darvilp/LeadPipe/ff5cc3824ffb9619b46f43e7265602b95de88361/docs/wiki/images/walkthroughs/import-settings.png" alt="Second confirmation asking whether to import settings too" width="222"> |
| **Cancel** stops the import. | **Cancel** keeps settings and imports the library. |

<details>
<summary>Watch · Bring a library into LeadPipe (16 seconds)</summary>

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/ff5cc3824ffb9619b46f43e7265602b95de88361/docs/wiki/images/walkthroughs/import-library.gif" alt="Choose a database ZIP, confirm the library replacement, keep the existing settings and check the imported subscriptions." width="274">

</details>

If an import fails validation, your existing LeadPipe library stays in place. Check the file type and try a new export from the original app.

## Before updating or changing apps

Keep the full backup from **Settings → Backup → Export database** somewhere you can still access if you uninstall LeadPipe. For an ordinary update, [install the new APK over the existing app](https://github.com/darvilp/LeadPipe/wiki/Getting-Started#update-without-losing-your-library). There’s no need to import anything.

**Trying [Experimental 5.7.1.89](https://github.com/darvilp/LeadPipe/releases/tag/leadpipe/v5.7.1.89)?** Save a separate backup on each device before updating from 5.7.1.84 or earlier. Those versions can’t open the upgraded library or restore a backup made after the upgrade. [Switching to Stable](https://github.com/darvilp/LeadPipe/wiki/Getting-Started#update-without-losing-your-library) waits for a compatible release and keeps your library in place.

Full LeadPipe backups now start with `LeadPipeData-` or `LeadPipeData-auto-`. Older LeadPipe backups may say `PipePipeData-` even though they are for LeadPipe. Renaming a file doesn’t convert it.

## Move from LeadPipe to PipePipe

**To add channels and keep what’s already in PipePipe**, choose **Settings → Backup → Export subscriptions** in LeadPipe. In PipePipe, choose **Settings → Backup → Import subscriptions** and select the JSON file. This also works with older LeadPipe versions.

**Use [playlist folders](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#organize-playlists-in-folders) on Experimental?** Full LeadPipe backups keep folders. **Export for PipePipe** includes the playlists without their folders.

**To replace your PipePipe library** with your LeadPipe subscriptions, playlists and history, use **Export for PipePipe** in LeadPipe 5.7.1.82 or later. The transfer file targets PipePipe 5.7.1.

1. In **PipePipe 5.7.1**, open **Settings → Backup → Export database**. Save that recovery copy separately. The transfer will replace your PipePipe library.
2. In **LeadPipe**, open **Settings → Backup → Export for PipePipe**. Confirm and save the ZIP. Keep the suggested `For-PipePipe-5.7.1-…zip` filename.
3. In **PipePipe**, open **Settings → Backup → Import database**. Choose the transfer ZIP from step 2 and confirm the replacement. PipePipe restarts with its own settings.
4. Open **Subscriptions** and **Bookmarks**. Check your groups and the order of tracks in a playlist. Install any plugins needed for channels from other services.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/d79e18620e76fc451e3a95c793c12eb4410ab8bf/docs/wiki/images/guides/backup-sheet.png" alt="LeadPipe Backup settings with Export for PipePipe below Export database" width="192"> <img src="https://raw.githubusercontent.com/darvilp/LeadPipe/d79e18620e76fc451e3a95c793c12eb4410ab8bf/docs/wiki/images/guides/pp-pick.png" alt="PipePipe file picker with the For-PipePipe-5.7.1 ZIP selected for import" width="192"> <img src="https://raw.githubusercontent.com/darvilp/LeadPipe/d79e18620e76fc451e3a95c793c12eb4410ab8bf/docs/wiki/images/guides/pp-playlist.png" alt="The restored Morning mix playlist in PipePipe with saved playback positions" width="192">

*From left to right, the separate export option, the transfer ZIP and the restored playlist. The example uses a sample library on Android 10.*

<details>
<summary>Export a transfer ZIP (12 seconds)</summary>

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/d79e18620e76fc451e3a95c793c12eb4410ab8bf/docs/wiki/images/guides/export-for-pipepipe.gif" alt="Open Backup, tap Export for PipePipe, confirm the transfer and save the ZIP" width="280">

</details>

<details>
<summary>Watch the restore in PipePipe 5.7.1 (14 seconds)</summary>

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/d79e18620e76fc451e3a95c793c12eb4410ab8bf/docs/wiki/images/guides/restore-in-pipepipe.gif" alt="Import the transfer ZIP in PipePipe and check subscriptions, groups and playlist order after restart" width="280">

</details>

| Moves to PipePipe | Stays in LeadPipe |
| --- | --- |
| Subscriptions, bell choices, channel groups and membership | Refresh pauses, group content filters, channel exceptions and device sync information |
| Local playlists, track order and bookmarked playlists | Playlist folders, Music pins, artist collections and saved play queues |
| Watch and search history, playback positions and cached feed entries | App preferences, plugin files and the record of previously sent alerts |

Paused channels can refresh in PipePipe. A channel added through subscription sync becomes an ordinary subscription there. Your original LeadPipe library is unchanged.

## Add channels without replacing your library

Choose **Export subscriptions** in the source app. In LeadPipe choose **Import subscriptions** and select that JSON file. New channels start with refresh enabled. Importing an existing channel again keeps its [refresh and notification choices](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups#choose-which-channels-refresh).

A subscription export contains channel names, service IDs and URLs. Use a full LeadPipe backup to carry over group membership, pauses and bells. If a channel came from [subscription sync](https://github.com/darvilp/LeadPipe/wiki/Subscription-Sync), importing it from JSON also keeps a local subscription on this device.

## Copy settings only

Use **Export settings** for a standalone settings JSON file. You can also select a full backup ZIP directly in **Import settings**. LeadPipe reads the settings and leaves your subscriptions, playlists and history alone. A subscriptions JSON file belongs under **Import subscriptions**.

## Import from YouTube

1. In [Google Takeout](https://takeout.google.com/), select **YouTube and YouTube Music**. Under **All YouTube data included**, choose only **subscriptions**. Create and download your export.
2. Open **Settings → Backup → Import from YouTube → Import file** in LeadPipe. Select the downloaded Takeout ZIP.
3. If that fails, extract the ZIP and choose the file usually found at `YouTube and YouTube Music/subscriptions/subscriptions.csv` using **Import file**.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/f58f00dac2f929289494e26fcc131ccf0eef83a6/docs/wiki/images/controls/takeout.png" alt="Import from YouTube opens the Import screen with Import file at the bottom." width="245">

Use this option for channel subscriptions. A Takeout ZIP won’t work in **Import database**.

## Replace your library

For a full LeadPipe restore, choose **Settings → Backup → Import database** and select your original LeadPipe ZIP. The [two confirmation screens](#move-from-pipepipe-or-newpipe-to-leadpipe) work the same way. Save your current library first if you might want it back.

## Schedule backups

Scheduled backups are for restoring LeadPipe. Turn on **Scheduled backup**, choose a **Scheduled backup folder** and set the **Scheduled backup interval**. Each backup creates a new ZIP. LeadPipe keeps older files, so review the folder occasionally to free up space.
