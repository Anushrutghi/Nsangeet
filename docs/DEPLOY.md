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

The APK is written to `android/app/build/outputs/apk/release/`. With the
permanent key in `~/WUBZ-signing-key` (or the folder in `WUBZ_KEY_DIR`) it is signed for
release. Without it, as on GitHub, it gets a test key: don't publish that one, because phones
refuse updates signed with another key. Never commit the key, and keep a copy off this computer.

To check: `apksigner verify --print-certs app-release.apk` must show SHA-256
`f93a69c090013303fb3ba085eec53187f7bc1c9d6dd3a1113a8a4c223b2b89e2`.

The website offers the app in Settings as `public/wubz.apk`. After a new release build, copy
`android/app/build/outputs/apk/release/app-release.apk` over it and put the new
`versionCode` and `versionName` in `public/app.json`. The website shows that version, and the
app reads the file each time it opens, offers the update, downloads it and
puts it in place. Android 12 and newer ask nothing after the user allowed it once; older versions
ask each time. (0.5.2 opens Android's installer; 0.4.0 and 0.5.0 open the download in the browser instead; 0.3.0 and older don't check.)
