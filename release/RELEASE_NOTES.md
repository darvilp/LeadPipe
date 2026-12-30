# LeadPipe 5.7.1.90

## Send a link straight to a queue

Share a video link with LeadPipe and choose **Add to Music queue** or **Add to Video queue**. You can keep listening to your current queue while adding to the other one.

## Select a range

Select the first and last items you want, then choose **Select range**. LeadPipe selects the visible items between them and keeps your other selections.

## Manage subscriptions

- Open a channel group and choose **Export channel group** to save its subscriptions as a JSON file. The file contains the channels only.
- Sort subscriptions from Z to A or by **Fewest subscribers**.
- If a few channels fail to refresh, you can still read the updates that came through. You’ll still see an error if the whole refresh fails.

## Playback and downloads

YouTube playback now defaults to **MWEB (SABR)**. If you used VisionOS, this update switches you to MWEB once. When signed out, you can switch back under **Settings → Advanced → YouTube extraction endpoint**. Your choice will stick. **TV (Samsung)** stays as selected.

In **Settings → Downloads**, turn off **Embed metadata** if you prefer files without the added title, uploader and thumbnail. It’s on by default.

This update also fixes a crash that could occur if an image failed to load after you left a screen.

## Updating

This build uses the same library format as 5.7.1.85 through 5.7.1.89. If you’re updating from 5.7.1.84 or earlier, save a backup first with **Settings → Backup → Export database**. Those versions can’t open the upgraded library.

Choose **Settings → Updates → Release channel → Experimental** on each phone or TV. For a manual install, most recent phones use **arm64-v8a**. Many Android TVs use **armeabi-v7a**.

<!-- leadpipe-room: 910 -->
