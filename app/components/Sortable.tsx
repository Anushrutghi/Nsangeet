"use client";

import { useCallback, useEffect, useLayoutEffect, useRef } from "react";
import { flushSync } from "react-dom";
import type { Track } from "../lib/catalog";
import { edgeSpeed, moved, placeOf, putBack } from "../lib/reorder";
import { CloseIcon, GripIcon } from "./icons";
import { toast, TrackRow } from "./ui";

/** How long a finger rests on a song before it can be moved. */
const HOLD = 320;
/** A finger that moves this far was not holding still. */
const STILL = 8;

type Edit = (change: (list: Track[]) => Track[]) => void;

/**
 * Songs that can be moved and taken out: hold one and drag it, or swipe it to the left.
 * While a finger moves, only the rows themselves are moved: React draws the new order once, at the end.
 */
export function SortableRows({ tracks, from, onEdit, handles, numbered }: { tracks: Track[]; from: string; onEdit: Edit; handles?: boolean; numbered?: boolean }) {
  const box = useRef<HTMLDivElement>(null);
  const edit = useRef(onEdit);
  const list = useRef(tracks);
  const stop = useRef<() => void>(() => {});
  const cleared = useRef(false);

  // The list changed from elsewhere, as when a queued song starts: let go of what was held.
  useLayoutEffect(() => {
    edit.current = onEdit;
    if (list.current !== tracks && list.current.map((t) => t.id).join() !== tracks.map((t) => t.id).join()) stop.current();
    list.current = tracks;
  });

  const remove = useCallback((i: number) => {
    const t = list.current[i];
    if (!t) return;
    const change = edit.current;
    change((l) => l.filter((x) => x.id !== t.id));
    toast(`Removed ${t.title}`, { label: "Undo", run: () => change((l) => (l.some((x) => x.id === t.id) ? l : putBack(l, Math.min(i, l.length), t))) });
  }, []);

  useEffect(() => {
    const root = box.current!;
    const rows = () => [...root.children] as HTMLElement[];
    const calm = () => (document.documentElement.dataset.motion === "false" || matchMedia("(prefers-reduced-motion: reduce)").matches ? 0 : 180);
    let row: HTMLElement | null = null;
    let id = -1;
    let mode: "wait" | "drag" | "swipe" | "end" | null = null;
    let at = 0;
    let to = 0;
    let x0 = 0;
    let y0 = 0;
    let x = 0;
    let y = 0;
    let dx = 0;
    let fast = 0;
    let seen = 0;
    let hold = 0;
    let frame = 0;
    let done = 0;
    let pitch = 64;
    let scroller: HTMLElement = root;
    let scrolled = 0;
    let scroll = 0;
    let end = 0;
    let top0 = 0;
    let view = { top: 0, bottom: 0 };

    const shift = (el: HTMLElement, by: number) => (el.style.transform = by ? `translateY(${by}px)` : "");
    /** Forgets all moving; rows go to where the page has them. */
    const reset = () => {
      window.clearTimeout(hold);
      window.clearTimeout(done);
      cancelAnimationFrame(frame);
      if (row && id >= 0 && root.hasPointerCapture(id)) root.releasePointerCapture(id);
      root.classList.remove("moving", "fast");
      for (const el of rows()) {
        el.classList.remove("held", "swiped");
        el.style.transform = el.style.transition = "";
        el.style.removeProperty("--swipe");
      }
      row = null;
      id = -1;
      mode = null;
    };
    stop.current = reset;

    const place = () => {
      const pulled = y - y0 + scroll - scrolled;
      if (row) row.style.transform = `translateY(${pulled}px)`;
      const next = placeOf(at, pulled, pitch, root.children.length);
      if (next === to) return;
      const all = root.children;
      for (let i = Math.min(to, next); i <= Math.max(to, next); i++) if (i !== at) shift(all[i] as HTMLElement, i > at && i <= next ? -pitch : i < at && i >= next ? pitch : 0);
      to = next;
    };
    const tick = (time: number) => {
      if (mode !== "drag" || !row) return;
      const passed = Math.min(50, time - (seen || time));
      seen = time;
      // Known without asking the page, which would have to work out its layout for every picture.
      const top = top0 + y - y0;
      const speed = edgeSpeed(top, top + pitch, view.top, view.bottom);
      // The others glide aside, but not while the list flies by: nobody would see it.
      root.classList.toggle("fast", Math.abs(speed) > 250);
      const next = Math.min(end, Math.max(0, scroll + (speed * passed) / 1000));
      if (next !== scroll) scroller.scrollTop = scroll = next;
      place();
      frame = requestAnimationFrame(tick);
    };
    const lift = () => {
      if (!row) return;
      mode = "drag";
      at = to = rows().indexOf(row);
      const all = rows();
      pitch = all.length > 1 ? all[1].offsetTop - all[0].offsetTop : row.offsetHeight;
      scroller = root;
      while (scroller.parentElement && !(/auto|scroll/.test(getComputedStyle(scroller).overflowY) && scroller.scrollHeight > scroller.clientHeight)) scroller = scroller.parentElement;
      scrolled = scroll = scroller.scrollTop;
      end = scroller.scrollHeight - scroller.clientHeight;
      top0 = row.getBoundingClientRect().top;
      const r = scroller.getBoundingClientRect();
      view = { top: Math.max(0, r.top), bottom: Math.min(innerHeight, r.bottom) };
      // The small player and the tabs lie over the end of the page.
      if (scroller.classList.contains("content"))
        for (const bar of document.querySelectorAll(".mini, .nav")) {
          const b = bar.getBoundingClientRect();
          if (b.height && b.top > innerHeight / 2) view.bottom = Math.min(view.bottom, b.top);
        }
      y0 = y;
      seen = 0;
      root.setPointerCapture(id);
      root.classList.add("moving");
      row.classList.add("held");
      navigator.vibrate?.(12);
      frame = requestAnimationFrame(tick);
    };
    /** Glides to the end, then lets React draw it. */
    const settle = (last: () => void) => {
      mode = "end";
      cleared.current = true;
      window.setTimeout(() => (cleared.current = false), 0);
      cancelAnimationFrame(frame);
      done = window.setTimeout(() => {
        // No gliding while the rows change over from being moved to being in place.
        root.classList.add("still");
        reset();
        flushSync(last);
        void root.offsetHeight;
        root.classList.remove("still");
      }, calm());
    };

    const down = (e: PointerEvent) => {
      if (mode || e.button || !e.isPrimary) return;
      const target = e.target as HTMLElement;
      const el = target.closest<HTMLElement>("[data-song]");
      const grip = !!target.closest(".grip");
      if (!el) return;
      if (!grip && e.pointerType === "mouse") return;
      row = el;
      id = e.pointerId;
      x0 = x = e.clientX;
      y0 = y = e.clientY;
      dx = fast = 0;
      mode = "wait";
      if (grip) lift();
      // A swipe may start on a button, because they fill the side where it starts. Holding one does not lift the song.
      else if (!target.closest(".icon-btn")) hold = window.setTimeout(lift, HOLD);
    };
    const move = (e: PointerEvent) => {
      if (e.pointerId !== id || !row) return;
      const before = x;
      const passed = Math.max(1, e.timeStamp - seen);
      x = e.clientX;
      y = e.clientY;
      if (mode === "wait") {
        const ax = Math.abs(x - x0);
        const ay = Math.abs(y - y0);
        if (ax < STILL && ay < STILL) return;
        window.clearTimeout(hold);
        if (x < x0 && ax > ay * 1.5) {
          mode = "swipe";
          root.setPointerCapture(id);
          row.classList.add("swiped");
          x0 = x;
        } else return reset();
      }
      if (mode !== "swipe") return;
      fast = (x - before) / passed;
      seen = e.timeStamp;
      dx = Math.min(0, x - x0);
      row.style.setProperty("--swipe", `${dx}px`);
    };
    const up = (e: PointerEvent) => {
      if (e.pointerId !== id || !row) return;
      if (mode === "drag") {
        place();
        const [a, b] = [at, to];
        row.style.transition = "transform 0.18s cubic-bezier(0.2, 0.8, 0.2, 1)";
        shift(row, (b - a) * pitch);
        settle(() => a !== b && edit.current((l) => moved(l, a, b)));
      } else if (mode === "swipe") {
        const gone = dx < -row.offsetWidth * 0.35 || (dx < -40 && fast < -0.6);
        const all = rows();
        const i = all.indexOf(row);
        row.classList.add("let-go");
        row.style.setProperty("--swipe", gone ? "-100%" : "0px");
        if (gone) {
          const height = row.offsetHeight;
          root.classList.add("moving");
          for (const el of all.slice(i + 1, i + 16)) shift(el, -height);
        }
        const el = row;
        settle(() => {
          el.classList.remove("let-go");
          el.style.removeProperty("--swipe");
          if (gone) remove(i);
        });
      } else reset();
    };
    const cancel = (e: PointerEvent) => {
      if (e.pointerId !== id || mode === "end") return;
      row?.style.removeProperty("--swipe");
      reset();
    };
    // A held song must not scroll the page or open the browser's own menu.
    const touch = (e: TouchEvent) => mode === "drag" && e.cancelable && e.preventDefault();
    const menu = (e: Event) => mode && e.preventDefault();
    const click = (e: MouseEvent) => {
      if (!cleared.current) return;
      e.preventDefault();
      e.stopPropagation();
    };
    root.addEventListener("pointerdown", down);
    root.addEventListener("pointermove", move);
    root.addEventListener("pointerup", up);
    root.addEventListener("pointercancel", cancel);
    root.addEventListener("touchmove", touch, { passive: false });
    root.addEventListener("contextmenu", menu);
    root.addEventListener("click", click, true);
    return () => {
      reset();
      root.removeEventListener("pointerdown", down);
      root.removeEventListener("pointermove", move);
      root.removeEventListener("pointerup", up);
      root.removeEventListener("pointercancel", cancel);
      root.removeEventListener("touchmove", touch);
      root.removeEventListener("contextmenu", menu);
      root.removeEventListener("click", click, true);
    };
  }, [remove]);

  return (
    <div className={`list sortable ${handles ? "handles" : ""}`} ref={box}>
      {tracks.map((t, i) => (
        <div key={t.id} data-song={t.id}>
          <TrackRow
            track={t}
            list={tracks}
            from={from}
            index={numbered ? i + 1 : undefined}
            onRemove={() => remove(i)}
            extra={
              <>
                {handles && (
                  <button type="button" className="icon-btn" aria-label={`Remove ${t.title}`} onClick={() => remove(i)}>
                    <CloseIcon size={18} />
                  </button>
                )}
                <button
                  type="button"
                  className="icon-btn grip"
                  aria-label={`Move ${t.title}. Use the up and down arrow keys.`}
                  onKeyDown={(e) => {
                    const by = e.key === "ArrowUp" ? -1 : e.key === "ArrowDown" ? 1 : 0;
                    if (!by) return;
                    e.preventDefault();
                    onEdit((l) => moved(l, i, i + by));
                  }}
                >
                  <GripIcon />
                </button>
              </>
            }
          />
        </div>
      ))}
    </div>
  );
}
