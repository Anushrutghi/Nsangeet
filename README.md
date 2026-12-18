<img src="public/brand/wubz-mark.svg" width="96" alt="WUBZ logo" />

# WUBZ

### नेपाली · हिन्दी · English — a web DJ player

**WUBZ** (formerly Nsangeet) is a two-deck DJ player for the web, with 450+ top hits in Nepali, Hindi and English. Every track is tagged with its artist and language and comes with lyrics. Most tracks have karaoke-synced lyrics.

🎧 **Live:** https://nsangeet.vercel.app/

---

## ✨ Features

* 🎨 **App-style player.** Home, Search, Remix, BG Play, Library and DJ tabs in a floating dock. The home page has Quick picks, language carousels and artist pages. A mini-player opens a full-screen player with Up next, Lyrics and Related tabs, and the whole app re-tints itself to match each song's artwork. Liked songs and recently played are saved on your device.
* 🎚️ **Two decks + crossfader.** Deck A and Deck B, each with spinning vinyl, waveform seek, a volume fader and tempo control. An equal-power crossfader blends them.
* 🔁 **AutoMix.** The next track loads silently on the idle deck about 45 seconds early, then crossfades in before the current song ends. You can set the fade to CUT, 4, 8, 12 or 16 seconds. It works like a non-stop radio.
* ⚡ **Auto Remix.** A full-screen party that drops each song on its hook, with an animated background picked from the song's title and words.
* 🎯 **Hot cues.** Each deck has 4 cue points: click to set, click again to jump, right-click to clear.
* 🎤 **Synced lyrics.** Karaoke-highlighted lyrics follow the deck that's on air. Nepali, Hindi and Punjabi lyrics are shown in Roman letters. If the timing is off, you can shift it with the ± sync nudge.
* 🔎 **Library.** Filter by language (नेपाली / हिन्दी / English) or by artist, and search instantly. Each song can be mixed in, loaded to deck A or B, or added to the queue.
* 📋 **Queue.** Reorder or remove songs. AutoMix plays the queue first, then carries on through your current library view. Shuffle is available.
* ⚡ **No lag.** YouTube video IDs and LRCLIB lyric IDs are resolved ahead of time, so nothing is searched while you play. Lyrics for both decks load in advance, and every song has backup videos in case one won't play.
* 💾 **Resume.** Both decks, their positions, the queue and your settings are saved, so you pick up where you left off.
* ⌨️ **Shortcuts.** `Space` play/pause · `M` mix · `←/→` crossfader · `A` AutoMix · `S` shuffle · `N` next · `1–4` hot cues · `/` search
* 📱 **PWA plus lock-screen controls** through the Media Session API.

---

## 🎨 Brand

**WUBZ**, named after the "wub-wub" of a bass drop. The logo is a sound wave falling from a bar, with the bars wobbling like bass. The bar is a nod to the Devanagari headline (शिरोरेखा). The gradient runs from laligurans red to saffron. Files are in `public/brand/` (`wubz-mark.svg` app icon, `wubz-square.svg` full-bleed version, `wubz-glyph.svg` single-colour glyph).

## 🎵 The catalog

`app/data/catalog.json` is generated from the seed list in `scripts/songs.mjs`:

```bash
node scripts/build-catalog.mjs          # resolves only new songs
node scripts/build-catalog.mjs --fresh  # re-resolve everything
```

For each song, the script finds up to 3 embeddable YouTube uploads (checked with oEmbed) and the best-matching LRCLIB lyrics record. To add songs, append `[title, artist]` to the right language list and run the script again.

---

## 🎧 Background Play

The **BG Play** tab plays real audio files, so the music carries on when the app is minimized or the phone is locked. The YouTube decks can't do this reliably.

* **Jamendo** (Creative Commons): set `JAMENDO_CLIENT_ID` in `.env.local` and in Vercel. Free for non-commercial use.
* **Artist-approved songs:** put the MP3 in `public/music/` and add an entry to `app/data/approved.json`. Only add songs you have written permission to stream.

```json
[{ "id": "own-1", "title": "Song", "artist": "Artist", "image": "/music/song.jpg", "audio": "/music/song.mp3", "duration": 215, "link": "https://artist.example" }]
```

---

## 🛠️ Tech Stack

* **Next.js**
* **TypeScript**
* **React**
* **YouTube IFrame API** (audio decks)
* **LRCLIB** (synced lyrics)
* **CSS**
* **Progressive Web App (PWA)**
* **Vercel**

---

## 📂 Project Structure

```text
Nsangeet/
├── app/
├── public/
├── .github/
├── package.json
├── next.config.ts
├── tsconfig.json
└── README.md
```

---

## 🚀 Getting Started

Clone the repository:

```bash
git clone https://github.com/Anushrutghi/Nsangeet.git
cd Nsangeet
```

Install dependencies:

```bash
npm install
```

Run the development server:

```bash
npm run dev
```

Open:

```text
http://localhost:3000
```

---

## 🎨 The Idea

Most music platforms are designed around searching, playlists, and constantly choosing what to play next.

WUBZ takes a simpler approach:

> **Press play. Let AutoMix keep the floor moving — or grab the crossfader yourself.**

It started as a cozy Nepali radio and grew into a DJ booth: the same always-on feeling, now with two decks, three languages and live mixing.

---

## 📱 PWA

WUBZ can be installed as an application on supported devices.

This allows the experience to feel more like a native music app while still being delivered through the web.

---

## ⚠️ Copyright & Music

WUBZ is a personal/experimental project created for educational and entertainment purposes.

Music, lyrics, artwork, and other copyrighted materials belong to their respective owners and artists.

This project does not claim ownership of the original music or lyrics.

---

## 🌐 Live Demo

🎧 **Listen to WUBZ:**
https://nsangeet.vercel.app/

---

## 👨‍💻 Author

**Anushrut Ghimire**

Built with ❤️ for Nepali music.

---

## ⭐ Support

If you like the project, consider giving the repository a ⭐ on GitHub.

**Load a deck. Drop the fader. Let the music play. 🇳🇵🇮🇳🌍🎵**
