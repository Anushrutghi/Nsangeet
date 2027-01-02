"use client";

import app from "../../public/app.json";
import { useEffect, useState } from "react";
import { createPortal } from "react-dom";
import { getEngine, useEngine } from "../lib/engine";
import { go } from "../lib/nav";
import { backup, clearHistory, clearSearches, DEFAULTS, glassOf, REMIX_LENGTHS, restore, setSettings, type Settings, type UserData } from "../lib/userdata";
import Logo from "./Logo";
import Opening from "./Opening";
import { Dialog, toast } from "./ui";

export function Row({ title, note, children }: { title: string; note?: string; children?: React.ReactNode }) {
  return (
    <div className="set-row">
      <div>
        <b>{title}</b>
        {note && <small>{note}</small>}
      </div>
      {children}
    </div>
  );
}

export function Switch({ title, note, on, onChange }: { title: string; note?: string; on: boolean; onChange: (on: boolean) => void }) {
  return (
    <label className="set-row">
      <div>
        <b>{title}</b>
        {note && <small>{note}</small>}
      </div>
      <input type="checkbox" role="switch" className="switch" checked={on} onChange={(e) => onChange(e.target.checked)} />
    </label>
  );
}

export function Choice<T extends string | number>({ label, value, options, onChange }: { label: string; value: T; options: [T, string][]; onChange: (v: T) => void }) {
  return (
    <div className="segments" role="group" aria-label={label}>
      {options.map(([id, text]) => (
        <button key={id} type="button" className={value === id ? "on" : ""} aria-pressed={value === id} onClick={() => onChange(id)}>
          {text}
        </button>
      ))}
    </div>
  );
}

/** A slider that shows its value. */
export function Amount({ label, value, min, max, step, shown, onChange }: { label: string; value: number; min: number; max: number; step: number; shown: string; onChange: (v: number) => void }) {
  return (
    <div className="amount">
      <input
        type="range"
        className="slider"
        min={min}
        max={max}
        step={step}
        value={value}
        style={{ "--pct": `${((value - min) / (max - min)) * 100}%` } as React.CSSProperties}
        aria-label={label}
        aria-valuetext={shown}
        onChange={(e) => onChange(+e.target.value)}
      />
      <output>{shown}</output>
    </div>
  );
}

export function SleepChoice() {
  const { sleepAt, sleepFor } = useEngine();
  const [now, setNow] = useState(0);
  useEffect(() => {
    const tick = () => setNow(Date.now());
    const first = window.setTimeout(tick);
    const timer = window.setInterval(tick, 15_000);
    return () => {
      window.clearTimeout(first);
      window.clearInterval(timer);
    };
  }, [sleepAt]);
  const left = sleepAt && now ? Math.max(1, Math.ceil((sleepAt - now) / 60_000)) : null;
  return (
    <Row title="Sleep timer" note={left ? `Music stops in ${left} min` : "Stops the music by itself"}>
      <div className="segments" role="group" aria-label="Sleep timer">
        <button type="button" className={sleepAt ? "" : "on"} aria-pressed={!sleepAt} onClick={() => getEngine().setSleep(null)}>
          Off
        </button>
        {[15, 30, 60, 90].map((m) => (
          <button key={m} type="button" className={sleepFor === m ? "on" : ""} aria-pressed={sleepFor === m} onClick={() => getEngine().setSleep(m)}>
            {m} min
          </button>
        ))}
      </div>
    </Row>
  );
}

const SPEEDS: [number, string][] = [
  [0.5, "0.5×"],
  [0.75, "0.75×"],
  [1, "1×"],
  [1.25, "1.25×"],
  [1.5, "1.5×"],
  [2, "2×"],
];
export function SpeedChoice({ value, onChange = (speed) => setSettings({ speed }) }: { value: number; onChange?: (speed: number) => void }) {
  return (
    <Row title="Speed">
      <Choice label="Speed" value={value} options={SPEEDS} onChange={onChange} />
    </Row>
  );
}

/** Any speed, in small steps. */
export function SpeedAmount({ value, onChange }: { value: number; onChange: (speed: number) => void }) {
  return (
    <Row title="Speed" note="The pitch stays the same">
      <Amount label="Speed" value={value} min={0.5} max={2} step={0.05} shown={`${value.toFixed(2)}×`} onChange={onChange} />
    </Row>
  );
}

export function CrossfadeChoice({ value }: { value: number }) {
  return (
    <Row title="Crossfade" note="Blends the end of a song into the next">
      <Amount label="Crossfade" value={value} min={0} max={12} step={1} shown={value ? `${value} s` : "Off"} onChange={(crossfade) => setSettings({ crossfade })} />
    </Row>
  );
}

const KEYS: [string, string][] = [
  ["Space", "Play or pause"],
  ["N / P", "Next / previous song"],
  ["← / →", "Back / forward 10 seconds"],
  ["↑ / ↓", "Volume"],
  ["L", "Like this song"],
  ["Q", "Queue"],
  ["F", "Full-screen player"],
  ["/", "Search"],
];

const ACCENTS: [Settings["accent"], string][] = [
  ["lime", "Lime"],
  ["violet", "Violet"],
  ["sky", "Sky"],
  ["mono", "Plain"],
];

const LOGOS: [string, string, string][] = [
  ["Silver", DEFAULTS.logoFrom, DEFAULTS.logoTo],
  ["Sunset", "#ff8a3d", "#e8284f"],
  ["Lime", "#a3f536", "#16a34a"],
  ["Violet", "#a78bfa", "#6d28d9"],
  ["Sky", "#38bdf8", "#1d4ed8"],
  ["Pink", "#f472b6", "#be185d"],
  ["Gold", "#fde047", "#f59e0b"],
  ["Black", "#3f3f46", "#09090b"],
];

/** The logo's colors: ready ones, or any two. They show at once, and stay until they are changed. */
function LogoChoice({ from, to }: { from: string; to: string }) {
  const [shows, setShows] = useState(0);
  return (
    <>
      <Row title="Logo color" note="Also colors the opening. Stays until you change it">
        <div className="swatches logos" role="group" aria-label="Logo color">
          {LOGOS.map(([label, a, b]) => (
            <button
              key={label}
              type="button"
              className="swatch"
              style={{ background: `linear-gradient(135deg, ${a}, ${b})` }}
              aria-label={label}
              title={label}
              aria-pressed={a === from && b === to}
              onClick={() => setSettings({ logoFrom: a, logoTo: b })}
            />
          ))}
        </div>
      </Row>
      <Row title="Your own logo colors" note="Pick any two">
        <div className="own-logo">
          <Logo size={48} />
          <input type="color" value={from} aria-label="First logo color" onChange={(e) => setSettings({ logoFrom: e.target.value })} />
          <input type="color" value={to} aria-label="Second logo color" onChange={(e) => setSettings({ logoTo: e.target.value })} />
          <button type="button" className="chip" onClick={() => setShows(shows + 1)}>
            Play opening
          </button>
        </div>
      </Row>
      {shows > 0 && createPortal(<Opening key={shows} />, document.body)}
    </>
  );
}

export default function SettingsScreen({ user }: { user: UserData }) {
  const s = user.settings;
  const [clearing, setClearing] = useState(false);

  const save = () => {
    const a = document.createElement("a");
    a.href = URL.createObjectURL(new Blob([backup()], { type: "application/json" }));
    a.download = "wubz-backup.json";
    a.click();
    window.setTimeout(() => URL.revokeObjectURL(a.href), 1000);
  };

  return (
    <div className="screen settings">
      <h1>Settings</h1>

      <section>
        <h2>You</h2>
        <Row title="Name" note="Used in the greeting. Stays on this device.">
          <input className="field" aria-label="Your name" maxLength={30} value={s.name} onChange={(e) => setSettings({ name: e.target.value })} />
        </Row>
      </section>

      <section>
        <h2>Android app</h2>
        <Row title="Get WUBZ for Android" note={`Keeps playing with the screen off. Version ${app.version}, for Android 8 or newer.`}>
          <button type="button" className="pill primary" onClick={() => go("/android")}>
            Get the app
          </button>
        </Row>
      </section>

      <section>
        <h2>Playback</h2>
        <CrossfadeChoice value={s.crossfade} />
        <Switch title="Autoplay" note="Keeps going with similar songs when a list ends" on={s.autoplay} onChange={(autoplay) => setSettings({ autoplay })} />
        <SpeedChoice value={s.speed} />
        <SleepChoice />
        <Row title="Remix: time per song">
          <Choice label="Remix: time per song" value={s.remixSeconds} options={REMIX_LENGTHS.map((n) => [n, `${n} s`])} onChange={(remixSeconds) => setSettings({ remixSeconds })} />
        </Row>
        <Switch title="Remix: drop sounds" on={s.dropSounds} onChange={(dropSounds) => setSettings({ dropSounds })} />
      </section>

      <section>
        <h2>Sound</h2>
        <Row title="Volume" note="Phones use their own volume buttons">
          <input
            type="range"
            className="slider"
            min={0}
            max={100}
            value={Math.round(s.volume * 100)}
            style={{ "--pct": `${s.volume * 100}%` } as React.CSSProperties}
            aria-label="Volume"
            onChange={(e) => setSettings({ volume: +e.target.value / 100 })}
          />
        </Row>
        <Row title="Equalizer, effects and sound quality" note="In the Android app only. On the website, YouTube’s player chooses the quality and doesn’t let a website change its sound." />
      </section>

      <section>
        <h2>Look</h2>
        <Row title="Theme">
          <Choice
            label="Theme"
            value={s.theme}
            options={[
              ["auto", "Device"],
              ["midnight", "Midnight"],
              ["black", "Black"],
              ["white", "White"],
            ]}
            onChange={(theme) => setSettings({ theme })}
          />
        </Row>
        <Row title="Accent color">
          <div className="swatches" role="group" aria-label="Accent color">
            {ACCENTS.map(([id, label]) => (
              <button key={id} type="button" className={`swatch ${id}`} aria-label={label} title={label} aria-pressed={s.accent === id} onClick={() => setSettings({ accent: id })} />
            ))}
          </div>
        </Row>
        <LogoChoice from={s.logoFrom} to={s.logoTo} />
        <Row title="Glass" note="How see-through the bars and menus are. Off is the fastest">
          <Choice
            label="Glass"
            value={glassOf(s)}
            options={[
              ["off", "Off"],
              ["light", "Light"],
              ["strong", "Strong"],
            ]}
            onChange={(glass) => setSettings({ glass, glassPicked: true })}
          />
        </Row>
        <Row title="Text size">
          <Choice
            label="Text size"
            value={s.textSize}
            options={[
              [0.9, "Small"],
              [1, "Normal"],
              [1.15, "Large"],
              [1.3, "Largest"],
            ]}
            onChange={(textSize) => setSettings({ textSize })}
          />
        </Row>
        <Switch title="Compact lists" note="Fits more songs on the screen" on={s.compact} onChange={(compact) => setSettings({ compact })} />
        <Switch title="Animations" on={s.motion} onChange={(motion) => setSettings({ motion })} />
      </section>

      <section>
        <h2>Connected services</h2>
        <Row title="YouTube" note="Plays songs and finds more of them" />
        <Row title="Spotify" note="Paste a public playlist link and it becomes your own playlist">
          <button type="button" className="chip" onClick={() => go("/import/spotify")}>
            Import
          </button>
        </Row>
      </section>

      <section>
        <h2>Privacy and data</h2>
        <Switch title="Keep listening history" note="Used for Continue listening and Made for you" on={s.history} onChange={(history) => setSettings({ history })} />
        <Row title="Clear history" note={`${user.history.length} plays saved on this device`}>
          <button type="button" className="chip" disabled={!user.history.length && !user.searches.length} onClick={() => setClearing(true)}>
            Clear
          </button>
        </Row>
        <Row title="Backup" note="Moves your playlists, likes and settings to another browser">
          <div className="chips">
            <button type="button" className="chip" onClick={save}>
              Save file
            </button>
            <label className="chip">
              Restore
              <input
                type="file"
                className="sr-only"
                accept="application/json,.json"
                onChange={async (e) => {
                  const f = e.target.files?.[0];
                  e.target.value = "";
                  if (!f) return;
                  try {
                    restore(await f.text());
                    toast("Backup restored");
                  } catch {
                    toast("That isn’t a WUBZ backup");
                  }
                }}
              />
            </label>
          </div>
        </Row>
      </section>

      <section>
        <h2>Keyboard</h2>
        <Switch title="Keyboard shortcuts" on={s.shortcuts} onChange={(shortcuts) => setSettings({ shortcuts })} />
        {s.shortcuts && (
          <dl className="keys">
            {KEYS.map(([k, what]) => (
              <div key={k}>
                <dt>{k}</dt>
                <dd>{what}</dd>
              </div>
            ))}
          </dl>
        )}
      </section>

      <section>
        <h2>About</h2>
        <Row title="WUBZ" note="Music. Unlimited. Made by Anushrut Ghimire. Songs play through YouTube’s player, and lyrics come from LRCLIB.">
          <a className="chip" href="https://github.com/Anushrutghi/Nsangeet" target="_blank" rel="noreferrer">
            Source code
          </a>
        </Row>
        <Row title="© 2027 WUBZ. All rights reserved." note="Applies to original website content. Music, lyrics and artwork belong to their respective owners." />
        <Row title="Your data" note="WUBZ has no accounts and no tracking of its own. YouTube’s player follows Google’s privacy policy.">
          <a className="chip" href="https://policies.google.com/privacy" target="_blank" rel="noreferrer">
            Google’s policy
          </a>
        </Row>
      </section>

      {clearing && (
        <Dialog title="Clear your history?" onClose={() => setClearing(false)}>
          <p>This removes played songs and recent searches from this device. Likes and playlists stay.</p>
          <div className="play-row">
            <button
              type="button"
              className="pill primary"
              onClick={() => {
                clearHistory();
                clearSearches();
                setClearing(false);
              }}
            >
              Clear history
            </button>
            <button type="button" className="pill" onClick={() => setClearing(false)}>
              Keep it
            </button>
          </div>
        </Dialog>
      )}
    </div>
  );
}
