// Likes and recently played, persisted in localStorage. Exposed as an
// external store so server render (empty) and client hydrate cleanly.

type UserData = { likes: string[]; recents: string[] };

const KEY = "nsangeet-user-v1";
const EMPTY: UserData = { likes: [], recents: [] };

let data: UserData = EMPTY;
let loaded = false;
const listeners = new Set<() => void>();

function load() {
  if (loaded || typeof window === "undefined") return;
  loaded = true;
  try {
    const d = JSON.parse(localStorage.getItem(KEY) ?? "null") as Partial<UserData> | null;
    if (d) {
      data = {
        likes: Array.isArray(d.likes) ? d.likes.filter((x) => typeof x === "string") : [],
        recents: Array.isArray(d.recents) ? d.recents.filter((x) => typeof x === "string") : [],
      };
    }
  } catch {}
}

function commit(next: UserData) {
  data = next;
  try {
    localStorage.setItem(KEY, JSON.stringify(next));
  } catch {}
  listeners.forEach((l) => l());
}

export const userStore = {
  subscribe(fn: () => void) {
    load();
    listeners.add(fn);
    return () => {
      listeners.delete(fn);
    };
  },
  get(): UserData {
    load();
    return data;
  },
  server(): UserData {
    return EMPTY;
  },
};

export function toggleLike(id: string) {
  const likes = data.likes.includes(id) ? data.likes.filter((x) => x !== id) : [id, ...data.likes];
  commit({ ...data, likes });
}

export function pushRecent(id: string) {
  if (data.recents[0] === id) return;
  commit({ ...data, recents: [id, ...data.recents.filter((x) => x !== id)].slice(0, 60) });
}
