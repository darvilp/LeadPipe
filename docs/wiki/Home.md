LeadPipe is an Android streaming app based on PipePipe and NewPipe. It adds separate Video and Music queues, playback controls and filters for subscription feeds.

[Download LeadPipe](https://github.com/darvilp/LeadPipe/releases/latest) · [Compare LeadPipe and PipePipe](https://github.com/darvilp/LeadPipe/wiki/LeadPipe-vs-PipePipe) · [Report an issue](https://github.com/darvilp/LeadPipe/issues)

## Which build do I have?

Check **About** for your four-part version. The public release is [LeadPipe 5.7.0.77](https://github.com/darvilp/LeadPipe/releases/tag/leadpipe/v5.7.0.77). The in-app updater follows public releases.

### What’s new in 5.7.0.77

- [Play now and keep queue](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#playlist-and-video-controls) shows the new video as it starts, including when you open a shared link. The rest of the queue stays in place.
- On larger screens, rotating into fullscreen no longer leaves an empty panel beside the video when Related is disabled or unavailable.
- [See YouTube’s AI labels and filter automatic suggestions](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#keep-disclosed-ai-content-out-of-auto-enqueue) in both queues. You can still choose any result yourself.
- [Turn off SponsorBlock skipping for one channel](https://github.com/darvilp/LeadPipe/wiki/SponsorBlock#turn-off-skipping-for-one-channel) and keep your settings for other channels.

Already on .74, .75 or .76? You can install .77 over your current copy. For older builds, see [upgrade advice](#upgrading-to-57077).

## What would you like to do?

| Task | Guide |
| --- | --- |
| Install the right build for your phone | [Choose an APK](https://github.com/darvilp/LeadPipe#install-or-update) |
| Open a shared video and decide when to play it | [Play now, enqueue next, append or replace](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#playlist-and-video-controls) |
| Return to the current video while browsing | [Now playing](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#now-playing) |
| Save your place in a video while listening to music | [Switch queues](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#video-and-music-queues) |
| Read the buffer bar or estimate when playback will finish | [Time displays](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#read-the-time-displays) and [Buffer ahead](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#buffer-ahead) |
| Choose a playlist for one trip or keep it in the car | [Playlist destinations and saved pins](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#tell-which-queue-you-are-using) |
| Move a track in list or grid view | [Reorder a saved playlist](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#reorder-a-saved-playlist) |
| Find a song, play albums or combine playlists | [Music Mode](https://github.com/darvilp/LeadPipe/wiki/Music-Mode) and [All Music](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#all-music) |
| Follow artists, create groups or start Artist radio | [My Artists](https://github.com/darvilp/LeadPipe/wiki/My-Artists) |
| Set up the car or fix silent playback when the timer advances | [Android Auto](https://github.com/darvilp/LeadPipe/wiki/Android-Auto) and [audio troubleshooting](https://github.com/darvilp/LeadPipe/wiki/Android-Auto#if-the-timer-moves-but-you-hear-nothing) |
| Set volume preferences separately for music and video | [Stable volume](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#stable-volume) |
| Choose which channels show Shorts and live streams | [Subscription Groups](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups) |
| Sync subscriptions manually between devices | [Experimental subscription sync](https://github.com/darvilp/LeadPipe/wiki/Subscription-Sync) |
| Mark or skip a greeting, edit timestamps or choose a server | [SponsorBlock](https://github.com/darvilp/LeadPipe/wiki/SponsorBlock) |

If a network outage interrupts playback, reconnect and press **Play** to retry the same item in LeadPipe, from your phone’s media controls or in Android Auto.

## Upgrading to 5.7.0.77

**From 5.6.2.70 or earlier**, open **Settings → Backup → Export database** before updating. Keep the export somewhere safe. Opening .77 upgrades the database to Room 906 even with sync off. Older builds using Room 905 or earlier cannot open the upgraded data.

**From 5.6.2.71 through 5.7.0.76**, install the update over your existing copy. These builds already use Room 906.
