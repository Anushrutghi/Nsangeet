<img src="public/brand/wubz-mark.svg" width="96" alt="WUBZ logo" />

# WUBZ

**Music. Unlimited.** An open music player for the web, with an Android app.

🎧 **Live:** https://wubz.anushrut.com.np/

## Features

* **Home and Discover.** The 100 most played songs, Nepali, Hindi and global hits, hidden gems, artist and song radio, and picks based on what you play.
* **Search.** Songs, artists and playlists on WUBZ, plus YouTube. Paste any YouTube link to play it.
* **Playlists.** Create, reorder, sort, share and duplicate. Paste a public Spotify link and it becomes your playlist (first 100 songs), or import a list or CSV file.
* **Player.** Queue, shuffle, repeat, crossfade, speed, sleep timer, video, lyrics, and playlist switching without leaving the player.
* **Your sound for each song.** Speed up to 2×, play a song more times, or loop the part you like. WUBZ can remember it for one song.
* **Remix.** Only the best part of each song, mixed non-stop.
* **Android app.** The same pages and playlists as the website, and it keeps playing with the screen off. Its Sound tab adds a 10-band equalizer, bass, karaoke, 8D and other effects. Download it in Settings.
* **Settings.** Themes and accent colors, playback, privacy, backup and restore, keyboard shortcuts.

Likes, playlists and history stay on your device. There are no accounts.

WUBZ holds song names and YouTube video IDs, never audio. On the website, songs play in YouTube's own player, so phones pause them when the browser is in the background, and an equalizer isn't possible there.

## Run it

```bash
npm install
npm run dev     # http://localhost:3000
npm test
```

[Deploying and keys](docs/DEPLOY.md) · [Architecture](docs/ARCHITECTURE.md) · [Contributing](CONTRIBUTING.md) · [Security](SECURITY.md)

## 🎨 Brand

**WUBZ**, named after the "wub-wub" of a bass drop. The logo is a sound wave falling from a bar, with the bars wobbling like bass. The bar is a nod to the Devanagari headline (शिरोरेखा). The gradient runs from laligurans red to saffron. Files are in `public/brand/` (`wubz-mark.svg` app icon, `wubz-square.svg` full-bleed version, `wubz-glyph.svg` single-colour glyph).

## 🎵 The catalog

`app/data/catalog.json` is generated from the seed list in `scripts/songs.mjs`:

```bash
node scripts/build-catalog.mjs          # resolves only new songs
node scripts/build-catalog.mjs --fresh  # re-resolve everything
```

For each song, the script finds up to 3 embeddable YouTube uploads (checked with oEmbed) and the best-matching LRCLIB lyrics record. To add songs, append `[title, artist]` to the right language list and run the script again.

## ⚠️ Copyright & Music

WUBZ is a personal/experimental project created for educational and entertainment purposes.

Music, lyrics, artwork, and other copyrighted materials belong to their respective owners and artists.

This project does not claim ownership of the original music or lyrics.

## 👨‍💻 Author

**Anushrut Ghimire**

