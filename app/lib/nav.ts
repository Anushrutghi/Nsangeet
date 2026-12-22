// Pages are plain addresses (/discover, /playlist?id=…). They change without
// reloading, so the music never stops.

import { useSyncExternalStore } from "react";

const EVENT = "wubz-go";

export function go(to: string) {
  if (location.pathname + location.search === to) return;
  history.pushState(null, "", to);
  window.dispatchEvent(new Event(EVENT));
}

const subscribe = (fn: () => void) => {
  window.addEventListener("popstate", fn);
  window.addEventListener(EVENT, fn);
  return () => {
    window.removeEventListener("popstate", fn);
    window.removeEventListener(EVENT, fn);
  };
};

/** The address being shown, starting from the one the server rendered. */
export const usePath = (first: string) => useSyncExternalStore(subscribe, () => location.pathname + location.search, () => first);
