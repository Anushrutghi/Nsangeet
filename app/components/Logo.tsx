import { useId, type CSSProperties } from "react";

/** Each bar of public/brand/wubz-mark.svg: left edge, length, and how far the two beats move it. */
const BARS = [
  [104, 90, 100, 40],
  [150, 210, -90, 70],
  [196, 300, -130, -110],
  [242, 160, 140, 90],
  [288, 300, -130, -110],
  [334, 210, -90, 70],
  [380, 90, 100, 40],
];

/** The logo, in the colors chosen in Settings (see applyLook). */
export default function Logo({ size }: { size?: number }) {
  const id = useId();
  return (
    <svg className="mark" viewBox="0 0 512 512" width={size} height={size} aria-hidden="true">
      <defs>
        <linearGradient id={`${id}tile`} x1="0" y1="0" x2="1" y2="1">
          <stop offset="0" style={{ stopColor: "var(--logo-from)" }} />
          <stop offset="1" style={{ stopColor: "var(--logo-to)" }} />
        </linearGradient>
        <clipPath id={`${id}bars`}>
          <rect x="78" y="115" width="356" height="397" />
        </clipPath>
      </defs>
      <rect width="512" height="512" rx="112" fill={`url(#${id}tile)`} />
      {/* Full-length bars that slide out from under the beam, so their round ends keep their shape. */}
      <g clipPath={`url(#${id}bars)`}>
        {BARS.map(([x, length, one, two], i) => (
          <rect
            key={x}
            className="bar"
            x={x}
            y={115 - 400}
            width="28"
            height="400"
            rx="14"
            style={{ "--length": `${length}px`, "--one": `${one}px`, "--two": `${two}px`, "--wait": `${80 + Math.abs(i - 3) * 40}ms` } as CSSProperties}
          />
        ))}
      </g>
      <rect x="78" y="97" width="356" height="36" rx="18" />
    </svg>
  );
}
