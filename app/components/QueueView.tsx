"use client";

import { useState } from "react";
import type { Track } from "../lib/catalog";
import { getEngine, useEngine } from "../lib/engine";
import { SortableRows } from "./Sortable";
import { AddToPlaylist, SectionHead, TrackRow } from "./ui";

/** Songs you queued, which can be reordered, then what the current list plays next. */
export default function QueueView({ from }: { from: string }) {
  const engine = getEngine();
  const s = useEngine();
  const [saving, setSaving] = useState<Track[] | null>(null);
  const now = s.decks[engine.live()].track;
  const queued = new Set(s.queue.map((t) => t.id));
  const rest = engine.upcoming(20 + s.queue.length).filter((t) => !queued.has(t.id));
  return (
    <div className="queue">
      {s.queue.length > 0 && (
        <section className="section">
          <SectionHead title="Your queue">
            <button type="button" className="text-btn" onClick={() => engine.clearQueue()}>
              Clear
            </button>
          </SectionHead>
          <SortableRows tracks={s.queue} from="Queue" handles onEdit={(change) => engine.setQueue(change(engine.getSnapshot().queue))} />
        </section>
      )}
      <section className="section">
        <SectionHead title={`Next from ${from}`}>
          <button type="button" className="text-btn" onClick={() => setSaving([...(now ? [now] : []), ...s.queue, ...rest])}>
            Save as playlist
          </button>
        </SectionHead>
        {!rest.length && <p className="dim">{s.shuffle ? "Shuffle is on, so each song is picked when its turn comes." : s.autoplay ? "The list ends here. Similar songs play after it." : "The list ends here."}</p>}
        <div className="list">
          {rest.map((t) => (
            <TrackRow key={t.id} track={t} list={rest} from={from} />
          ))}
        </div>
      </section>
      {saving && <AddToPlaylist tracks={saving} onClose={() => setSaving(null)} />}
    </div>
  );
}
