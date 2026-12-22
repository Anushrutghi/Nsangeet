// Pages are plain addresses (/discover, /playlist?id=…). They change without
// reloading, so the music never stops.

import { useSyncExternalStore } from "react";
import { morph } from "./morph";

const EVENT = "wubz-go";

export function go(to: string) {
  if (location.pathname + location.search === to) return;
  morph("page", () => {
    history.pushState(null, "", to);
    window.dispatchEvent(new Event(EVENT));
  });
}

const subscribe = (fn: () => void) => {
  // Swiping back on a phone already has its own movement.
  const back = (e: PopStateEvent) => (e.hasUAVisualTransition ? fn() : morph("page", fn));
  window.addEventListener("popstate", back);
  window.addEventListener(EVENT, fn);
  return () => {
    window.removeEventListener("popstate", back);
    window.removeEventListener(EVENT, fn);
  };
};

/** The address being shown, starting from the one the server rendered. */
export const usePath = (first: string) => useSyncExternalStore(subscribe, () => location.pathname + location.search, () => first);
