type P = { size?: number };

const svg = (size: number, d: string) => (
  <svg width={size} height={size} viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
    <path d={d} />
  </svg>
);

export const PlayIcon = ({ size = 22 }: P) => svg(size, "M8 5v14l11-7z");
export const PauseIcon = ({ size = 22 }: P) => svg(size, "M6 19h4V5H6v14zm8-14v14h4V5h-4z");
export const PrevIcon = ({ size = 20 }: P) => svg(size, "M6 6h2v12H6zm3.5 6l8.5 6V6z");
export const NextIcon = ({ size = 20 }: P) => svg(size, "M6 18l8.5-6L6 6v12zM16 6v12h2V6h-2z");
export const PlusIcon = ({ size = 18 }: P) => svg(size, "M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z");
export const CloseIcon = ({ size = 16 }: P) =>
  svg(size, "M19 6.41 17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12z");
export const ShuffleIcon = ({ size = 18 }: P) =>
  svg(
    size,
    "M10.59 9.17 5.41 4 4 5.41l5.17 5.17 1.42-1.41zM14.5 4l2.04 2.04L4 18.59 5.41 20 17.96 7.46 20 9.5V4h-5.5zm.33 9.41-1.41 1.41 3.13 3.13L14.5 20H20v-5.5l-2.04 2.04-3.13-3.13z"
  );

// Material Symbols-style paths for the app shell.
export const HomeIcon = ({ size = 24, filled = false }: P & { filled?: boolean }) =>
  svg(size, filled ? "M4 21V9l8-6 8 6v12h-6v-7h-4v7z" : "M6 19h3v-6h6v6h3v-9l-6-4.5L6 10zm-2 2V9l8-6 8 6v12h-7v-6h-2v6z");
export const SearchNavIcon = ({ size = 24 }: P) =>
  svg(size, "M19.6 21l-6.3-6.3A6.1 6.1 0 0 1 9.5 16q-2.73 0-4.61-1.89T3 9.5t1.89-4.61T9.5 3t4.61 1.89T16 9.5a6.1 6.1 0 0 1-1.3 3.8l6.3 6.3zM9.5 14q1.88 0 3.19-1.31T14 9.5t-1.31-3.19T9.5 5 6.31 6.31 5 9.5t1.31 3.19T9.5 14");
export const LibraryNavIcon = ({ size = 24, filled = false }: P & { filled?: boolean }) =>
  svg(size, filled ? "M8 16h12V4H8zm-4 4V6h2v12h12v2zm8-7.5q.6 0 1.05-.42T13.5 11V7h2V5.5h-3v4.05a1.5 1.5 0 1 0-.5 2.95" : "M12.5 12.5q.63 0 1.06-.44T14 11V6h3V4h-4v5.4a1.5 1.5 0 0 0-.5-.08q-.82 0-1.41.58T10.5 11.4t.59 1.5 1.41.6M8 18q-.82 0-1.41-.59T6 16V4q0-.82.59-1.41T8 2h12q.82 0 1.41.59T22 4v12q0 .82-.59 1.41T20 18zm0-2h12V4H8zm-4 6q-.82 0-1.41-.59T2 20V6h2v14h14v2z");
export const HeartIcon = ({ size = 24, filled = false }: P & { filled?: boolean }) =>
  svg(size, filled ? "m12 21-1.45-1.3C5.4 15.03 2 11.95 2 8.5 2 5.67 4.22 3.5 7 3.5c1.54 0 3.04.72 4 1.86A5.3 5.3 0 0 1 15 3.5c2.78 0 5 2.17 5 5 0 3.45-3.4 6.53-8.55 11.2z" : "m12 21-1.45-1.3C5.4 15.03 2 11.95 2 8.5 2 5.67 4.22 3.5 7 3.5c1.54 0 3.04.72 4 1.86A5.3 5.3 0 0 1 15 3.5c2.78 0 5 2.17 5 5 0 3.45-3.4 6.53-8.55 11.2zm0-2.7c4.76-4.31 7-6.6 7-8.8 0-1.72-1.28-3-3-3-1.33 0-2.62.86-3.07 2.04h-1.87C10.62 7.36 9.33 6.5 8 6.5c-1.72 0-3 1.28-3 3 0 2.2 2.24 4.49 7 8.8");
export const RepeatIcon = ({ size = 24, one = false }: P & { one?: boolean }) =>
  svg(size, one ? "M7 22l-4-4 4-4 1.4 1.45L6.85 17H17v-4h2v6H6.85l1.55 1.55zM5 11V5h12.15L15.6 3.45 17 2l4 4-4 4-1.4-1.45L17.15 7H7v4zm6.5 4V10.5H10V9h3v6z" : "M7 22l-4-4 4-4 1.4 1.45L6.85 17H17v-4h2v6H6.85l1.55 1.55zM5 11V5h12.15L15.6 3.45 17 2l4 4-4 4-1.4-1.45L17.15 7H7v4z");
export const MoreIcon = ({ size = 24 }: P) =>
  svg(size, "M12 20q-.82 0-1.41-.59T10 18t.59-1.41T12 16t1.41.59T14 18t-.59 1.41T12 20m0-6q-.82 0-1.41-.59T10 12t.59-1.41T12 10t1.41.59T14 12t-.59 1.41T12 14m0-6q-.82 0-1.41-.59T10 6t.59-1.41T12 4t1.41.59T14 6t-.59 1.41T12 8");
export const ChevronDownIcon = ({ size = 28 }: P) => svg(size, "M12 15.4 6 9.4 7.4 8l4.6 4.6L16.6 8 18 9.4z");
export const BackIcon = ({ size = 24 }: P) => svg(size, "m7.83 13 5.6 5.6L12 20l-8-8 8-8 1.43 1.4-5.6 5.6H20v2z");
export const PlayNextIcon = ({ size = 20 }: P) => svg(size, "M3 10h11v2H3zm0-4h11v2H3zm0 8h7v2H3zm13-1v8l6-4z");
export const RemixIcon = ({ size = 24 }: P) => svg(size, "M7 18V6h2v12zm4 4V2h2v20zm-8-8v-4h2v4zm12 4V6h2v12zm4-4v-4h2v4z");
export const ThemeIcon = ({ size = 24 }: P) => svg(size, "M12 22a10 10 0 1 1 0-20 10 10 0 0 1 0 20m0-2V4a8 8 0 0 0 0 16");
