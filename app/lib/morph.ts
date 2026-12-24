// One picture turns into the next: a cover grows into its page, and the small
// player into the big one. Uses the browser's own view transitions around this
// app's own router. Browsers without them keep the plain slide, and so do weak devices:
// the slide needs no work from the processor while it runs.

import { isWeak } from "./device";

export type Morph = "page" | "player";

/** The picture inside what was last pressed: it grows into the page that opens. */
let pressed: HTMLElement | null = null;
let arrived: (() => void) | null = null;
let turn = 0;

const PICTURES = ".mosaic, .artist-pic";
const HERO = ".playlist-hero .mosaic, .artist-hero > img";

export function watchPresses() {
  const onClick = (e: MouseEvent) => {
    pressed = (e.target as Element).closest?.("button, a")?.querySelector<HTMLElement>(PICTURES) ?? null;
  };
  document.addEventListener("click", onClick, true);
  return () => document.removeEventListener("click", onClick, true);
}

/** The new screen is on the page. */
export const landed = () => arrived?.();

const allowed = () =>
  typeof document.startViewTransition === "function" &&
  document.visibilityState === "visible" &&
  document.documentElement.dataset.motion !== "false" &&
  !isWeak() &&
  !matchMedia("(prefers-reduced-motion: reduce)").matches;

const name = (el: Element | null | undefined, value: string) => (el as HTMLElement | null)?.style.setProperty("view-transition-name", value);

/** `change` runs between the picture before and the picture after. A page change is over once `landed` is called. */
export function morph(kind: Morph, change: () => void) {
  if (!allowed()) return change();
  const mine = ++turn;
  const root = document.documentElement;
  const from = kind === "page" ? pressed : null;
  // On the way back the page's cover shrinks into the picture it came from.
  const hero = kind === "page" && !from ? document.querySelector(HERO) : null;
  pressed = null;
  root.dataset.morph = kind;
  if (from) name(from, "hero");
  if (hero) name(hero, "hero");
  const t = document.startViewTransition(async () => {
    if (kind === "page") {
      const wait = new Promise<void>((done) => {
        arrived = done;
        // Never hold the screen still for long.
        window.setTimeout(done, 350);
      });
      change();
      await wait;
      arrived = null;
    } else change();
    name(from, "");
    name(hero, "");
    if (from) {
      name(document.querySelector(HERO), "hero");
      origin = from;
    } else if (hero && origin?.isConnected && origin.offsetParent) name(origin, "hero");
  });
  const nothing = () => {};
  t.ready.catch(nothing);
  t.updateCallbackDone.catch(nothing);
  void t.finished.catch(nothing).then(() => {
    if (mine !== turn) return;
    delete root.dataset.morph;
    document.querySelectorAll<HTMLElement>(`${PICTURES}, ${HERO}`).forEach((el) => el.style.removeProperty("view-transition-name"));
  });
}
let origin: HTMLElement | null = null;
