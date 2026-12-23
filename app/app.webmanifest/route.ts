// The web app's description with the logo in someone's own colors. Everyone else gets public/manifest.webmanifest.

import { APP, logoQuery, readLogo } from "../lib/logo";

export function GET(request: Request) {
  const colors = readLogo(new URL(request.url).searchParams);
  if (!colors) return new Response("Unknown logo", { status: 400 });
  const icon = (size: number, shape: "tile" | "safe") => ({
    src: `/logo.png?${logoQuery(colors.from, colors.to)}&size=${size}&shape=${shape}`,
    sizes: `${size}x${size}`,
    type: "image/png",
    purpose: shape === "safe" ? "maskable" : "any",
  });
  return Response.json(
    { ...APP, icons: [icon(192, "tile"), icon(512, "tile"), icon(512, "safe")] },
    { headers: { "Content-Type": "application/manifest+json", "Cache-Control": "public, max-age=3600" } },
  );
}
