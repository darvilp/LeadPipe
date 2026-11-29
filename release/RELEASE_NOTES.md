# LeadPipe 5.6.0.40

- Retry DNS lookup failures when loading video details or a queue item. LeadPipe waits one second before the first retry and three seconds before the second to give the connection time to recover after a network switch.

The PipePipe base is v5.6.0 at client commit `43ef494c1`. This build uses the existing application ID, signing certificate and Room schema 903 for in-place upgrades.

Use **About → Check for updates** or **Settings → Updates → Check for updates** to find published LeadPipe releases.
