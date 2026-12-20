## Mark or skip hooks and greetings

LeadPipe supports **Hook/Greetings** on YouTube. This category covers a video’s opening hook or greeting. Detection starts off.

1. Open **Settings → SponsorBlock** and enable SponsorBlock.
2. Open **SponsorBlock Categories**. Under **Hook/Greetings**, switch on **Enable**.
3. Choose a **Skip Mode**. **Automatic** skips the reported segment, **Manual** lets you decide and **Highlight Only** marks it on the seek bar. For manual skipping, turn on **Show manual buttons** in SponsorBlock settings.

The video needs a submitted segment for that category. To add one, choose **Hook/Greetings** in the editor and check the boundaries before submitting.

## Keep a channel’s segments

On a video’s **SponsorBlock** tab, turn on **Disable skipping for this channel**. You can also choose **Disable SponsorBlock skipping** from the channel’s menu. These controls appear when LeadPipe can identify the YouTube or BiliBili channel.

The change takes effect during playback. It also applies to Music queues, background playback, the popup player and Android Auto. Segment markers stay visible and you can still vote, edit and submit segments. **Skip marked segments** remains the global switch.

To restore your usual settings, turn off the channel switch or go to **Settings → SponsorBlock → Channel exceptions**, uncheck the channel and tap **OK**. The list is saved on this device.

## Edit a segment

1. Open a supported video and select its **SponsorBlock** tab. Choose the segment category in the editor.
2. Tap **Start** or **End** to enter an exact timestamp such as `1:23.456`. The editor accepts seconds, minutes and seconds, or hours, minutes and seconds, with up to three decimal places. You can also use the current player position, choose **Video start** or **Video end**, or adjust a boundary by a tenth of a second.
3. Use the jump buttons next to the timestamps to check your boundaries. For a **Highlight**, set one position. For a segment with two boundaries, set **End** after **Start**.
4. Review the category and times, then tap **Submit**. Use the clear control if you want to discard the draft.

A draft follows its video while you browse. Once you set a start time, an open editor for the video can pause playback at the end so you have time to finish. Leaving the editor lets the queue advance normally again. If the player has already paused, press **Play** to resume.

## Choose a server

1. Open **Settings → SponsorBlock** and enable SponsorBlock.
2. Open **YouTube SponsorBlock server** or **BiliBili SponsorBlock server**. Enter the HTTPS base URL of your compatible server and save it. Each service has its own setting.
3. Clearing YouTube’s field restores `sponsor.ajay.app`. Clearing BiliBili’s field turns off SponsorBlock for that service because its previous server has retired. Custom servers need a certificate Android trusts.

The chosen server handles segment lookups, submissions, and votes for that service. **Music: Non-Music Section** segments also drive automatic skipping in [Music mode](https://github.com/darvilp/LeadPipe/wiki/Music-Mode) when SponsorBlock is enabled.

## Add chapters to downloaded videos

Enable **Settings → SponsorBlock → Add chapters to downloads** to mark segments in new YouTube MP4 and WebM video downloads. This option starts off. The video stays intact, so you can jump between chapters in a compatible player. LeadPipe asks your configured YouTube SponsorBlock server for the segments. If there are no matching segments, the download continues without chapters.
