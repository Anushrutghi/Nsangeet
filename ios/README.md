# WUBZ for iPhone

The whole WUBZ website as an app. YouTube's songs are played by the app itself, so they go on with the phone locked.

## Put it on your iPhone

1. Install Xcode (16 or newer) and open it once, so it can finish setting up. Let it add iOS support if it asks.
2. Open `ios/WUBZ.xcodeproj`. Xcode fetches YouTubeKit by itself.
3. Xcode > Settings > Accounts: add your Apple ID.
4. Click the blue WUBZ project, then the WUBZ target > Signing & Capabilities, and choose your name under Team. If the bundle identifier is taken, change it to one of your own.
5. Connect the iPhone with a cable, unlock it and tap Trust.
6. On the iPhone: Settings > Privacy & Security > Developer Mode, switch it on and restart. It only shows after Xcode has seen the phone.
7. Choose the iPhone at the top of Xcode and press Run (▶).
8. If the phone does not trust the app: Settings > General > VPN & Device Management, tap your Apple ID and trust it.

With a free Apple ID the app stops opening after 7 days. Press Run again to renew it.

## Test it

Search for a song, start it and lock the phone. It should go on, move to the next song by itself, and answer to the buttons on the lock screen.

## How it works

`Web.swift` shows the website. The website sees that it is in the app (`app/lib/phone.ts`) and asks `Player.swift` to play instead of
YouTube's player. It also sends the next 50 songs (`app/lib/ahead.ts`), because iOS lets the page sleep while the phone is locked.
The app needs a website that has these files.

YouTube makes a new link wait some seconds, so the first song starts slowly. The next one is fetched while a song plays.
Videos are not shown, and remixes stop when the phone is locked: they still use YouTube's player.

## Good to know

The app plays YouTube audio without YouTube's own player, which YouTube's rules don't allow. It is not connected to YouTube and may stop working at any time. It is not meant for the App Store.

It uses [YouTubeKit](https://github.com/alexeichhorn/YouTubeKit) (MIT licence), with its remote server switched off.
