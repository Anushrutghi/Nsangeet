import type { CSSProperties } from "react";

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

/**
 * The logo's bars drop, then hit twice like a bass, once, when the page opens.
 * The Android app plays the same opening (Opening.kt), with the same times as globals.css.
 */
export default function Opening() {
  return (
    <div className="opening" aria-hidden="true">
      <i />
      <i />
      <svg viewBox="0 0 512 512">
        <defs>
          <linearGradient id="opening-tile" x1="0" y1="0" x2="1" y2="1">
            <stop offset="0" stopColor="#FF8A3D" />
            <stop offset="1" stopColor="#E8284F" />
          </linearGradient>
          <clipPath id="opening-bars">
            <rect x="78" y="115" width="356" height="397" />
          </clipPath>
        </defs>
        <rect width="512" height="512" rx="112" fill="url(#opening-tile)" />
        {/* Full-length bars that slide out from under the beam, so their round ends keep their shape. */}
        <g clipPath="url(#opening-bars)">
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
      <p>
        {[..."WUBZ"].map((letter, i) => (
          <span key={letter} style={{ animationDelay: `${(i < 2 ? 620 : 940) + (i % 2) * 60}ms` }}>
            {letter}
          </span>
        ))}
      </p>
    </div>
  );
}
