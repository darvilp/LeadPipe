# LeadPipe 5.6.2.52

## Features

- **Music mode** adds audio-first YouTube Music search, with shortcuts for Songs, Albums, Artists, and Playlists. Enable the tab under **Settings → Appearance → Content of main page → Add → Music**. A music note marks a Music queue. You can change the current queue's mode from its menu, and Android Auto uses Music mode when starting a fresh queue. [Music Mode guide](https://github.com/darvilp/LeadPipe/wiki/Music-Mode)
- **Song suggestions** in Music mode use the YouTube Music Songs filter for **Next**, **Auto-enqueue music**, and **Add from Up Next**. They can include songs by different artists. SponsorBlock skips reported **Music: Non-Music Section** segments when enabled.
- **Add from Up Next** appends a batch of suggestions from the current track. Hold it to draw from across the queue. These batches and automatic suggestions skip existing entries. Regular enqueue allows intentional repeats.
- **Quick Enqueue for albums and playlists** inserts a batch in listed order. Tap to append it or hold to put it immediately after the playing item. [Play Queue and Playback guide](https://github.com/darvilp/LeadPipe/wiki/Play-Queue-and-Playback)
- **Buffer ahead** can preload the start of the next item once the current finite item is fully buffered. It is enabled in the published `.52` APKs.

## Fixes

- Keep the mini-player title and thumbnail tied to the active track as background playback advances while another video's details are open.
- Show the generated **Album** label in place of **I-albhamu** on YouTube albums.

Built on LeadPipe 5.6.2.46 and PipePipe v5.6.2. This build uses the existing signing certificate and Room schema 903.
