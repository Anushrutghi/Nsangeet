<img src="public/brand/wubz-mark.svg" width="96" alt="WUBZ logo" />

# WUBZ

### नेपाली · हिन्दी · English — a simple music player

**WUBZ** (formerly Nsangeet) is a simple web music player with 900+ songs, led by the all-time most played hits, with lyrics for most of them.

🎧 **Live:** https://nsangeet.vercel.app/

---

## ✨ Features

* **Home, Search and Library.** Filter by language, browse artists and playlists. Likes and recently played are saved on your device.
* **Player.** Queue, shuffle, repeat one, and a short fade into the next song.
* **Lyrics.** Synced where available. Nepali and Hindi lyrics are shown in Roman letters, with a ± control to fix the timing.
* **Backup videos.** If a song's video won't play, the next upload is tried.
* **Resume.** The song, position and queue are kept for next time.
* **Shortcuts.** `Space` play/pause · `←/→` seek 10 s · `N` next · `P` previous · `/` search

YouTube songs can't reliably play in the background from a website. The Android app in `android/` is being built for that.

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

## 🛠️ Tech Stack

* **Next.js**
* **TypeScript**
* **React**
* **YouTube IFrame API** (playback)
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

Pick a song and it keeps going. No clutter.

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

**Let the music play. 🇳🇵🇮🇳🌍🎵**
