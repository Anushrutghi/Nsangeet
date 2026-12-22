"use client";

import { useEffect, useState } from "react";
import { importSongs, importSpotify, type Imported } from "../lib/importer";
import { parseList, spotifyLink } from "../lib/match";
import { spotifyLists, spotifyLogin, spotifyLogout, spotifyReady, spotifySession, spotifySongs, type SpotifyList } from "../lib/outside";
import { go } from "../lib/nav";
import { SectionHead } from "./ui";

const why = (e: unknown) => (e instanceof Error ? e.message : "Something went wrong. Try again.");
const opened = new Set<string>();

/** Reads a pasted Spotify link by itself, then opens the playlist it became. */
export function SpotifyPaste({ url }: { url: string }) {
  const [got, setGot] = useState<{ url: string; done?: Imported; error?: string } | null>(null);
  const [attempt, setAttempt] = useState(0);
  useEffect(() => {
    let on = true;
    importSpotify(url).then(
      (done) => {
        if (!on) return;
        setGot({ url, done });
        // Only once, so Back doesn't bounce forward again.
        if (!opened.has(done.id)) {
          opened.add(done.id);
          go(`/playlist?id=${done.id}`);
        }
      },
      (e) => on && setGot({ url, error: why(e) }),
    );
    return () => {
      on = false;
    };
  }, [url, attempt]);
  const now = got?.url === url ? got : null;
  return (
    <div className="empty" role="status">
      {!now && <p>Reading the songs from Spotify…</p>}
      {now?.error && (
        <>
          <p>{now.error}</p>
          <button
            type="button"
            className="pill"
            onClick={() => {
              setGot(null);
              setAttempt(attempt + 1);
            }}
          >
            Try again
          </button>
        </>
      )}
      {now?.done && (
        <>
          <p>“{now.done.name}” is in your library.</p>
          <button type="button" className="pill primary" onClick={() => go(`/playlist?id=${now.done!.id}`)}>
            Open playlist
          </button>
        </>
      )}
    </div>
  );
}

/** Playlists of a connected account. Only shown when a Spotify client ID is set. */
function Account() {
  const [lists, setLists] = useState<SpotifyList[] | null>(null);
  const [state, setState] = useState("");
  useEffect(() => {
    let on = true;
    spotifySession()
      .then((ok) => (ok ? spotifyLists() : null))
      .then((l) => on && setLists(l))
      .catch((e) => on && setState(why(e)));
    return () => {
      on = false;
    };
  }, []);
  return (
    <section className="section">
      <SectionHead title="Private or long playlists">
        {lists && (
          <button
            type="button"
            className="text-btn"
            onClick={() => {
              spotifyLogout();
              setLists(null);
            }}
          >
            Disconnect
          </button>
        )}
      </SectionHead>
      {state && <p className="dim">{state}</p>}
      {!lists ? (
        <>
          <p className="dim">Connect your account to import playlists you own, of any length.</p>
          <button type="button" className="pill" onClick={() => void spotifyLogin()}>
            Connect Spotify
          </button>
        </>
      ) : (
        <div className="grid">
          {lists.map((p) => (
            <button
              key={p.id}
              type="button"
              className="card"
              onClick={async () => {
                setState(`Reading ${p.name}…`);
                try {
                  const id = importSongs(p.name, await spotifySongs(p.id), { from: "spotify", link: `https://open.spotify.com/playlist/${p.id}` });
                  go(`/playlist?id=${id}`);
                } catch (e) {
                  setState(why(e));
                }
              }}
            >
              <span className="card-art art">
                {/* eslint-disable-next-line @next/next/no-img-element */}
                {p.image && <img src={p.image} alt="" loading="lazy" />}
              </span>
              <span className="card-title">{p.name}</span>
              <span className="card-sub">{p.total} songs</span>
            </button>
          ))}
        </div>
      )}
    </section>
  );
}

export default function ImportScreen({ url }: { url: string }) {
  const [link, setLink] = useState(url);
  const [text, setText] = useState("");
  const [problem, setProblem] = useState("");
  const good = spotifyLink(link);

  const openText = (t: string, name = "Imported playlist") => {
    const songs = parseList(t).slice(0, 2000);
    if (songs.length) go(`/playlist?id=${importSongs(name, songs, { from: "list" })}`);
    else setProblem("No songs found in that. Write one song per line, like: Adele - Hello");
  };

  return (
    <div className="screen import">
      <h1>Import a playlist</h1>
      <section className="section">
        <SectionHead title="From Spotify" />
        <p className="dim">Paste a link to a public playlist, album or song. It is added to your library by itself.</p>
        <input
          className="field"
          type="url"
          placeholder="https://open.spotify.com/playlist/…"
          aria-label="Spotify link"
          value={link}
          onChange={(e) => setLink(e.target.value)}
        />
        {good ? <SpotifyPaste url={good.url} /> : link.trim() && <p className="dim field-note">That isn’t a Spotify playlist, album or song link.</p>}
      </section>
      {spotifyReady && <Account />}
      <section className="section">
        <SectionHead title="From a list" />
        <p className="dim">Paste one song per line, like “Adele - Hello”, or open a CSV file of your playlist.</p>
        <textarea className="field" rows={6} aria-label="Songs" placeholder={"Adele - Hello\nSabin Rai - Komal Tyo Timro"} value={text} onChange={(e) => setText(e.target.value)} />
        {problem && (
          <p className="dim field-note" role="status">
            {problem}
          </p>
        )}
        <div className="play-row">
          <button type="button" className="pill primary" disabled={!text.trim()} onClick={() => openText(text)}>
            Add to my library
          </button>
          <label className="pill">
            Open a file
            <input
              type="file"
              className="sr-only"
              accept=".csv,.txt,text/csv,text/plain"
              onChange={async (e) => {
                const f = e.target.files?.[0];
                e.target.value = "";
                if (!f) return;
                if (f.size > 2e6) setProblem("That file is too big to be a playlist.");
                else openText(await f.text(), f.name.replace(/\.\w+$/, "").replace(/[_-]+/g, " "));
              }}
            />
          </label>
        </div>
      </section>
    </div>
  );
}
