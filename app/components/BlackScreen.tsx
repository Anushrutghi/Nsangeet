"use client";

import { useEffect, useRef, useState } from "react";
import styles from "./BlackScreen.module.css";
import { toast } from "./ui";

const TWICE = 450;

/**
 * A black screen that stays awake, so YouTube's player goes on where a locked phone would stop it.
 * Touches do nothing but show how to leave: two quick taps.
 */
export default function BlackScreen({ title, onClose }: { title: string; onClose: () => void }) {
  const box = useRef<HTMLDialogElement | null>(null);
  const last = useRef(0);
  const [touched, setTouched] = useState(0);
  const [hint, setHint] = useState(true);

  useEffect(() => {
    box.current?.showModal();
    let lock: WakeLockSentinel | null = null;
    let gone = false;
    // The browser lets go of it whenever the page is hidden.
    const stayOn = async () => {
      if (document.visibilityState !== "visible" || (lock && !lock.released)) return;
      try {
        const got = await navigator.wakeLock.request("screen");
        if (gone) void got.release();
        else lock = got;
      } catch {
        if (gone || document.visibilityState !== "visible") return;
        toast("This browser can’t keep the screen on, so the phone may lock and stop the song.");
        onClose();
      }
    };
    void stayOn();
    document.addEventListener("visibilitychange", stayOn);
    return () => {
      gone = true;
      document.removeEventListener("visibilitychange", stayOn);
      void lock?.release();
    };
  }, [onClose]);

  useEffect(() => {
    const timer = window.setTimeout(() => setHint(false), 3500);
    return () => window.clearTimeout(timer);
  }, [touched]);

  const tap = (e: React.PointerEvent) => {
    if (e.timeStamp - last.current < TWICE) return onClose();
    last.current = e.timeStamp;
    setHint(true);
    setTouched((n) => n + 1);
  };

  return (
    <dialog ref={box} className={styles.black} aria-label="Black screen" onPointerUp={tap} onClose={onClose}>
      <div className={styles.hint} data-on={hint}>
        <p>{title}</p>
        <p>Tap twice to go back. Don’t lock the phone.</p>
      </div>
    </dialog>
  );
}
