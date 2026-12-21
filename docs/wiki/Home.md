LeadPipe is an Android streaming app based on PipePipe and NewPipe. It adds separate Video and Music queues, playback controls and filters for subscription feeds.

[Download LeadPipe](https://github.com/darvilp/LeadPipe/releases/latest) · [Compare LeadPipe and PipePipe](https://github.com/darvilp/LeadPipe/wiki/LeadPipe-vs-PipePipe) · [Report an issue](https://github.com/darvilp/LeadPipe/issues)

## Which build do I have?

Check **About** for your four-part version. The public release is [LeadPipe 5.7.0.77](https://github.com/darvilp/LeadPipe/releases/tag/leadpipe/v5.7.0.77). The in-app updater follows public releases.

### What’s new in 5.7.0.77

- [Play now and keep queue](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#playlist-and-video-controls) shows the new video as it starts, including when you open a shared link. The rest of the queue stays in place.
- On larger screens, rotating into fullscreen no longer leaves an empty panel beside the video when Related is disabled or unavailable.

- [See YouTube’s AI labels and filter automatic suggestions](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#keep-disclosed-ai-content-out-of-auto-enqueue) in both queues. You can still choose any result yourself.
- [Turn off SponsorBlock skipping for one channel](https://github.com/darvilp/LeadPipe/wiki/SponsorBlock#turn-off-skipping-for-one-channel) and keep your settings for other channels.

Moving from .74, .75 or .76 to .77 keeps the database at Room 906.

## What would you like to do?

| Task | Guide |
| --- | --- |
| Return to the current video or pause while browsing another one | [Now playing](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#now-playing) |
| Find a song, play an artist’s albums or combine playlists with All Music | [Music Mode](https://github.com/darvilp/LeadPipe/wiki/Music-Mode) |
| Set up the car, choose a playlist or troubleshoot competing audio | [Android Auto](https://github.com/darvilp/LeadPipe/wiki/Android-Auto) |
| Fix silent playback when the car’s timer keeps moving | [Android Auto audio settings](https://github.com/darvilp/LeadPipe/wiki/Android-Auto#if-the-timer-moves-but-you-hear-nothing) |
| Keep a video for later while listening in the car | [Video and Music queues](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#video-and-music-queues) |
| Add tracks without interrupting playback, restore a queue or read the buffer bar | [Play Queue and Playback](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback) |
| Sort subscriptions or choose which channels show Shorts and live streams | [Subscription Groups](https://github.com/darvilp/LeadPipe/wiki/Subscription-Groups) |
| Follow artists, create groups or start Artist radio | [My Artists](https://github.com/darvilp/LeadPipe/wiki/My-Artists) |
| Sync subscriptions manually between devices | [Experimental subscription sync](https://github.com/darvilp/LeadPipe/wiki/Subscription-Sync) |
| Choose a queue on a playlist or put a track next | [Playlist and video controls](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#playlist-and-video-controls) |
| Choose different volume settings for music and video | [Stable volume](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback#stable-volume) |
| Mark or skip a greeting, edit timestamps or choose a server | [SponsorBlock](https://github.com/darvilp/LeadPipe/wiki/SponsorBlock) |

For installation help, see [choosing an APK](https://github.com/darvilp/LeadPipe#install-or-update).

## Upgrading to 5.7.0.77

If you use **5.6.2.70 or earlier**, open **Settings → Backup → Export database** before updating and keep the export somewhere safe. Opening the new version upgrades the database to Room 906, even with sync off. Older builds using Room 905 or earlier cannot open the upgraded data. Builds from 5.6.2.71 through 5.7.0.76 already use Room 906.

[LeadPipe 5.7.0.74](https://github.com/darvilp/LeadPipe/releases/tag/leadpipe/v5.7.0.74) includes the changes from test builds .68 through .73. If playback stops after a network failure, reconnect and press **Play** to retry the same item from the app, phone controls or Android Auto.
