/** Moving songs in a list. Nothing here touches the page, so it can be tested. */

export function moved<T>(list: readonly T[], from: number, to: number): T[] {
  const next = [...list];
  if (from !== to && from >= 0 && from < list.length && to >= 0 && to < list.length) next.splice(to, 0, ...next.splice(from, 1));
  return next;
}

export const putBack = <T>(list: readonly T[], at: number, item: T): T[] => [...list.slice(0, at), item, ...list.slice(at)];

/** The place a row belongs to after it was pulled `dy` pixels away from place `from`. */
export const placeOf = (from: number, dy: number, row: number, count: number) => Math.min(count - 1, Math.max(0, from + Math.round(dy / row)));

const EDGE = 90;
const FASTEST = 1100;

/** How fast the list scrolls by itself, in pixels a second, when a row from `top` to `bottom` is held near an edge. */
export function edgeSpeed(top: number, bottom: number, viewTop: number, viewBottom: number) {
  const up = Math.min(1, (viewTop + EDGE - top) / EDGE);
  const down = Math.min(1, (bottom - (viewBottom - EDGE)) / EDGE);
  if (up > 0 && up >= down) return -FASTEST * up * up;
  return down > 0 ? FASTEST * down * down : 0;
}

/**
 * The songs that go on playing after the list they come from was changed from `before` to `after`.
 * Null when `playing` isn't that list. The song that is on stays, even if it was taken out.
 */
export function followed<T extends { id: string }>(playing: readonly T[], before: readonly T[], after: readonly T[], on?: string): T[] | null {
  const known = new Set(before.map((t) => t.id));
  const same = playing.filter((t) => known.has(t.id));
  // Besides the list itself there can only be a song that was taken out while it was on.
  if (!before.length || same.length !== before.length || playing.length > before.length + 1 || same.some((t, i) => t.id !== before[i].id)) return null;
  const next = [...after];
  playing.forEach((t, i) => {
    if (t.id === on && !next.some((x) => x.id === t.id)) next.splice(Math.min(i, next.length), 0, t);
  });
  return next;
}
