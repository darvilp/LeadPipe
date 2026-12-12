# Music and Android Auto device checks

Use this checklist with the [5.6.2.60 candidate](https://github.com/darvilp/LeadPipe/blob/4d3a9802984a3b49a12f914668f682345078b7c1/release/RELEASE_NOTES.md) or a later build containing the same changes. The [public .54 release](https://github.com/darvilp/LeadPipe/releases/tag/leadpipe/v5.6.2.54) predates playlist pins, direct artist browsing and next-track progress. Run the final section only on a build with **All Music**.

## Before playback

- Record the app version, exact APK or source revision, phone, Android version, car or head unit, and wired or wireless connection. Test while parked.
- For an upgrade check, install the signed candidate over your existing LeadPipe copy. Verify that subscriptions, playlists, pins and player settings survived. Leave existing data in place.
- For this test, leave **Settings → Advanced → Require audio focus** off. Check that **Disable Android Auto** is off. If you changed the latter, restart LeadPipe and reconnect.
- Choose a local playlist and an online bookmark that share a track. Keep an additional playlist in Video mode. Use sample lists for any reorder or removal checks.

## Phone

- [ ] In **Bookmarked Playlists**, tap the TV on each test list. Check **Music & Auto**, **Video** and name search. Toggle one note back, then restore it. The tracks should stay intact.
- [ ] Start a pinned playlist with **Play All**. Look for the note in the queue. Enqueue an item from a video list and verify the existing queue stays in Music mode. Try the reverse with a regular queue.
- [ ] In **Music → Artists**, select **Cartoons**. Check that the artist channel opens and Back returns to results. Compare **In order** with **Shuffle albums**. Within each album the tracks should keep their order. Cancel a load and check that playback stays unchanged.
- [ ] Switch a Music queue to **Main** and set **Settings → Player → Minimize on app switch** to **Minimize to background player**. With one song playing, press Home and return three times. Listen for gaps, repeated audio or a position jump. Repeat across a track change, then open **Next**. The picture should return and the tab should open. Compare with a regular queue and an explicit **Switch to Background**.
- [ ] At 1.5× with repeat off, toggle the current and queue times to remaining. Check that adding a track pushes the queue finish time later and pausing hides the estimates. With two short, cacheable tracks, watch the next thumbnail after the current one fully buffers.
- [ ] Tap **×** on the mini-player. Open **Play queue** from the drawer and restore the saved queue paused. Hold **×** on the mini-player and cancel the confirmation. Test clearing only on a disposable queue.

## Android Auto

- [ ] With a second media app paused, start a pinned list from **Music**. Check that the correct track plays and the other app stays paused. Compare **Playlists** for selecting a track. Check suggestions if the head unit offers them.
- [ ] Search for a song. Browsing results should leave playback alone. Select a result, then try an explicit play request directed to LeadPipe if the car supports it.
- [ ] Compare the on-screen and steering-wheel Play, Pause and Next buttons. Cycle audio sources and return to LeadPipe. Record which app the car selects, elapsed seconds to audible playback and whether the timer advances in silence.
- [ ] With the car still showing an old playlist, reorder a test track on the phone. Selecting the old row should play that song. If the song was removed, the stale selection should fail safely.
- [ ] Disconnect Android Auto during playback. Check that sound stops without transferring to the phone speaker. Verify the saved position on resume.

## All Music in development

- [ ] Start with one playable pin. Add a second and check that **All Music** appears above the pinned lists on the phone and in Android Auto’s Music section. The **Playlists** folder should still show the original lists.
- [ ] Combine lists containing `A, B` and `B, C`. Expect `A, B, C` in saved playlist order. Check shuffle, tap to enqueue, hold to enqueue next and cancellation before loading completes.
- [ ] Unpin a list during playback. The active queue should stay unchanged. The next request should use the latest pins. With a stalled online list, the local tracks should remain available after the shared 15-second remote loading window.

For failures, record the step, expected and actual result, and whether you can repeat it. Keep simulator results separate from what you heard on the device. Only debug builds expose **Settings → Debug → Copy audio diagnostics**. Review copied text before sharing.
