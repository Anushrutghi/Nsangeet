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
| `lib/reorder.ts`, `components/Sortable.tsx` | Holding, dragging and swiping songs in playlists and the queue |
| `lib/importer.ts` | Turns a Spotify link or a list into a playlist, song by song, and goes on after a reload |
| `lib/files.ts`, `lib/tags.ts` | Your own music files: kept in the browser, played by the page itself, so they go on behind a locked screen |
| `lib/logo.ts`, `logo.png`, `app.webmanifest` | The logo in any two colors, for the tab and the home screen |
| `lib/timing.ts`, `lib/useActiveLine.ts` | Which lyric line is on, and a timer that wakes up exactly when the next one is due |
| `lib/device.ts` | Spots weak devices: they get the solid look instead of glass, and simpler movement |
| `lib/limit.ts` | Request limits and the short-lived cache of the `api` routes |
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
cover grows into its page. Weak devices skip that, because it runs on the same thread as everything else. The Android app does the same with shared elements (`Modifier.morph`).

## Android app (`android/`)

Kotlin, Jetpack Compose and Media3. `PlaybackService.kt` is the player and runs without
the screen. `FxProcessor.kt` puts the sound together: `Dsp.kt` has the equalizer and limiter, `VoiceRemover.kt` karaoke,
`Places.kt` 8D and the concert hall, `Characters.kt` lo-fi, radio and under water, and `Tempo.kt` speed and pitch.
`Settings.kt` keeps one sound for every song plus the songs that have their own.
`Video.kt` shows a song's video without sound, next to the audio from the service, and `FullScreen.kt` puts it on the whole screen.
`Logo.kt` draws the logo and switches the home screen icon: the manifest has one entry for each ready color.
Backups (`Store.kt`, `lib/userdata.ts`) have one format, so they move between the app and the website.
`Device.kt` asks for the screen's fastest refresh rate and spots weak phones, where glass starts off.

Effects fade in over about 30 ms, on blocks of 32 sounds, so changes never click. Equalizer bands overlap, so
`Curve` works out filter strengths that together give what the sliders show. `BassGuard` turns down only the bass when it
gets too strong, before the limiter would turn down the whole song. Saved sounds have a `version`: when a preset or effect
is changed, keep its old values in `Settings.kt`, so that songs saved with it move on to the new one. `Levels` only measures while
moving bars are on screen.

Karaoke knows voices by their sound. `VoiceFinding.kt` reads the song about 45 s ahead of the player and `VoiceNet.kt` runs the voice half of
[Spleeter](https://github.com/deezer/spleeter) on it, in plain Kotlin. The result is a `VoiceMap`: how much of each pitch is voice at each moment.
`VoiceRemover.kt` takes that much out. Until the map is there, or when a phone is too slow for it, it takes out what both ears share, except the bass and drums.
The app fetches the network once, when karaoke is first used, from `public/voice-1.bin` (10 MB, made by `scripts/build-voice.py`). So the website
must have that file before an app that asks for it is released. Songs are cached in parts of 512 KB, so both readers share one download.

The sound always leads. `Follower` runs the picture a little faster or slower to stay with it, and jumps only when it is far off.
The picture comes from the upload that the sound was loaded from (`Extras.picture`), never just the first ID. About half of all songs are
uploads that only show an album cover. While videos are on, `Clips.kt` finds their music videos and `PlaybackService` plays the song
from there, sound and all, because two uploads of one song never line up. The queue, history and likes keep the song's own upload.

`SwipeCover.kt` keeps the covers in one endless row. A cover never changes its place, so an animation goes on
through any number of song changes. Objects in a static `CompositionLocal` must be remembered: a new one builds
every screen again. `Problems.kt` keeps the last crash on the phone, to share from Settings.

The release build is shrunk by R8. The YouTube library and its JavaScript engine look things up by name:
what they need is in `app/keep.pro`. If YouTube stops working only in the release build, look there first.

## Lyrics timing

Both players use the same rules. A line lights up 0.1 s early. "exact" timing in the catalog was checked against
one video, so it only counts when the video that plays is within 3 s of that length. The − and + buttons move
the words of one song by 0.1 s, and are kept in `nudges` in backups.
