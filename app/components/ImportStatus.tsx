"use client";

import { useState } from "react";
import { CATALOG, type Track } from "../lib/catalog";
import { chooseSong, findNow, retryMissing, runImport, useImports } from "../lib/importer";
import { searchYouTube } from "../lib/outside";
import { tracksOf, userStore, type Playlist, type Wanted } from "../lib/userdata";
import { SearchNavIcon } from "./icons";
import { Art, Dialog, SectionHead, toast, useActions } from "./ui";

/** Pick the song yourself when it wasn't found. */
function Choose({ want, onPick, onClose }: { want: Wanted; onPick: (t: Track) => void; onClose: () => void }) {
  const [q, setQ] = useState(`${want.artist} ${want.title}`.trim());
  const [found, setFound] = useState<Track[] | null>(null);
  const [state, setState] = useState("");
  const search = async () => {
    setState("Searching…");
    const words = q.toLowerCase().split(/\s+/);
    const here = CATALOG.filter((t) => words.every((w) => `${t.title} ${t.artist}`.toLowerCase().includes(w))).slice(0, 3);
    const { tracks, error } = await searchYouTube(q);
    setFound([...here, ...tracks]);
    setState(error ? "Can’t reach YouTube right now. Try again." : here.length + tracks.length ? "" : "Nothing found. Try fewer words.");
  };
  return (
    <Dialog title={`Find ${want.title}`} onClose={onClose}>
      <form
        className="name-form"
        onSubmit={(e) => {
          e.preventDefault();
          void search();
        }}
      >
        <input className="field" autoFocus aria-label="Search" value={q} onChange={(e) => setQ(e.target.value)} />
        <button type="submit" className="pill primary" disabled={q.trim().length < 2}>
          Search
        </button>
      </form>
      {state && <p role="status">{state}</p>}
      {found?.map((t) => (
        <button key={t.id} type="button" className="pick" onClick={() => onPick(t)}>
          <Art track={t} />
          <span className="row-text">
            <span className="row-title">{t.title}</span>
            <span className="row-sub">{t.artist}</span>
          </span>
        </button>
      ))}
    </Dialog>
  );
}

/** How an import is going, above the songs. */
export function ImportProgress({ list }: { list: Playlist }) {
  const state = useImports()[list.id];
  const wanted = list.wanted ?? [];
  const done = wanted.filter((w) => w.id || w.missing).length;
  if (!wanted.length || done === wanted.length)
    return list.from === "spotify" && wanted.length === 100 ? <p className="dim">Spotify shows only the first 100 songs of a playlist. Add the rest from a list or CSV file.</p> : null;
  return (
    <div className="importing" role="status">
      <p>
        {typeof state === "number"
          ? `YouTube asked WUBZ to wait. It goes on by itself at ${new Date(state).toLocaleTimeString([], { hour: "numeric", minute: "2-digit" })}.`
          : "Getting the songs ready:"}{" "}
        {done} of {wanted.length} done.
        {typeof state === "number" && (
          <button type="button" className="chip" onClick={() => void runImport(list.id)}>
            Try again
          </button>
        )}
      </p>
      <progress max={wanted.length} value={done} aria-label="Songs found" />
    </div>
  );
}

/** A song of the pasted list that isn't found yet. A tap finds it first and plays it. */
export function PendingRow({ list, want, at, index }: { list: Playlist; want: Wanted; at: number; index: number }) {
  const a = useActions();
  const [busy, setBusy] = useState(false);
  const play = async () => {
    setBusy(true);
    try {
      const t = await findNow(list.id, at);
      if (t) a.play(tracksOf(userStore.get().playlists.find((p) => p.id === list.id)?.trackIds ?? [t.id]), t, list.name);
      else toast(`YouTube doesn’t have ${want.title}`);
    } catch {
      toast("YouTube isn’t answering. Try again in a few minutes.");
    }
    setBusy(false);
  };
  return (
    <button type="button" className={`pending ${busy ? "busy" : ""}`} disabled={busy} onClick={() => void play()}>
      <span className="row-idx">{index}</span>
      <span className="pending-art" />
      <span className="row-text">
        <span className="row-title">{want.title}</span>
        <span className="row-sub">{busy ? "Finding it…" : want.artist || "Unknown artist"}</span>
      </span>
    </button>
  );
}

/** Songs that weren't found, below the rest. */
export function ImportMissing({ list }: { list: Playlist }) {
  const [choosing, setChoosing] = useState<number | null>(null);
  const missing = (list.wanted ?? []).flatMap((w, i) => (w.missing ? [{ w, i }] : []));
  if (!missing.length) return null;
  return (
    <section className="section">
      <SectionHead title={`Not found · ${missing.length}`}>
        <button type="button" className="chip" onClick={() => retryMissing(list.id)}>
          Try again
        </button>
      </SectionHead>
      <ul className="import-rows">
        {missing.map(({ w, i }) => (
          <li key={i}>
            <span className="row-text">
              <span className="row-title">{w.title}</span>
              <span className="row-sub">{w.artist || "Unknown artist"}</span>
            </span>
            <button type="button" className="chip" onClick={() => setChoosing(i)}>
              <SearchNavIcon size={16} /> Choose another
            </button>
          </li>
        ))}
      </ul>
      {choosing != null && list.wanted?.[choosing] && (
        <Choose
          want={list.wanted[choosing]}
          onClose={() => setChoosing(null)}
          onPick={(t) => {
            chooseSong(list.id, choosing, t.id);
            setChoosing(null);
          }}
        />
      )}
    </section>
  );
}
