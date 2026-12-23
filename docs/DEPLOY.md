# Running your own WUBZ

You need Node 20.9 or newer (22.18 or newer to run the tests).

```bash
npm install
cp .env.example .env.local   # optional keys, explained in the file
npm run build
npm start                    # http://localhost:3000
```

On Vercel: import the repository and add the same variables under Settings → Environment
Variables. Redeploy after changing `NEXT_PUBLIC_SPOTIFY_CLIENT_ID`, because it is built in.

Search and Spotify links work without any variable, but unofficially: they read the public
YouTube and Spotify pages, which their terms don't allow for, and either can block a server.
Shared hosting addresses are blocked sooner than a home connection, so a live site should
have `YOUTUBE_API_KEY`.

YouTube gives each key 10,000 units a day for free, and one search costs about 100. Request
limits and caches are kept in memory per server, so a busy site needs a shared store.

With `NEXT_PUBLIC_SPOTIFY_CLIENT_ID` people can also sign in to Spotify. It only returns the songs of playlists that the signed-in person owns, and a new
Spotify app works for a small number of people that you add by hand.

## Android

Install JDK 21 and the Android SDK, then:

```bash
cd android
./gradlew testDebugUnitTest assembleRelease
```

The APK is written to `android/app/build/outputs/apk/release/`. It is signed with a test key,
which is fine for your own phone. Android only installs an update that is signed with the same
key as the app it replaces, so use your own permanent key if you share your version, and never
commit it.

The website offers the app in Settings as `public/wubz.apk`, with its version in
`public/app.json` together with its SHA-256 fingerprint (`shasum -a 256 public/wubz.apk`). The app
reads that file when it opens, offers a newer version, and only installs a file with that fingerprint. Your own
version should ask your own website: change `UPDATES` in `android/app/build.gradle.kts` and
`SITE` in `AppModel.kt`.
