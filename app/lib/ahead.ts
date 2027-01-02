// What plays next, many songs ahead. The iPhone app needs it: behind a locked screen the page
// sleeps, and the app goes on by itself. Pure, tested in tests/ahead.test.ts.

type Item = { id: string };

export type Plan<T extends Item> = {
  now: T;
  /** The last song that came from the list: after songs from the queue, the list goes on from there. */
  anchor?: string;
  queue: T[];
  list: T[];
  shuffle: boolean;
  /** Start the list again when it ends. */
  all: boolean;
  /** Songs for when the list ends. */
  more: (last: T) => T[];
  /** The plan before this one. A shuffled order stays as it was. */
  before: T[];
  count?: number;
  random?: () => number;
};

export function ahead<T extends Item>({ now, anchor, queue, list, shuffle, all, more, before, count = 50, random = Math.random }: Plan<T>): T[] {
  const out = queue.filter((t) => t.id !== now.id);
  if (shuffle) {
    const waiting = new Set(out.map((t) => t.id));
    const inList = new Set(list.map((t) => t.id));
    for (const t of before) if (inList.has(t.id) && !waiting.has(t.id) && t.id !== now.id) out.push(t);
    while (out.length < count) {
      // Every song once before any comes again, and never the same one twice in a row.
      const used = new Set([now.id, ...out.map((t) => t.id)]);
      let round = list.filter((t) => !used.has(t.id));
      if (!round.length) round = [...list];
      for (let i = round.length - 1; i > 0; i--) {
        const j = Math.floor(random() * (i + 1));
        [round[i], round[j]] = [round[j], round[i]];
      }
      const last = out.at(-1)?.id ?? now.id;
      if (round.length > 1 && round[0].id === last) round.push(round.shift()!);
      if (!round.length || (round.length === 1 && round[0].id === last)) break;
      out.push(...round);
    }
    return out.slice(0, count);
  }
  let at = list.findIndex((t) => t.id === now.id);
  if (at < 0) at = list.findIndex((t) => t.id === anchor);
  out.push(...list.slice(at + 1));
  if (all) while (list.length > 1 && out.length < count) out.push(...list);
  else if (out.length < count) out.push(...more(list.at(-1) ?? now).filter((t) => t.id !== now.id));
  return out.slice(0, count);
}
