**First time here?** You can keep PipePipe or NewPipe installed while you try LeadPipe. Each app has its own library. [Bring over your subscriptions, playlists or settings](https://github.com/darvilp/LeadPipe/wiki/Backup-and-Restore#move-from-pipepipe-or-newpipe-to-leadpipe) whenever you’re ready.

## Install LeadPipe

1. On a device running Android 7.0 or later, open the [latest release](https://github.com/darvilp/LeadPipe/releases/latest) and expand **Assets**.
2. Choose a file beginning with `LeadPipe-` and ending in **`-arm64-v8a.apk`** for most recent Android phones. The JSON files describe the downloads. Only an **.apk** installs the app.
3. Open the APK from **Downloads**. If Android asks for permission, allow the browser or file manager you used to install apps from this source. Return to the installer and tap **Install**. You can turn that permission back off afterward.
4. Open **LeadPipe**. Choose **Enable update alerts** or **Not now** on the welcome screen. Use the magnifying glass to search for a video and tap a result. If you see its details first, tap the large thumbnail to play.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/f58f00dac2f929289494e26fcc131ccf0eef83a6/docs/wiki/images/controls/first-run.png" alt="Welcome to LeadPipe asks whether to enable update alerts. You can choose Not now." width="300">

<details>
<summary>Which APK fits my device?</summary>

| Processor | Filename ending |
| --- | --- |
| Recent 64-bit ARM phones and tablets | `-arm64-v8a.apk` |
| Older 32-bit ARM devices | `-armeabi-v7a.apk` |
| 64-bit Intel or AMD Android devices and emulators | `-x86_64.apk` |
| 32-bit Intel Android devices and emulators | `-x86.apk` |

If Android says the package is incompatible, check your device’s supported processor types and Android version. Keep your existing app and its data until you have a backup.

</details>

## Update without losing your library

Starting with 5.7.1.84, open **Settings → Updates → Release channel** on each phone or TV. **Stable** follows regular releases. **Experimental** also offers early builds for testing. The choice stays on this device even if you sync settings. To join from an older version, install the [latest prerelease](https://github.com/darvilp/LeadPipe/releases) manually once.

Switching back to Stable keeps the installed version until a compatible Stable update is available. Back up before installing an early build. An older app may be unable to read your upgraded library.

Check **About** for your current version. Use **Check for updates** there or in **Settings → Updates**. If you downloaded the new APK yourself, open it and tap **Update** over the existing app.

Before updating, save a copy with **Settings → Backup → Export database**. Keep that ZIP if you may go back. Earlier versions of LeadPipe can’t open a library upgraded by 5.7.1.82.

The first three numbers in **5.7.1.82** identify the PipePipe version it’s based on. The last number is the LeadPipe release number.

**Using LeadPipe in the car?** [Allow apps installed from GitHub in Android Auto](https://github.com/darvilp/LeadPipe/wiki/Android-Auto#allow-leadpipe-in-android-auto) before connecting.

## Set up your home screen

Open the menu at the top left for **Settings**, **Play queue**, **Downloads** and **History**. Use the tabs across the top of the home screen to switch between sections.

To add a missing tab, go to **Settings → Appearance → Content of main page**. Tap **+** and choose **Music** or **Bookmarked Playlists**. A section that’s already on your home screen won’t appear in the list of choices. Return to the home screen and swipe along the tabs if needed.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/ff5cc3824ffb9619b46f43e7265602b95de88361/docs/wiki/images/walkthroughs/drawer.png" alt="Navigation drawer with Bookmarked Playlists, Play queue and Settings" width="235"> <img src="https://raw.githubusercontent.com/darvilp/LeadPipe/ff5cc3824ffb9619b46f43e7265602b95de88361/docs/wiki/images/walkthroughs/clean-add-tab.png" alt="Choose Tab dialog with Music at the bottom" width="235">

*The menu on the left leads to Settings. In the tab picker, select Music to add the headphones icon to your home screen.*

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/f58f00dac2f929289494e26fcc131ccf0eef83a6/docs/wiki/images/controls/headphones.png" alt="The Music tab has a headphones icon. The magnifying glass for search is in the row above." width="335">

<details>
<summary>Watch · Add Music to the home screen (12 seconds)</summary>

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/ff5cc3824ffb9619b46f43e7265602b95de88361/docs/wiki/images/walkthroughs/add-music.gif" alt="Open Appearance, choose Content of main page and add the Music tab with the plus button." width="274">

</details>

| I want to… | Start here |
| --- | --- |
| Listen with the screen off | [Keep playing when you press Home](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#keep-listening-when-you-press-home) |
| Play music and come back to my video later | [Use the two queues](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#video-and-music-queues) |
| Save songs for the car | [Create and pin a playlist](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#pin-playlists-for-music-and-android-auto) |
| Cut down on feed updates | [Pause channels without unsubscribing](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups#choose-which-channels-refresh) |
| Bring over subscriptions from YouTube | [Import a Google Takeout file](https://github.com/darvilp/LeadPipe/wiki/Backup-and-Restore#import-from-youtube) |

## Return to your last tab

When several searches or channel pages are open, **hold the back arrow at the top left** to return to your last home tab. Tap the arrow briefly to go back one screen.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/574c6c0310a47e168e03faa2f8fb5b146fecc5f2/docs/wiki/images/queue-and-playlists/search-video.png" alt="Search results with the back arrow at the left end of the toolbar" width="230">

## Download a video or song

1. Open a video’s details. Tap the title or the arrow beside it to expand the controls, then tap **Download** in the second row. Choose video or audio, select an available format and confirm.
2. When asked, choose a folder on your device. To save files in the same place each time, open **Settings → Download** and set **Video download folder** and **Audio download folder**. Turn on **Ask where to download** if you prefer to decide for each file.
3. Open the top-left menu and tap **Downloads** to check progress and find saved files.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/574c6c0310a47e168e03faa2f8fb5b146fecc5f2/docs/wiki/images/queue-and-playlists/download.png" alt="Expanded video controls with Download in the second row" width="235"> <img src="https://raw.githubusercontent.com/darvilp/LeadPipe/ff5cc3824ffb9619b46f43e7265602b95de88361/docs/wiki/images/walkthroughs/downloads.png" alt="Download settings with separate video and audio folders and Ask where to download" width="235">

*If downloads stop when you switch to mobile data, check **Interrupt on metered networks**.*

If a saved download points to an unavailable folder, reconnect the drive or restore folder access, then restart LeadPipe. Check the file before retrying the download.

You can also [add SponsorBlock chapters](https://github.com/darvilp/LeadPipe/wiki/SponsorBlock#add-chapters-to-downloaded-videos) to new YouTube video downloads or choose [Stable volume](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#stable-volume) when a matching audio track is available.

## Find help or report a problem

- **Playback stopped after a connection problem** — Reconnect and press **Play** to retry the current item. You can do this from the app, phone media controls or Android Auto.
- **LeadPipe is missing on the car display** — Check [Android Auto developer mode and Unknown sources](https://github.com/darvilp/LeadPipe/wiki/Android-Auto#allow-leadpipe-in-android-auto).
- **The car shows playback but stays silent** — Check [audio focus and source selection](https://github.com/darvilp/LeadPipe/wiki/Android-Auto#if-the-timer-moves-but-you-hear-nothing).
- **A channel’s uploads or notifications are missing** — Check [feed filters](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups#if-an-item-is-missing) and [notification settings](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups#why-didnt-i-get-an-alert).

[Search existing issues](https://github.com/darvilp/LeadPipe/issues) first. If the problem is new, [open the bug form](https://github.com/darvilp/LeadPipe/issues/new?template=bug_report.yml). Include the steps, what you expected and what happened, your device, Android version and LeadPipe version.

On the error screen, use **Copy formatted report** to copy the details and **Report on GitHub** to open the form. Reports are public. Remove private links, account details, tokens and cookies from text and screenshots. Never attach a database backup.
