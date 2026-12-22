SponsorBlock uses timestamps shared by viewers to mark parts of a video, such as a paid promotion. You choose which categories to skip. If nobody has marked a segment, the video plays normally.

## Try it with a sponsor segment

1. In **Settings → SponsorBlock**, turn on **Enable SponsorBlock**.
2. Scroll to the bottom and open **SponsorBlock Categories**. Under **Sponsor**, turn on **Enable** and tap **Skip Mode**.
3. Choose **Automatic** to skip marked segments, **Manual** to decide as you watch, or **Highlight Only** to see marks on the seek bar.
4. On a video, open the **SponsorBlock** tab and check **Skip marked segments**. For manual control, turn on **Show manual buttons** in SponsorBlock settings. Use **Skip** to jump ahead or **Un-skip** to hear what you missed.

With **Rewind pauses skipping** on, rewinding into a skipped segment lets it play through.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/ff5cc3824ffb9619b46f43e7265602b95de88361/docs/wiki/images/walkthroughs/categories.png" alt="The Sponsor category with Enable switched on and Skip Mode set to Automatic" width="235"> <img src="https://raw.githubusercontent.com/darvilp/LeadPipe/ff5cc3824ffb9619b46f43e7265602b95de88361/docs/wiki/images/walkthroughs/skip-options.png" alt="Skip Mode choices for Automatic, Manual or Highlight Only" width="235">

<details>
<summary>Watch · Choose how to skip a sponsor segment (12 seconds)</summary>

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/ff5cc3824ffb9619b46f43e7265602b95de88361/docs/wiki/images/walkthroughs/skip-mode.gif" alt="Open SponsorBlock Categories, then choose Skip Mode under Sponsor to see the three options." width="274">

</details>

## Mark or skip hooks and greetings

LeadPipe supports **Hook/Greetings** on YouTube. This category covers a video’s opening hook or greeting. Detection starts off.

1. Open **Settings → SponsorBlock** and enable SponsorBlock.
2. Open **SponsorBlock Categories**. Under **Hook/Greetings**, switch on **Enable**.
3. Choose a **Skip Mode**. **Automatic** skips the reported segment, **Manual** lets you decide and **Highlight Only** marks it on the seek bar. For manual skipping, turn on **Show manual buttons** in SponsorBlock settings.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/f58f00dac2f929289494e26fcc131ccf0eef83a6/docs/wiki/images/controls/hook.png" alt="Hook/Greetings with Enable off. Switch it on to choose Skip Mode and Seek Bar Color." width="318">

The video needs a submitted segment for that category. To add one, choose **Hook/Greetings** in the editor and check the boundaries before submitting.

## Turn off skipping for one channel

To hear every segment on a favorite channel while keeping your usual skip rules elsewhere, use either control.

- **On a video**, open the **SponsorBlock** tab and turn on **Disable skipping for this channel**. This selects the channel of the video you’re viewing, even if another track is playing.
- **On a channel page**, open **⋮** and check **Disable SponsorBlock skipping**.

LeadPipe saves the exception on this device. It takes effect immediately in both queues, including background, popup and Android Auto playback. It also stops automatic skips of **Music: Non-Music Section**. Markers, voting and editing remain available. Leave **Skip marked segments** on for other channels.

To resume skipping, turn off the same control. To review all exceptions, open **Settings → SponsorBlock → Channel exceptions**, uncheck any channels you want to remove and tap **OK**.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/f58f00dac2f929289494e26fcc131ccf0eef83a6/docs/wiki/images/controls/sponsor-first.png" alt="SponsorBlock settings with the main switch enabled and Channel exceptions just below it." width="275">

*In Settings, **Channel exceptions** stays dim until you add a channel from a video or channel page.*

**Missing the switch?** LeadPipe needs a YouTube or BiliBili channel ID. If the video lacks one, try its channel page. Channels with the same name can have different IDs.

## Edit a segment

1. Open a supported video and select its **SponsorBlock** tab. Choose the segment category in the editor.
2. Tap **Start** or **End** to enter an exact timestamp such as `1:23.456`. The editor accepts seconds, minutes and seconds, or hours, minutes and seconds, with up to three decimal places. You can also use the current player position, choose **Video start** or **Video end**, or adjust a boundary by a tenth of a second.
3. Use the jump buttons next to the timestamps to check your boundaries. For a **Highlight**, set one position. For a segment with two boundaries, set **End** after **Start**.
4. Review the category and times. **Submit** shares those timestamps with your selected SponsorBlock service. Use the clear control if you want to discard the draft.

A draft follows its video while you browse. Once you set a start time, an open editor for the video can pause playback at the end so you have time to finish. Leaving the editor lets the queue advance normally again. If the player has already paused, press **Play** to resume.

#

## Choose a server

1. Open **Settings → SponsorBlock** and enable SponsorBlock.
2. Open **YouTube SponsorBlock server** or **BiliBili SponsorBlock server**. Enter the HTTPS base URL of your compatible server and save it. Each service has its own setting.
3. Clearing YouTube’s field restores `sponsor.ajay.app`. Clearing BiliBili’s field turns off SponsorBlock for that service because its previous server has retired. Custom servers need a certificate Android trusts.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/f58f00dac2f929289494e26fcc131ccf0eef83a6/docs/wiki/images/controls/sponsor-server.png" alt="YouTube and BiliBili server choices followed by Show manual buttons." width="300">

The chosen server handles segment lookups, submissions, and votes for that service. See [Music queue settings](https://github.com/darvilp/LeadPipe/wiki/Music-Mode#get-more-songs) for how LeadPipe handles **Music: Non-Music Section** segments.

## Add chapters to downloaded videos

Enable **Settings → SponsorBlock → Add chapters to downloads** to mark segments in new YouTube MP4 and WebM video downloads. This option starts off. The video stays intact, so you can jump between chapters in a compatible player. LeadPipe asks your configured YouTube SponsorBlock server for the segments. If there are no matching segments, the download continues without chapters.

<img src="https://raw.githubusercontent.com/darvilp/LeadPipe/f58f00dac2f929289494e26fcc131ccf0eef83a6/docs/wiki/images/controls/sponsor-download.png" alt="Add chapters to downloads is directly above SponsorBlock Categories." width="300">
