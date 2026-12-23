// The WUBZ logo as a file, in any two colors: for the browser tab and the home screen.

export const LOGO = { from: "#ebebeb", to: "#101010" };
export const isColor = (v: unknown): v is string => typeof v === "string" && /^#[0-9a-f]{6}$/i.test(v);

/** White bars, or dark ones when the logo's colors are light. */
export function logoInk(from: string, to: string) {
  const light = (hex: string) => {
    const n = parseInt(hex.slice(1), 16);
    return (n >> 16) * 0.3 + ((n >> 8) & 255) * 0.59 + (n & 255) * 0.11;
  };
  return light(from) + light(to) > 340 ? "#080b14" : "#ffffff";
}

/** tile: round corners. full: to the edges, for phones that cut their own shape. safe: the same, with room for a circle. */
export function logoSvg(from: string, to: string, shape: "tile" | "full" | "safe" = "tile") {
  const bars = [90, 210, 300, 160, 300, 210, 90].map((h, i) => `<rect x="${104 + i * 46}" y="115" width="28" height="${h}" rx="14"/>`).join("");
  const room = shape === "safe" ? ' transform="translate(51.2 51.2) scale(0.8)"' : "";
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512"><defs><linearGradient id="t" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="${from}"/><stop offset="1" stop-color="${to}"/></linearGradient></defs><rect width="512" height="512" rx="${shape === "tile" ? 112 : 0}" fill="url(#t)"/><g fill="${logoInk(from, to)}"${room}><rect x="78" y="97" width="356" height="36" rx="18"/>${bars}</g></svg>`;
}

/** The colors in an address: ?from=ebebeb&to=101010 */
export const logoQuery = (from: string, to: string) => `from=${from.slice(1)}&to=${to.slice(1)}`;
export function readLogo(query: URLSearchParams) {
  const from = `#${query.get("from")}`;
  const to = `#${query.get("to")}`;
  return isColor(from) && isColor(to) ? { from, to } : null;
}

/** public/manifest.webmanifest without its icons. A test keeps them the same. */
export const APP = {
  name: "WUBZ",
  short_name: "WUBZ",
  description: "WUBZ: 350 Nepali, Hindi & English hits with synced lyrics, AutoMix and DJ decks. Created by Anushrut Ghimire.",
  start_url: "/",
  scope: "/",
  display: "standalone",
  orientation: "portrait",
  background_color: "#0b0a0c",
  theme_color: "#0b0a0c",
};
