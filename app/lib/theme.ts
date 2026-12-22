// Black, white, or whatever the device uses. Kept on <html data-theme>, which
// THEME_SCRIPT sets before the first paint so the page never flashes.

export type Theme = "black" | "white" | "auto";

export const THEMES: { id: Theme; label: string }[] = [
  { id: "black", label: "Black" },
  { id: "white", label: "White" },
  { id: "auto", label: "Same as device" },
];

const KEY = "wubz-theme";
const listeners = new Set<() => void>();

export const THEME_SCRIPT = `try{document.documentElement.dataset.theme=localStorage.getItem("${KEY}")||"black"}catch(e){}`;

export const themeStore = {
  subscribe(fn: () => void) {
    listeners.add(fn);
    return () => {
      listeners.delete(fn);
    };
  },
  get: () => (document.documentElement.dataset.theme ?? "black") as Theme,
  server: () => "black" as Theme,
};

export function setTheme(t: Theme) {
  document.documentElement.dataset.theme = t;
  try {
    localStorage.setItem(KEY, t);
  } catch {}
  listeners.forEach((l) => l());
}
