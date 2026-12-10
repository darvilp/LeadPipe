## Edit a segment

1. Open a supported video and select its **SponsorBlock** tab. Choose the segment category in the editor.
2. Tap **Start** or **End** to enter an exact timestamp such as `1:23.456`. The editor accepts seconds, minutes and seconds, or hours, minutes and seconds, with up to three decimal places. You can also use the current player position, choose **Video start** or **Video end**, or adjust a boundary by a tenth of a second.
3. Use the jump buttons next to the timestamps to check your boundaries. For a **Highlight**, set one position. For a segment with two boundaries, set **End** after **Start**.
4. Review the category and times, then tap **Submit**. Use the clear control if you want to discard the draft.

A draft follows its video while you browse. Once you set a start time, an open editor for the video can pause playback at the end so you have time to finish. Leaving the editor lets the queue advance normally again. If the player has already paused, press **Play** to resume.

## Choose a server

1. Open **Settings → SponsorBlock** and enable SponsorBlock.
2. Open **YouTube SponsorBlock server** or **BiliBili SponsorBlock server**. Enter the HTTPS base URL of your compatible server and save it. Each service has its own setting.
3. Clear the field to return to that service's built-in server. The default for YouTube is `sponsor.ajay.app`. A custom server needs a certificate Android trusts.

The chosen server handles segment lookups, submissions, and votes for that service. **Music: Non-Music Section** segments also drive automatic skipping in [Music mode](https://github.com/darvilp/LeadPipe/wiki/Music-Mode) when SponsorBlock is enabled.
