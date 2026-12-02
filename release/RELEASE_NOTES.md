# LeadPipe 5.6.0.43

## Library and downloads

- A damaged backup leaves your current library in place. LeadPipe checks the replacement database before restoring it.
- The add-to-playlist dialog shows every empty playlist. Google Takeout imports find your subscriptions even when the ZIP contains other CSV files.
- Resuming a download works with servers that send the entire file again. Connection failures can now follow the normal retry path.

## Playback and navigation

- Quick Enqueue starts an empty queue in the mini-player and keeps the current screen open. Consecutive additions and replacements of automatic suggestions keep the queue in order when shuffle changes.
- Opening the app offline skips playback WebView warmup, so you can get to subscriptions and bookmarks. LeadPipe and its extractor preserve Android's certificate and hostname checks.
- BiliBili share links select the requested part. A timestamp on the first part keeps SponsorBlock available. NicoNico channel uploaders link to their channel pages.
- Long channel titles leave room for subscription controls. Player end-screen thumbnails account for larger text and small windows on TV and tablet layouts. German, Italian and Brazilian Portuguese messages display their missing values.

This release also includes the DNS retry fix, comment sorting, first-drag seekbar previews, and playback updates from candidates 5.6.0.40 through 5.6.0.42. The PipePipe base is v5.6.0 at client commit `43ef494c1`, with upstream changes through client `80661a414` and extractor `8fa38a4f`. The application ID, signing certificate and Room schema 903 are the same as in 5.6.0.39.
