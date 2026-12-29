<p align="center">
  <img src="public/brand/wubz-mark.svg" width="112" alt="WUBZ logo" />
</p>

<h1 align="center">WUBZ</h1>

<p align="center"><b>Music. Unlimited.</b><br />A free music player for the web, iPhone and Android, with a love for Nepali songs.</p>

<p align="center">
  <a href="https://wubz.anushrut.com.np/"><b>Open WUBZ</b></a> ·
  <a href="https://wubz.anushrut.com.np/android"><b>Download for Android</b></a> ·
  <a href="#on-your-iphone"><b>Put it on your iPhone</b></a>
</p>

<p align="center">
  <img src="docs/images/phone-dark.png" width="24%" alt="Home, on a phone in the dark look" />
  <img src="docs/images/app-sound.png" width="24%" alt="The equalizer in the Android app" />
  <img src="docs/images/app-opening.png" width="24%" alt="The animated logo when the Android app opens" />
</p>
<p align="center">
  <img src="docs/images/web.png" width="74%" alt="Settings on the website, in the light look" />
</p>

## What it does

- **Find anything.** Search the WUBZ catalog and YouTube in one place, or paste a YouTube link.
- **Discover.** New Nepali and Hindi songs, top songs in India and the world, and more like what you played.
- **Bring your playlists.** Paste a public Spotify link and its songs show up at once, in order (the first 100). Lists and CSV files work too.
- **Sing along.** Tap a line of the lyrics to go there. Nepali and Hindi are shown in Latin letters.
- **Remix.** Only the best part of each song, mixed non-stop. Your own playlists too.
- **Make it sound yours.** Any speed up to 2×, repeat a song or loop a part of it, and keep that for just one song.
- **Make it look yours.** Light or dark like your device, four themes, accent colors, glass, text size, and the logo in any two colors.

| | Website | Android app |
| --- | :---: | :---: |
| Search, playlists, lyrics, Remix | ✓ | ✓ |
| Speed, repeat and loop for each song | ✓ | ✓ |
| Your own music files | ✓ | |
| Plays with the screen off | your own files | ✓ |
| 10-band equalizer, bass, karaoke, 8D and more | | ✓ |
| Updates itself | ✓ | ✓ |

There are no accounts. Likes, playlists and history stay on your device, and you can back them up in Settings.

## On your iPhone

1. Open [WUBZ](https://wubz.anushrut.com.np/) in Safari and pick your logo color in **Settings → Look**.
2. Tap **Share → Add to Home Screen**.
3. For music with the screen locked, open **Library → Your music files** and add MP3 or M4A files from the Files app.

iPhones pause YouTube's player when the screen locks, and a website can't change that. Your own files are played by WUBZ
itself. They stay on your phone and are never uploaded.

## On Android

[Download the app](https://wubz.anushrut.com.np/android) (Android 8 or newer). It plays with the screen off, has the equalizer
and effects, and updates itself with one tap. The page also says what the app may do and has the file's fingerprint.

It is not on Google Play, and Google Play Protect may stop the install. In that case, keep Play Protect on and use the website.

## Run it

```bash
npm install
npm run dev     # http://localhost:3000
npm test
```

The website is Next.js and React; the app is Kotlin and Jetpack Compose. More in
[Running your own](docs/DEPLOY.md), [How it is built](docs/ARCHITECTURE.md), [Contributing](CONTRIBUTING.md)
and [Security](SECURITY.md).

<details>
<summary>Adding songs to the catalog</summary>

Add `[title, artist]` to the right list in `scripts/songs.mjs`, then run `node scripts/build-catalog.mjs`.
It finds YouTube uploads that may be embedded and the matching lyrics on LRCLIB.

</details>

## Music and copyright

WUBZ is a personal, experimental project, not connected to YouTube or Spotify. This repository holds song names
and YouTube video IDs, never audio. Music, lyrics and artwork belong to their owners.

The website plays songs in YouTube's own player. The Android app reads YouTube without its official player, which
YouTube's terms don't allow, so it is not on Google Play and may stop working at any time.

## License

The Android app (`android/`) is under the [GNU GPL v3](android/LICENSE), because it uses
[NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor). `public/voice-1.bin` is made from
[Spleeter](https://github.com/deezer/spleeter), under its [MIT license](docs/SPLEETER-LICENSE.txt). The rest has no license yet: you can read it,
but please ask before you reuse it.

Made by **Anushrut Ghimire**.
