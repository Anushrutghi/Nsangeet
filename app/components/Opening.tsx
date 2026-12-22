/** [left edge, length] of each bar of the logo, from public/brand/wubz-glyph.svg. */
const BARS = [
  [104, 90],
  [150, 210],
  [196, 300],
  [242, 160],
  [288, 300],
  [334, 210],
  [380, 90],
];

/** The logo's bars drop and bounce like a sound wave, once, when the page opens. */
export default function Opening() {
  return (
    <div className="opening" aria-hidden="true">
      <svg viewBox="78 112 356 318">
        <rect x="78" y="112" width="356" height="36" rx="18" />
        {BARS.map(([x, h], i) => (
          <rect key={x} x={x} y="130" width="28" height={h} rx="14" style={{ animationDelay: `${180 + i * 35}ms` }} />
        ))}
      </svg>
    </div>
  );
}
