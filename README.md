# Momenta Excitantia et Aura

*Hype moments and aura.* An offline Android music player for audio files already on your phone.

No streaming, no accounts, no network permission. It finds the music on your device and plays it reliably: in the background, with the screen off, over Bluetooth, and it gets out of the way when something else needs the speaker.

> **Status:** v1.2.1. Every v1 feature is in and the real-device checklist passed on a Galaxy A54; v1.1 adds Aura ranks, Encore, queue history and a weighted shuffle; v1.1.1 adds pictures for artists and playlists; v1.1.2 a smarter queue for songs played from search; v1.1.3 hardens tag editing's crash recovery; v1.2 lets listening on a PC count toward your Aura, and v1.2.1 lets several PCs share one folder. Download the APK from [Releases](https://github.com/Gativrek/momenta-excitantia-et-aura/releases).

## Features

- **Local library:** reads audio from the device's MediaStore (MP3, FLAC, M4A/AAC, OGG/Opus, WAV)
- **Browse** by song, album, artist and folder
- **Sorting:** order songs and playlists by name, artist, album, date added, length, time listened or last played, either way round. Each list remembers its own order
- **Library folders:** choose which folders count as music. Messaging apps (WhatsApp, Telegram and the like), voice recorders and ringtones start out left out
- **Search** across songs, albums and artists (ignores case and accents). Playing a song from the results queues the whole library: two songs that lean toward its album, two toward its artist, then the usual shuffle
- **Background playback** through a foreground media service, with lock-screen and notification controls
- **Bluetooth and headset buttons**, with track metadata on car and headset displays
- **Audio focus:** pauses for calls and other apps, ducks for navigation prompts
- **Pauses when headphones are unplugged** or Bluetooth disconnects
- **Playlists:** create, rename, reorder and delete
- **Smart playlists,** kept up to date from what you listen to: On repeat, Most played, Recently added, Forgotten favourites and Never played. They sit in a row at the top of Playlists, each with its own image. Save any of them as a normal playlist
- **Pictures for artists and playlists:** pick one from your phone (copied into the app, so it stays if the original goes). A playlist without one shows its first song's cover
- **Queue:** shuffle, repeat (off/all/one), reorder and remove upcoming tracks, and scroll up to see what already played
- **Shuffle that remembers:** songs you haven't heard in a while tend to come up first, while every song still plays once
- **Encore:** one tap next to the bolt and the song plays once more before the queue moves on
- **A proper entrance:** the logo glides from the launch screen to its place beside the tab name while your songs fly up into the list
- **A cover that follows the queue:** on Now Playing the cover slides out as the next song slides in (and back the other way). Drag it right to left to skip, left to right to go back
- **Sharp covers:** large covers are read straight from the picture embedded in the file, at full size
- **Home-screen widget:** the cover, the song, previous, play/pause, next and the Moment bolt, and it starts playback even with the app closed
- **Gapless playback**
- **Sleep timer**
- **Restores your queue and position** after the app is killed or the phone reboots
- **Themes:** ten built-in looks, each with its own vector pattern, and every color, pattern, glow and corner style editable live. Text stays readable whatever colors you pick
- **Tag editing:** fix a song's title, artist, album or album artist, or rename a whole album at once. Changes are written into the files (MP3, FLAC, M4A, OGG/Opus), so other apps and your PC see them too
- **Moments:** tap the bolt when a song hits and Momenta saves that part. Fine-tune each Moment to the tenth of a second, give it a name and a run-up, and an optional volume boost of up to +50%. While a Moment plays the cover rises into a heavenly light, the title catches fire and the theme's pattern lights up. Jump straight to a song's Moment from any list. Chill mode turns it all off for studying
- **Your Moments and the reel:** every Moment in one list, and a reel that plays only the Moments, one after another, fading from each to the next. Replay the same part twice and Momenta offers to make it a Moment
- **Moment clips:** give a Moment a video from your phone and it plays silently while the Moment hits, in the cover (which takes the clip's shape, wide or tall) or behind the whole app
- **Album and song themes:** pin a theme to an album, or to a single song, and the whole app wears it while that plays. A song's own theme wins over its album's
- **Liner notes:** a private note on a song or album, shown softly on Now Playing
- **Listening history,** kept on the phone and nowhere else, unless you turn on listening on your PC
- **Your Aura:** a rank you earn each month by minutes listened, each with its own emblem, from Static up to The Aura Farmer at 40 hours, back to Static on the 1st (stay there over a week and you're Larper Larry). Below it, what your listening says about you, worked out on the phone: past months' ranks and eras, time in hype inside your Moments, your most played songs and artists, and what played on this day in earlier years. Share it as a full-HD card drawn in your own theme, through the share sheet, with no internet involved

- **Listening on your PC** (off until you pick a folder, at the bottom of Your Aura): Momenta writes your library, theme, playlists, Moments and listening history to a folder of your choice, and counts what the PC player writes back. The app still has no internet access: a sync tool you choose, such as Syncthing, carries the folder

### On the PC

`desktop/` is a Windows player for the same music, in your phone's theme. It is early and there is no download yet; run it with `./gradlew :desktop:run`. It needs a copy of the phone's music folder and the folder above. Closing the window while music plays leaves it playing in the tray; right-click its icon there and choose Exit to quit. With nothing playing, closing the window quits.

## Tech stack

| Concern | Choice |
|---|---|
| Language | Kotlin |
| UI | Jetpack Compose + Material 3, Lifecycle ViewModel |
| Navigation | Navigation Compose |
| Playback | Jetpack Media3 (ExoPlayer + MediaSessionService) |
| Library source | Android MediaStore |
| Persistence | Room (playlists, listening history, Moments), DataStore (settings, sort orders and playback state) |
| Async | Kotlin Coroutines + Flow |
| Images | Coil 3 (core only, no network module) |
| DI | Manual (constructor injection via an `AppContainer`) |
| Build | Gradle (Kotlin DSL) + version catalog, ktlint, Android lint |

## Requirements

- Android 8.0 (API 26) or newer
- To build: Android Studio (latest stable), JDK 17+

## Building

```bash
git clone https://github.com/Gativrek/momenta-excitantia-et-aura.git
cd momenta-excitantia-et-aura
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/
```

Release builds are signed from a local `keystore.properties` in the project root (gitignored) or from environment variables of the same names: `MOMENTA_KEYSTORE`, `MOMENTA_KEYSTORE_PASSWORD`, `MOMENTA_KEY_ALIAS`, `MOMENTA_KEY_PASSWORD`. Without them, `./gradlew assembleRelease` refuses to build (see below).

### Releasing

Releases are tracked by [Obtainium](https://github.com/ImranR98/Obtainium), which installs each new GitHub release over the old one. That only works if every release raises both `versionName` and `versionCode` in `app/build.gradle.kts`, is tagged `v` plus the versionName (e.g. `v1.2.1`), has one signed APK attached, and is signed with the same key (certificate SHA-256 `e0daa244…98ad2c`). `./gradlew assembleRelease` runs `checkRelease` first and stops with the reason if any of that would break: a version not higher than the last tag, a rebuild of a released tag with uncommitted changes, or a missing or different key. Debug builds, tests and lint don't run it. Run it on its own with `./gradlew checkRelease`.

1. Raise `versionName` and `versionCode`, then `./gradlew assembleRelease`
2. Commit, then `git tag -a v1.2.1 -m "Momenta v1.2.1"` and push the commit and the tag
3. `gh release create v1.2.1 momenta-v1.2.1.apk`, with the APK from `app/build/outputs/apk/release/` renamed

## Permissions

| Permission | Why |
|---|---|
| `READ_MEDIA_AUDIO` (Android 13+) / `READ_EXTERNAL_STORAGE` (12 and below) | Read your music library |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Keep playing in the background |
| `POST_NOTIFICATIONS` (Android 13+) | Playback notification (optional; media controls still work without it) |
| `WAKE_LOCK` | Keep playing with the screen off |
| `WRITE_EXTERNAL_STORAGE` (Android 10 and below only) | Save tag edits into your files. On Android 11+ the system asks per edit instead |

There is no `INTERNET` permission. Nothing leaves your phone unless you pick a folder for listening on your PC and share that folder yourself.

## License

[MIT](LICENSE) © Gabriel Vieira
