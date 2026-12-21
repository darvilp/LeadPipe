Open **Settings → Backup**. Choose the import command by what you want to keep. If you only want to add channels to your current library, use **Import subscriptions**.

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

Turn on **Scheduled backup**, choose a **Scheduled backup folder** and set the **Scheduled backup interval**. Each backup creates a new ZIP. LeadPipe keeps older files, so review the folder occasionally to free up space.
