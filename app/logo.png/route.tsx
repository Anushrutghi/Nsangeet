// The logo as a picture: /logo.png?from=ebebeb&to=101010&size=192&shape=tile
// Phones ask for it when WUBZ is added to the home screen.

import { ImageResponse } from "next/og";
import { logoSvg, readLogo } from "../lib/logo";

const SIZES = [180, 192, 512];

export function GET(request: Request) {
  const query = new URL(request.url).searchParams;
  const colors = readLogo(query);
  const size = Number(query.get("size"));
  const shape = query.get("shape") ?? "tile";
  if (!colors || !SIZES.includes(size) || (shape !== "tile" && shape !== "full" && shape !== "safe")) return new Response("Unknown logo", { status: 400 });
  const src = `data:image/svg+xml;base64,${Buffer.from(logoSvg(colors.from, colors.to, shape)).toString("base64")}`;
  // eslint-disable-next-line @next/next/no-img-element, jsx-a11y/alt-text -- drawn into a PNG, not shown on a page
  return new ImageResponse(<img src={src} width={size} height={size} />, {
    width: size,
    height: size,
    headers: { "Cache-Control": "public, max-age=31536000, immutable" },
  });
}
