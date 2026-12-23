# How WUBZ is built

There is no database and there are no accounts. Your likes, playlists, history and
settings are kept in the browser (or on the phone, in the Android app).

## Website (`app/`)

| File | Job |
| --- | --- |
| `lib/engine.ts` | The one player: two YouTube players that crossfade, the queue, shuffle, repeat, sleep timer and Remix |
| `lib/youtube.ts` | Loads YouTube's IFrame player |
| `lib/userdata.ts` | Likes, history, playlists, settings, backup and restore |
| `lib/outside.ts` | Asks this server for YouTube videos; optional Spotify sign-in |
| `lib/match.ts` | Decides when a catalog song or a video is the same song, reads lists, CSV files and links |
| `lib/importer.ts` | Turns a Spotify link or a list into a playlist, song by song, and goes on after a reload |
| `lib/files.ts`, `lib/tags.ts` | Your own music files: kept in the browser, played by the page itself, so they go on behind a locked screen |
| `lib/logo.ts`, `logo.png`, `app.webmanifest` | The logo in any two colors, for the tab and the home screen |
| `lib/shelves.ts` | New songs and charts on Discover |
| `lib/similar.ts` | Radio and Made for you |
| `lib/nav.ts`, `lib/pages.ts` | Page addresses that change without stopping the music |
| `api/youtube` | YouTube search and video details. Keeps the key private, caches, limits requests |
| `api/spotify` | Reads the songs of a public Spotify link |
| `api/lyrics` | Lyrics from LRCLIB |
| `data/catalog.json` | The songs: names, YouTube IDs and lyric timing. No audio |

A song is a `Track`. IDs that start with `yt-` are YouTube videos from outside the catalog,
and those that start with `file-` are your own files. Each deck in the engine uses YouTube's player or `FilePlayer`,
which have the same controls.

### `GET /api/youtube`

| Query | Answer |
| --- | --- |
| `?q=words` | `{ videos: [{ id, title, channel, duration }] }` |
| `?id=videoId` | The same, for one video. Works without a key |
| `?chart=india` or `world` | YouTube's own chart of top songs |
| `&bulk` | For imports: saves the key for people who search |

Errors come as `{ error, videos: [] }`, where `error` is `bad-request`,
`slow-down` (this visitor asks too often), `busy` (YouTube refuses this server for now) or
`unreachable`. Without a key, searches go out one after another, and stop for ten minutes
when YouTube says no.

### `GET /api/spotify?url=link`

`{ name, songs: [{ title, artist, seconds }], more, url }` for a public playlist, album or
song, or `{ error }`: `bad-link`, `not-found`, `empty` or `unreachable`. It reads Spotify's
public embed page, which holds at most 100 songs. The page is not an official API and can
change without notice.

## Movement

`lib/morph.ts` wraps page changes and the opening player in the browser's view transitions, so a
cover grows into its page. The Android app does the same with shared elements (`Modifier.morph`).

## Android app (`android/`)

Kotlin, Jetpack Compose and Media3. `PlaybackService.kt` is the player and runs without
the screen. `Dsp.kt` and `FxProcessor.kt` hold the equalizer and effects, and
`Settings.kt` keeps one sound for every song plus the songs that have their own.
`Video.kt` shows a song's video without sound, next to the audio from the service.
`Logo.kt` draws the logo and switches the home screen icon: the manifest has one entry for each ready color.
Backups (`Store.kt`, `lib/userdata.ts`) have one format, so they move between the app and the website.
