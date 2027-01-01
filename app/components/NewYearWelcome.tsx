"use client";

import { useEffect, useState, type CSSProperties } from "react";
import { welcomeIsActive } from "../lib/new-year";
import "./NewYearWelcome.css";

const colors = ["#a3f536", "#ffd75e", "#60d9f6", "#d6a5ff", "#ffffff", "#ff8f91"];
const confetti = Array.from({ length: 72 }, (_, index) => {
  const i = index % 36;
  const side = index < 36 ? -1 : 1;
  const angle = (i * 137.508) * Math.PI / 180;
  const distance = 24 + (i * 17 % 48);
  return {
    "--x": `${-side * (14 + distance * Math.abs(Math.cos(angle)))}vw`,
    "--y": `-${15 + distance * Math.abs(Math.sin(angle))}vh`,
    "--fall": `${12 + (i * 9 % 52)}vh`,
    "--left": side < 0 ? "4%" : "96%",
    "--color": colors[index % colors.length],
    "--delay": `${(i % 9) * 28}ms`,
    "--rotate": `${side * (180 + i * 37 % 540)}deg`,
    "--shape": i % 3 === 0 ? "50%" : "2px",
  } as CSSProperties;
});

export default function NewYearWelcome() {
  const [visible, setVisible] = useState(false);

  useEffect(() => {
    if (!welcomeIsActive(Date.now())) return;
    // The existing WUBZ logo opening takes 1.56s. Don't interrupt it.
    const show = window.setTimeout(() => setVisible(true), 1600);
    const hide = window.setTimeout(() => setVisible(false), 8600);
    return () => {
      window.clearTimeout(show);
      window.clearTimeout(hide);
    };
  }, []);

  if (!visible) return null;

  return (
    <div className="wubz-new-year">
      <div className="wubz-new-year-confetti" aria-hidden="true">
        {confetti.map((style, i) => <i key={i} style={style} />)}
      </div>
      <aside className="wubz-new-year-card" aria-label="New Year greeting">
        <button type="button" className="wubz-new-year-close" aria-label="Dismiss New Year greeting" onClick={() => setVisible(false)}>×</button>
        <div className="wubz-new-year-kicker">WUBZ CELEBRATES</div>
        <div role="status" aria-live="polite">
          <h2>Happy New Year <strong>2027</strong></h2>
          <p>New year. New memories. Same love for music.</p>
        </div>
        <button type="button" className="wubz-new-year-action" onClick={() => setVisible(false)}>Let’s listen <span aria-hidden="true">↗</span></button>
      </aside>
    </div>
  );
}
