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
- Adaptive playback with everything YouTube offers the device: up to 4K/8K, 60 fps, HDR, AV1, VP9 and H.264
- Change quality, speed (0.25× to 3×), audio track and subtitles without reloading the video
- [SponsorBlock](https://sponsor.ajay.app): skip, ask or ignore, set separately for each of eight kinds of segments, with undo
- Seek bar with picture previews, chapters and colored segments
- Live streams with live chat, comments with replies, related videos
- Picture-in-picture, background audio with media notification, and an audio-only mode that saves data
- Queue, repeat, sleep timer, autoplay and a playback details overlay
- Opens YouTube links from other apps, or anything you share to it

**Keep it yours**
- Watch history with resume, subscriptions with a feed, playlists, *Watch later* and recent searches, all in a local database
- *For you* suggestions worked out on the device from what you watched
- Backup to a single JSON file and restore on any device
- Bring your subscriptions over from Google Takeout (`subscriptions.csv`) or NewPipe
- Hide channels, Shorts or videos you have already watched

**On every screen**
- One app for touch and for a TV remote, with a layout made for each
- Light, dark and black (OLED) themes

<table>
  <tr>
    <td><img src="docs/screenshots/playlist.jpg" alt="A playlist" width="230"></td>
    <td><img src="docs/screenshots/library.jpg" alt="Library" width="230"></td>
    <td><img src="docs/screenshots/sponsorblock.jpg" alt="SponsorBlock settings" width="230"></td>
  </tr>
</table>

<img src="docs/screenshots/tv.jpg" alt="Android TV layout with remote focus" width="720">

## Install

There are no ready-made downloads yet, so build it yourself. You need JDK 17 or newer and the Android SDK; [Android Studio](https://developer.android.com/studio) brings both.

```bash
git clone https://github.com/heartsantor/myTube.git
cd myTube
./gradlew installDebug
```

`installDebug` puts the app on the connected phone, TV or emulator. To get just the APK, run `./gradlew assembleDebug` and look in `app/build/outputs/apk/debug/`.

`./gradlew assembleRelease` makes the small, optimized build (under 5 MB). It is unsigned; [sign it with your own key](https://developer.android.com/studio/publish/app-signing) before installing it.

## Controls

| | Touch | TV remote |
|---|---|---|
| Show controls | Tap | Up or Down |
| Play / pause | Button | OK |
| Jump back / forward | Double tap left / right | Left / Right (presses add up) |
| Double speed | Hold | – |
| Brightness / volume | Swipe up or down on the left / right | – |
| Video menu | ⋮ on the card, or hold | Hold OK, or Menu |

## Privacy

myTube has no server, no analytics and no account. It talks to:

- **YouTube**, for videos, search, comments and pictures. YouTube sees your IP address, as with any visit.
- **SponsorBlock**, for segments. Only the first four characters of the video ID's SHA-256 hash are sent, which many videos share. You can turn this off.

Android's cloud backup is switched off for the app, so your library leaves the device only in backup files you create.

## How it works

```
app/src/main/kotlin/io/github/heartsantor/mytube/
├── data/
│   ├── remote/     YouTube through NewPipeExtractor, SponsorBlock
│   ├── local/      Room database: history, subscriptions, playlists
│   ├── settings/   One serializable Settings object in DataStore
│   └── backup/     Export, restore and imports
├── player/         Playback controller, media service, DASH manifest builder
├── model/          Plain data classes and link parsing
└── ui/             Compose screens, one folder each
```

- YouTube delivers picture, sound and subtitles as separate streams. `DashManifest` describes all of them in one manifest, so ExoPlayer can adapt to the connection and switch tracks without interruption.
- `PlaybackController` owns the player and outlives the screens, so a video keeps playing while you browse.
- Stream links expire after a few hours. When that happens the controller asks for new ones and continues at the same position.

Built with Jetpack Compose, Media3 (ExoPlayer), Room, DataStore, Coroutines, OkHttp, Coil and [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor).

## Development

```bash
./gradlew testDebugUnitTest          # unit tests, offline
./gradlew testDebugUnitTest -Plive   # also checks the real YouTube and SponsorBlock
./gradlew lintDebug
```

When YouTube changes something and videos stop loading, run the live tests first: they show which part broke. Most of the time the fix is a newer `newpipe-extractor` version in `gradle/libs.versions.toml`.

Contributions are welcome. For anything bigger than a fix, please open an issue first so we can agree on the approach. Keep the two principles of the project in mind: no account, and no data leaves the device without the user asking for it.

## Known limits

- Videos that need a login do not play: age-restricted, private and members-only ones.
- YouTube sometimes refuses anonymous requests from an IP address for a while ("confirm you're not a bot"). The app says so; waiting or switching networks helps.
- Videos cannot be downloaded.
- There is no casting from a phone to the TV yet.

**Ideas for later:** casting and remote control from the phone, DeArrow titles and thumbnails, an update check, more languages.

## Credits

- [SmartTube](https://github.com/yuliskov/SmartTube) showed how good a YouTube app for TV can be, and inspired the feature set. No code was taken from it.
- [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) does the hard work of reading YouTube.
- [SponsorBlock](https://sponsor.ajay.app) and its community provide the segments (data under [CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/)).
- The screenshots show open movies by the [Blender Foundation](https://studio.blender.org/films/), licensed under CC BY.

## License

[GNU General Public License v3.0](LICENSE). You may use, change and share myTube; if you distribute a changed version, its source has to stay open under the same license.

## Disclaimer

myTube is an independent project. It is not affiliated with, endorsed by or sponsored by YouTube or Google, and all trademarks belong to their owners. Using a third-party client may go against YouTube's Terms of Service; you use it at your own responsibility.
