// Minimal typed wrapper around the YouTube IFrame API.

export type YTPlayer = {
  playVideo: () => void;
  pauseVideo: () => void;
  stopVideo: () => void;
  loadVideoById: (opts: { videoId: string; startSeconds?: number }) => void;
  getCurrentTime: () => number;
  getDuration: () => number;
  getPlayerState: () => number;
  seekTo: (seconds: number, allowSeekAhead: boolean) => void;
  setVolume: (v: number) => void;
  mute: () => void;
  unMute: () => void;
  setPlaybackRate: (r: number) => void;
  getAvailablePlaybackRates: () => number[];
  destroy: () => void;
};

type PlayerEvent = { target: YTPlayer; data: number };

declare global {
  interface Window {
    YT?: {
      loaded?: number;
      Player: new (
        el: string | HTMLElement,
        opts: {
          width?: number;
          height?: number;
          videoId?: string;
          playerVars?: Record<string, unknown>;
          events?: {
            onReady?: (e: PlayerEvent) => void;
            onStateChange?: (e: PlayerEvent) => void;
            onError?: (e: PlayerEvent) => void;
          };
        }
      ) => YTPlayer;
    };
  }
}

export const YT_STATE = {
  UNSTARTED: -1,
  ENDED: 0,
  PLAYING: 1,
  PAUSED: 2,
  BUFFERING: 3,
  CUED: 5,
} as const;

let loader: Promise<void> | null = null;

/** Resolves once window.YT.Player can be constructed. Loads the script once. */
export function loadYouTubeApi(): Promise<void> {
  if (typeof window === "undefined") return Promise.reject(new Error("ssr"));
  if (window.YT?.Player && window.YT.loaded === 1) return Promise.resolve();
  if (loader) return loader;
  loader = new Promise<void>((resolve, reject) => {
    const tag = document.createElement("script");
    tag.src = "https://www.youtube.com/iframe_api";
    tag.async = true;
    tag.onerror = () => {
      loader = null;
      reject(new Error("YouTube API failed to load"));
    };
    document.head.appendChild(tag);
    const started = Date.now();
    const poll = window.setInterval(() => {
      if (window.YT?.loaded === 1 && window.YT.Player) {
        window.clearInterval(poll);
        resolve();
      } else if (Date.now() - started > 15000) {
        window.clearInterval(poll);
        loader = null;
        reject(new Error("YouTube API timeout"));
      }
    }, 100);
  });
  return loader;
}
