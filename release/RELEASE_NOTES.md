# LeadPipe 5.6.2.54

## Features

- **Sort subscriptions** by name, most subscribers, or recently added in the main subscription list and group channel lists. Recently added uses local insertion order, so imported channels follow their import order.
- **SponsorBlock Hook/Greetings** is available for YouTube. Enable it in SponsorBlock category settings to mark or skip reported hooks. You can also submit a Hook/Greetings segment from the editor. Playback detection starts disabled.

## Fixes

- **Android Auto** stops car playback and saves the queue position when projection disconnects. This prevents the active car session from continuing through the phone speaker.
- **Audio focus** restores the previous player volume after temporary ducking and preserves intentional mutes.
- **Comment replies** retain a single parent comment and reply list when Android recreates the screen after rotation. Back returns to the original comments.

This release includes Buffer ahead and uses the existing LeadPipe signing certificate and Room schema 903.
