# গল্পকথন Player

Offline podcast player for the *গল্পকথন by কল্লোল 2.0* YouTube channel, with Apple Podcasts-style
time-synced Bengali transcripts. Kotlin, Jetpack Compose, Material 3 Expressive, Media3.

- Browse the channel's playlists (NewPipeExtractor, no API key)
- Download audio + Bengali captions per episode (or a whole playlist)
- Background playback, speed control, resume position
- Transcript follows playback; tap a line to seek

## Build and release (Termux)

    termux-setup-storage
    unzip ~/storage/downloads/gollokothon.zip -d ~ && cd ~/gollokothon
    bash tools/setup.sh          # once: tools, GitHub login, repo, signing key + secrets
    bash tools/release.sh        # every release: commit, bump patch, tag, push, watch build

`release.sh minor "message"` or `release.sh major` bumps the other parts. The APK appears on the repo's Releases page.

## License
GPL-3.0 (required by NewPipeExtractor). Add the license file from GitHub: Add file > Create new file > name it LICENSE > "Choose a license template".
