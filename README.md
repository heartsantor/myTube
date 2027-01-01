<div align="center">

# myTube

**A free, open-source YouTube client for Android phones, tablets and Android TV.**<br>
Written in native Kotlin. No account, no tracking, and everything you save stays on your device.

[![License: GPL v3](https://img.shields.io/badge/license-GPL--3.0-blue.svg)](LICENSE)
![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF.svg?logo=kotlin&logoColor=white)
![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B-3DDC84.svg?logo=android&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4.svg)

<img src="docs/screenshots/player.jpg" alt="Full-screen player with seek preview, colored segments and subtitles" width="720">

</div>

## Features

**Watch**
- Everything YouTube offers the device: up to 4K/8K, 60 fps, HDR, AV1, VP9 and H.264, with separate quality for Wi-Fi and mobile data
- Quality, speed (0.25× to 4×), pitch, audio track and captions change without reloading the video. Captions can be translated, and they come by themselves while the sound is off
- Seek bar with pictures, chapters, the most replayed parts and colored segments
- Pinch to fill the screen or zoom in up to 8 times, double tap to jump, hold for double speed
- Live streams with chat and replay of the chat, planned streams with a countdown and a reminder
- Comments with replies and search, transcripts, channel posts, Shorts
- Keep listening with the screen off, picture-in-picture, a small player while you browse, and a sound-only mode that saves data
- Queue, endless mixes, repeat, sleep timer, autoplay
- [SponsorBlock](https://sponsor.ajay.app): skip, ask or ignore, set separately for each of nine kinds of segments and for single channels, with undo and a jump to the highlight

**Find**
- A home page that learns on the device from what you watch, with topics of your own
- Search by voice or text, with filters for length, date, kind and what you have not watched yet
- Hide channels, videos, words, Shorts, or videos that are too short or too long. Restricted mode for shared devices
- YouTube links from other apps open here: videos, channels, playlists, posts, hashtags and searches

**Keep it yours**
- History with resume, subscriptions with groups and a feed, playlists, likes, *Watch later* and saved moments, all in a local database
- Notifications for new videos, per channel, with quiet hours or as one summary a day
- Incognito, app lock, time watched, reminders for breaks and bedtime
- Backup to a single file, also automatically, and restore on any device
- Bring subscriptions, playlists and history over from Google Takeout, NewPipe, FreeTube or LibreTube

**On every screen**
- One app for phone, tablet and TV, with a layout made for touch and one for the remote
- Widget to continue watching, Android Auto, lock screen and headset buttons
- Light, dark and black (OLED) themes. English and Bangla

The [full list of features](docs/FEATURES.md) also says what is not there yet.

<table>
  <tr>
    <td><img src="docs/screenshots/queue.jpg" alt="Video with its queue" width="200"></td>
    <td><img src="docs/screenshots/playlist.jpg" alt="A playlist" width="200"></td>
    <td><img src="docs/screenshots/library.jpg" alt="Own library" width="200"></td>
    <td><img src="docs/screenshots/sponsorblock.jpg" alt="SponsorBlock settings" width="200"></td>
  </tr>
</table>

<img src="docs/screenshots/tv.jpg" alt="Android TV layout with remote focus" width="720">

## Install

There are no ready-made downloads yet, so build it yourself. You need JDK 17 or newer and the Android SDK; [Android Studio](https://developer.android.com/studio) brings both.

```bash
git clone https://github.com/heartsantor/myTube.git
cd myTube
./gradlew assembleRelease
adb install app/build/outputs/apk/release/app-release.apk
```

This is the small, fast build (about 5.5 MB), signed with the debug key of your computer. To sign with your own key, create `keystore.properties` in the project folder with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`.

`./gradlew installDebug` installs the version for development. It is slower, and a separate app with its own data; a backup file moves the library from one to the other.

**Opening YouTube links:** from Android 12 on, allow it once in the app's settings under *General*, or in Android's settings under *Open by default* → *Add link*.

## Controls

| | Touch | TV remote |
|---|---|---|
| Show controls | Tap | Up or Down |
| Play / pause | Button | OK |
| Jump back / forward | Double tap left / right | Left / Right (presses add up) |
| Jump to a tenth of the video | – | 0 to 9 |
| Next / previous video | Buttons | Channel keys, or the media keys |
| Double speed (can be changed) | Hold | – |
| Zoom | Pinch | – |
| Next / previous chapter | Double tap with two fingers | – |
| Brightness / volume | Swipe up or down on the left / right | – |
| Video menu | ⋮ on the card, or hold | Hold OK, or Menu |

## Privacy

myTube has no server, no analytics and no account. It talks to:

- **YouTube**, for videos, search, comments and pictures. YouTube sees your IP address, as with any visit.
- **SponsorBlock**, for segments. Only the first four characters of the video ID's SHA-256 hash are sent, which many videos share. You can turn this off.
- **DeArrow** and **Return YouTube Dislike**, only after you have switched them on: for calmer titles and the number of dislikes. DeArrow is asked like SponsorBlock; the other one learns which videos you open.

Android's cloud backup is switched off for the app, so your library leaves the device only in backup files you create, or when you set up a new phone directly from the old one.

## How it works

```
app/src/main/kotlin/io/github/heartsantor/mytube/
├── data/
│   ├── remote/     YouTube through NewPipeExtractor and own requests, SponsorBlock, DeArrow
│   ├── local/      Room database: history, subscriptions, playlists
│   ├── feed/       Home feed and topics
│   ├── settings/   One serializable Settings object in DataStore
│   └── backup/     Export, restore and imports
├── player/         Playback controller, media service, DASH manifest builder
├── notify/         New videos, summaries and reminders
├── widget/         Home screen widget
├── model/          Plain data classes and link parsing
└── ui/             Compose screens, one folder each
```

- YouTube delivers picture, sound and subtitles as separate streams. `DashManifest` describes all of them in one manifest, so ExoPlayer can adapt to the connection and switch tracks without interruption. When YouTube refuses the separate streams, the app goes on with the joined one (HLS) that came with the same answer.
- `PlaybackController` owns the player and outlives the screens, so a video keeps playing while you browse.
- Stream links expire after a few hours. When that happens the controller asks for new ones and continues at the same position.

Built with Jetpack Compose, Media3 (ExoPlayer), Room, DataStore, WorkManager, Coroutines, OkHttp, Coil and [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor).

## Development

```bash
./gradlew testDebugUnitTest          # unit tests, offline
./gradlew testDebugUnitTest -Plive   # also checks the real YouTube and SponsorBlock
./gradlew lintDebug
```

The `benchmark` module measures the start and scrolling, and records the profile that lets Android compile the important code in advance. On an emulator on an Apple M-series Mac, the optimized build draws its first picture about 0.18 s after a cold start and shows its content after 0.26 s; 99 % of the frames while scrolling take less than 9 ms.

When YouTube changes something and videos stop loading, run the live tests first: they show which part broke. Most of the time the fix is a newer `newpipe-extractor` version in `gradle/libs.versions.toml`.

Contributions are welcome. For anything bigger than a fix, please open an issue first so we can agree on the approach. Keep the two principles of the project in mind: no account, and no data leaves the device without the user asking for it.

## Known limits

- Videos that need a login do not play: age-restricted, private and members-only ones.
- YouTube sometimes refuses anonymous requests from an IP address for a while ("confirm you're not a bot"). The app says so; waiting or switching networks helps.
- Videos cannot be downloaded.
- There is no casting from a phone to the TV.
- Likes, subscriptions and comments cannot be sent to YouTube, because that needs an account.

**Ideas for later:** profiles for several people, a child mode, an update check, the phone as a remote for the TV, more languages. The [feature list](docs/FEATURES.md) has the rest.

## Credits

- [SmartTube](https://github.com/yuliskov/SmartTube) showed how good a YouTube app for TV can be, and inspired the feature set. No code was taken from it.
- [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) does the hard work of reading YouTube.
- [SponsorBlock](https://sponsor.ajay.app) and its community provide the segments (data under [CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/)).
- The screenshots show open movies by the [Blender Foundation](https://studio.blender.org/films/), licensed under CC BY.

## License

[GNU General Public License v3.0](LICENSE). You may use, change and share myTube; if you distribute a changed version, its source has to stay open under the same license.

## Disclaimer

myTube is an independent project. It is not affiliated with, endorsed by or sponsored by YouTube or Google, and all trademarks belong to their owners. Using a third-party client may go against YouTube's Terms of Service; you use it at your own responsibility.
