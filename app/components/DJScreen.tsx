"use client";

import { memo, useCallback } from "react";
import { getEngine, useEngine, type Side } from "../lib/engine";
import Deck from "./Deck";
import { MixIcon, ShuffleIcon } from "./icons";

const MIX_LENGTHS = [0, 4, 8, 12, 16];

function DJScreen() {
  const s = useEngine(true);
  const engine = getEngine();
  const live = engine.live();
  const idle: Side = live === 0 ? 1 : 0;
  const gains = engine.gains();
  const anyPlaying = s.decks[0].playing || s.decks[1].playing;

  const onToggle = useCallback((d: Side) => engine.toggle(d), [engine]);
  const onSeek = useCallback((d: Side, t: number) => engine.seek(d, t), [engine]);
  const onCue = useCallback((d: Side, i: number, c: boolean) => engine.cue(d, i, c), [engine]);
  const onRate = useCallback((d: Side, dir: -1 | 0 | 1) => engine.rate(d, dir), [engine]);
  const onVolume = useCallback((d: Side, v: number) => engine.volume(d, v), [engine]);
  const onSkip = useCallback((d: Side, dir: -1 | 1) => engine.skip(d, dir), [engine]);

  const deckProps = { onToggle, onSeek, onCue, onRate, onVolume, onSkip };

  return (
    <div className="screen dj">
      <div className="dj-intro">
        <h1>DJ Decks</h1>
        <p>
          Two decks, one crossfader. Load songs from any ⋮ menu. AutoMix blends the next track in for you.
          Shortcuts: <kbd>Space</kbd> play · <kbd>M</kbd> mix · <kbd>←</kbd>
          <kbd>→</kbd> fader · <kbd>1–4</kbd> hot cues.
        </p>
      </div>

      <div className="decks">
        <Deck side={0} deck={s.decks[0]} live={live === 0 && anyPlaying} gain={gains[0]} {...deckProps} />

        <section className="mixer">
          <div className="mixer-title">
            <span className={`onair-dot ${anyPlaying ? "on" : ""}`} /> {anyPlaying ? "LIVE" : "STANDBY"}
          </div>

          <button
            type="button"
            className={`pill primary mix ${s.mixing ? "on" : ""}`}
            onClick={() => engine.mixNow()}
            title="Crossfade to the other deck (M)"
          >
            <MixIcon /> {s.mixing ? "Mixing…" : `Mix to ${idle === 0 ? "A" : "B"}`}
          </button>

          <div className="xf">
            <div className="xf-labels">
              <span className={live === 0 ? "hot" : ""}>A</span>
              <span>CROSSFADER</span>
              <span className={live === 1 ? "hot" : ""}>B</span>
            </div>
            <input
              type="range"
              min={0}
              max={1000}
              value={Math.round(s.xf * 1000)}
              onChange={(e) => engine.userXf(+e.target.value / 1000)}
              onDoubleClick={() => engine.userXf(0.5)}
              aria-label="Crossfader"
              className="xf-range"
            />
          </div>

          <div className="mixer-row">
            <button
              type="button"
              className={`toggle ${s.automix ? "on" : ""}`}
              onClick={() => engine.setAutomix(!s.automix)}
            >
              AutoMix
            </button>
            <button
              type="button"
              className={`toggle icon ${s.shuffle ? "on" : ""}`}
              onClick={() => engine.setShuffle(!s.shuffle)}
              aria-label="Shuffle"
            >
              <ShuffleIcon size={18} />
            </button>
          </div>

          <div className="mixlen">
            <span>Fade</span>
            {MIX_LENGTHS.map((n) => (
              <button key={n} type="button" className={s.mixLen === n ? "on" : ""} onClick={() => engine.setMixLen(n)}>
                {n === 0 ? "Cut" : `${n}s`}
              </button>
            ))}
          </div>

          <label className="master">
            <span>Master</span>
            <input
              type="range"
              min={0}
              max={100}
              value={Math.round(s.master * 100)}
              onChange={(e) => engine.setMaster(+e.target.value / 100)}
              aria-label="Master volume"
            />
          </label>
        </section>

        <Deck side={1} deck={s.decks[1]} live={live === 1 && anyPlaying} gain={gains[1]} {...deckProps} />
      </div>
    </div>
  );
}

export default memo(DJScreen);
