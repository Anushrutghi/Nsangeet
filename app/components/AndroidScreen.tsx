import app from "../../public/app.json";
import { go } from "../lib/nav";
import { Row } from "./SettingsScreen";

/** What the Android app is, what it may do and how to check the file, before anyone downloads it. */
export default function AndroidScreen() {
  return (
    <div className="screen settings">
      <h1>WUBZ for Android</h1>

      <section>
        <Row title="Use it in your browser" note="Nothing to install. Search, playlists, lyrics and Remix all work here.">
          <button type="button" className="pill primary" onClick={() => go("/")}>
            Use in browser
          </button>
        </Row>
        <Row title="Install the app" note={`Also plays with the screen off and has an equalizer. Version ${app.version}, 13 MB, for Android 8 or newer.`}>
          <a className="pill" href="/wubz.apk" download="WUBZ.apk">
            Download
          </a>
        </Row>
        <Row
          title="If your phone blocks it"
          note="WUBZ is not on Google Play, and Google Play Protect may stop the install. Keep Play Protect on and use WUBZ in your browser instead."
        />
      </section>

      <section>
        <h2>What the app may do</h2>
        <Row title="Use the internet" note="To find and play songs, and to get covers and lyrics." />
        <Row title="Keep playing in the background" note="So music goes on when the screen is off. A notification shows it." />
        <Row title="Install apps" note="Only to update WUBZ itself, from this website, after you tap Update. Android asks you to allow it first." />
        <Row title="Nothing else" note="It does not ask for your contacts, messages, camera, microphone, location or files." />
      </section>

      <section>
        <h2>Your data</h2>
        <Row title="Stays on your phone" note="There are no accounts, no ads and no tracking of our own. Likes, playlists and history are kept in the app." />
        <Row title="Where it connects" note="YouTube for songs, LRCLIB for lyrics, Spotify when you paste a playlist link, and this website for updates. They can see your internet address, like any website." />
        <Row title="Not official" note="The app plays YouTube audio without YouTube’s own player. It is not connected to YouTube or Spotify and may stop working at any time." />
      </section>

      <section>
        <h2>Check the file</h2>
        <Row title="Fingerprint (SHA-256)">
          <code className="fingerprint">{app.sha256}</code>
        </Row>
        <Row title="Source code" note="Everyone can read how WUBZ is made.">
          <a className="pill" href="https://github.com/Anushrutghi/Nsangeet" target="_blank" rel="noreferrer">
            Open GitHub
          </a>
        </Row>
      </section>
    </div>
  );
}
