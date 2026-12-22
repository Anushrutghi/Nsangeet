<p align="center">
  <img src="public/brand/wubz-mark.svg" width="96" alt="WUBZ logo" />
</p>

<h1 align="center">WUBZ</h1>

<p align="center"><b>Music. Unlimited.</b><br />A music player for the web and Android, with a love for Nepali songs.</p>

<p align="center">
  <a href="https://wubz.anushrut.com.np/"><b>Open WUBZ</b></a> ·
  <a href="https://wubz.anushrut.com.np/wubz.apk"><b>Download for Android</b></a> (8 or newer)
</p>

## What it does

- **Find anything.** Search the WUBZ catalog and YouTube in one place, or paste a YouTube link.
- **Bring your playlists.** Paste a public Spotify link and its songs show up at once, in order (the first 100). Lists and CSV files work too.
- **Make it sound yours.** Speed up to 2×, repeat a song or loop a part of it, and keep that for just one song.
- **Sing along.** Lyrics, with Nepali and Hindi in Latin letters too.
- **Remix.** Only the best part of each song, mixed non-stop.
- **Make it look yours.** Themes, accent colors, and screens that morph into each other.

| | Website | Android app |
| --- | :---: | :---: |
| Search, playlists, lyrics, Remix | ✓ | ✓ |
| Speed, repeat and loop for each song | ✓ | ✓ |
| Plays with the screen off | | ✓ |
| 10-band equalizer, bass, karaoke, 8D and more | | ✓ |
| Updates itself | ✓ | ✓ |

There are no accounts. Likes, playlists and history stay on your device, and you can back them up in Settings.

## Run it

```bash
npm install
npm run dev     # http://localhost:3000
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
[NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor). The rest has no license yet: you can read it,
but please ask before you reuse it.

Made by **Anushrut Ghimire**.
