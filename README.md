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

## Captions for videos YouTube has no Bengali captions for

YouTube sometimes mis-detects the language (Hindi) and never makes Bengali captions. We generate those once on a free
Colab GPU and ship them inside the app.

1. Fetch audio (laptop or Termux): `bash tools/fetch_audio.sh "<playlist url>" audio` and upload the folder to
   Google Drive at `MyDrive/golpokothon/audio/`.
2. Open `tools/colab/golpokothon_captions.ipynb` in Google Colab (T4 GPU). First run is a one-episode sample with two models.
3. Copy the resulting `<videoId>.bn.vtt` files into `app/src/main/assets/captions/` and run `bash tools/release.sh`.

The app uses them only when YouTube has no Bengali captions, shows an "AI CC" badge, and applies them to
episodes you already downloaded. `python3 tools/colab/test_shaping.py` tests the caption-shaping logic.
