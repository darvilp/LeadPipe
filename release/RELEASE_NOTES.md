# LeadPipe 5.7.1.92

## Less background work during playback

- When only the playback position changes, LeadPipe saves that position separately. This cuts down on storage writes for long Music and Video queues while keeping the same resume interval.
- Pausing playback stops the periodic check for the end of the track. Background audio also skips updates to video controls that are off screen.
- Background tasks such as backups and update checks can start without preparing the YouTube player.
- Closing and quickly reopening the TV remote no longer causes duplicate playback updates.

[Installation help](https://github.com/darvilp/LeadPipe/wiki/Getting-Started#install-leadpipe) · [Watch short demos](https://github.com/darvilp/LeadPipe/wiki/Quick-Demos) · Based on [PipePipe v5.7.1](https://github.com/InfinityLoop1308/PipePipe/releases/tag/v5.7.1)

<!-- leadpipe-room: 910 -->
