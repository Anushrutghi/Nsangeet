import Logo from "./Logo";

/**
 * The logo's bars drop, then hit twice like a bass, once, when the page opens.
 * The Android app plays the same opening (Opening.kt), with the same times as globals.css.
 */
export default function Opening() {
  return (
    <div className="opening" aria-hidden="true">
      <i />
      <i />
      <Logo />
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
