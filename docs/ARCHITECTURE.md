# How WUBZ is built

There is no database and there are no accounts. Your likes, playlists, history and
settings are kept in the browser (or on the phone, in the Android app).

## Website (`app/`)

| File | Job |
| --- | --- |
| `lib/engine.ts` | The one player: two YouTube players that crossfade, the queue, shuffle, repeat, sleep timer and Remix |
| `lib/youtube.ts` | Loads YouTube's IFrame player |
| `lib/userdata.ts` | Likes, history, playlists, settings, backup and restore |
| `lib/outside.ts` | YouTube search and Spotify import (official APIs) |
| `lib/match.ts` | Matches song names to the catalog, reads lists, CSV files and links |
| `lib/similar.ts` | Radio and Made for you |
| `lib/nav.ts`, `lib/pages.ts` | Page addresses that change without stopping the music |
| `api/youtube` | YouTube search and video details. Keeps the key private, caches, limits requests |
| `api/lyrics` | Lyrics from LRCLIB |
| `data/catalog.json` | The songs: names, YouTube IDs and lyric timing. No audio |

A song is a `Track`. IDs that start with `yt-` are YouTube videos from outside the catalog.

### `GET /api/youtube`

| Query | Answer |
| --- | --- |
| `?status` | `{ search: boolean }`: is search set up? |
| `?q=words` | `{ videos: [{ id, title, channel, duration }] }` |
| `?id=videoId` | The same, for one video. Works without a key |

Errors come as `{ error, videos: [] }`, where `error` is `bad-request`, `not-configured`,
`slow-down`, `quota` or `unreachable`.

## Android app (`android/`)

Kotlin, Jetpack Compose and Media3. `PlaybackService.kt` is the player and runs without
the screen. `Dsp.kt` and `FxProcessor.kt` hold the equalizer and effects.
