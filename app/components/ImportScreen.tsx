"use client";

import { useEffect, useState } from "react";
import { CATALOG, type Track } from "../lib/catalog";
import { matcher, parseList, spotifyPlaylistId, type Named } from "../lib/match";
import {
  fromYouTube,
  searchYouTube,
  spotifyList,
  spotifyLists,
  spotifyLogin,
  spotifyLogout,
  spotifyReady,
  spotifySession,
  spotifySongs,
  type SpotifyList,
} from "../lib/outside";
import { go } from "../lib/nav";
import { createPlaylist, editPlaylist, userStore } from "../lib/userdata";
import { CloseIcon, SearchNavIcon } from "./icons";
import { Art, SectionHead, toast } from "./ui";

type Row = Named & { track: Track | null; note?: string };
type Batch = { name: string; rows: Row[]; from: "spotify" | "list"; link?: string };

const find = matcher(CATALOG);
const why = (e: unknown) => (e instanceof Error ? e.message : "Something went wrong. Try again.");

function Review({ batch, onRows, onCancel }: { batch: Batch; onRows: (f: (r: Row[]) => Row[]) => void; onCancel: () => void }) {
  const [name, setName] = useState(batch.name);
  const [busy, setBusy] = useState<number | null>(null);
  const { rows } = batch;
  const ready = rows.filter((r) => r.track);
  const web = ready.filter((r) => fromYouTube(r.track!)).length;
  const ids = [...new Set(ready.map((r) => r.track!.id))];
  const before = batch.link ? userStore.get().playlists.find((p) => p.link === batch.link) : undefined;

  const lookUp = async (i: number) => {
    setBusy(i);
    const r = rows[i];
    const got = await searchYouTube(`${r.artist} ${r.title}`.trim());
    const note =
      got.error === "not-configured" ? "YouTube search isn’t set up yet" : got.error ? "YouTube didn’t answer" : got.tracks.length ? undefined : "Not on YouTube either";
    onRows((all) => all.map((x, k) => (k === i ? { ...x, track: got.tracks[0] ?? null, note } : x)));
    setBusy(null);
  };

  return (
    <>
      <p className="import-sum">
        <b>{rows.length}</b> songs. <b>{ready.length - web}</b> found on WUBZ{web > 0 && `, ${web} on YouTube`}, <b>{rows.length - ready.length}</b> missing.
      </p>
      <input className="field" aria-label="Playlist name" maxLength={80} value={name} onChange={(e) => setName(e.target.value)} />
      <div className="play-row">
        <button
          type="button"
          className="pill primary"
          disabled={!ids.length}
          onClick={() => {
            const p = createPlaylist(name, ids, { from: batch.from, link: batch.link });
            toast(`Saved ${ids.length} songs`);
            go(`/playlist?id=${p.id}`);
          }}
        >
          Save {ids.length} songs
        </button>
        {before && (
          <button
            type="button"
            className="pill"
            onClick={() => {
              editPlaylist(before.id, { trackIds: ids });
              toast(`${before.name} is up to date`);
              go(`/playlist?id=${before.id}`);
            }}
          >
            Update “{before.name}”
          </button>
        )}
        <button type="button" className="pill" onClick={onCancel}>
          Start over
        </button>
      </div>
      <ol className="list import-rows">
        {rows.map((r, i) => (
          <li key={i} className={r.track ? "" : "missing"}>
            <span className="row-idx">{i + 1}</span>
            {r.track ? <Art track={r.track} /> : <span className="art" />}
            <span className="row-text">
              <span className="row-title">{r.track?.title ?? r.title}</span>
              <span className="row-sub">{r.track?.artist ?? (r.artist || "Unknown artist")}</span>
            </span>
            {r.track ? (
              <span className="badge">{fromYouTube(r.track) ? "YouTube" : "WUBZ"}</span>
            ) : (
              <button type="button" className="chip" title="Find on YouTube" disabled={busy != null} onClick={() => void lookUp(i)}>
                <SearchNavIcon size={16} /> {busy === i ? "Looking…" : (r.note ?? "Find")}
              </button>
            )}
            <button type="button" className="icon-btn" aria-label={`Leave out ${r.title}`} onClick={() => onRows((all) => all.filter((_, k) => k !== i))}>
              <CloseIcon size={18} />
            </button>
          </li>
        ))}
      </ol>
    </>
  );
}

export default function ImportScreen({ url }: { url: string }) {
  const [batch, setBatch] = useState<Batch | null>(null);
  const [link, setLink] = useState(url);
  const [text, setText] = useState("");
  const [lists, setLists] = useState<SpotifyList[] | null>(null);
  const [state, setState] = useState("");

  useEffect(() => {
    if (!spotifyReady) return;
    let on = true;
    spotifySession()
      .then((ok) => (ok ? spotifyLists() : null))
      .then((l) => on && setLists(l))
      .catch((e) => on && setState(why(e)));
    return () => {
      on = false;
    };
  }, []);

  const review = (songs: Named[], rest: Omit<Batch, "rows">) => setBatch({ ...rest, rows: songs.slice(0, 2000).map((s) => ({ ...s, track: find(s) })) });

  const open = async (id: string, known?: SpotifyList) => {
    setState("Reading the playlist…");
    try {
      const info = known ?? (await spotifyList(id));
      review(await spotifySongs(id), { name: info.name, from: "spotify", link: `https://open.spotify.com/playlist/${id}` });
      setState("");
    } catch (e) {
      setState(why(e));
    }
  };

  const openText = (t: string, name = "Imported playlist") => {
    const songs = parseList(t);
    if (songs.length) review(songs, { name, from: "list" });
    else setState("No songs found in that. Write one song per line, like: Adele - Hello");
  };

  const id = spotifyPlaylistId(link);
  return (
    <div className="screen import">
      <h1>Import a playlist</h1>
      {state && (
        <p className="dim" role="status">
          {state}
        </p>
      )}
      {batch ? (
        <Review batch={batch} onRows={(f) => setBatch((b) => b && { ...b, rows: f(b.rows) })} onCancel={() => setBatch(null)} />
      ) : (
        <>
          <section className="section">
            <SectionHead title="From Spotify">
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
            {!spotifyReady ? (
              <p className="dim">Spotify sign-in isn’t set up on this copy of WUBZ yet. You can bring the same playlist in as a list, below.</p>
            ) : !lists ? (
              <>
                <p className="dim">Connect your account to choose from the playlists you own. WUBZ reads the song names only.</p>
                <button type="button" className="pill primary" onClick={() => void spotifyLogin()}>
                  Connect Spotify
                </button>
              </>
            ) : (
              <>
                <form
                  className="name-form"
                  onSubmit={(e) => {
                    e.preventDefault();
                    if (id) void open(id);
                  }}
                >
                  <input className="field" type="url" placeholder="https://open.spotify.com/playlist/…" aria-label="Spotify playlist link" value={link} onChange={(e) => setLink(e.target.value)} />
                  <button type="submit" className="pill primary" disabled={!id}>
                    Read
                  </button>
                </form>
                {link && !id && <p className="dim">That isn’t a Spotify playlist link.</p>}
                <div className="grid">
                  {lists.map((p) => (
                    <button key={p.id} type="button" className="card" onClick={() => void open(p.id, p)}>
                      <span className="card-art art">
                        {/* eslint-disable-next-line @next/next/no-img-element */}
                        {p.image && <img src={p.image} alt="" loading="lazy" />}
                      </span>
                      <span className="card-title">{p.name}</span>
                      <span className="card-sub">{p.total} songs</span>
                    </button>
                  ))}
                </div>
              </>
            )}
          </section>
          <section className="section">
            <SectionHead title="From a list" />
            <p className="dim">Paste one song per line, like “Adele - Hello”, or open a CSV file of your playlist.</p>
            <textarea className="field" rows={7} aria-label="Songs" placeholder={"Adele - Hello\nSabin Rai - Komal Tyo Timro"} value={text} onChange={(e) => setText(e.target.value)} />
            <div className="play-row">
              <button type="button" className="pill primary" disabled={!text.trim()} onClick={() => openText(text)}>
                Find these songs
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
                    if (f.size > 2e6) setState("That file is too big to be a playlist.");
                    else openText(await f.text(), f.name.replace(/\.\w+$/, "").replace(/[_-]+/g, " "));
                  }}
                />
              </label>
            </div>
          </section>
        </>
      )}
    </div>
  );
}
