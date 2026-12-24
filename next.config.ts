import type { NextConfig } from "next";

const dev = process.env.NODE_ENV === "development";

// What the page may load, and from where: its own files, YouTube's player and covers,
// and Spotify's sign-in. Inline scripts stay allowed because the pages are prerendered.
const policy = [
  "default-src 'self'",
  `script-src 'self' 'unsafe-inline' https://www.youtube.com${dev ? " 'unsafe-eval'" : ""}`,
  "style-src 'self' 'unsafe-inline'",
  "img-src 'self' data: blob: https://i.ytimg.com",
  "media-src 'self' blob:",
  "font-src 'self'",
  `connect-src 'self' https://accounts.spotify.com https://api.spotify.com${dev ? " ws:" : ""}`,
  "frame-src https://www.youtube.com https://www.youtube-nocookie.com",
  "worker-src 'self'",
  "manifest-src 'self'",
  "object-src 'none'",
  "base-uri 'self'",
  "form-action 'self'",
  "frame-ancestors 'self'",
].join("; ");

const nextConfig: NextConfig = {
  poweredByHeader: false,
  // Let phones on the local network use the dev server (e.g. http://192.168.0.104:3124).
  allowedDevOrigins: ["192.168.0.104"],
  images: {
    qualities: [75, 100],
  },
  headers: async () => [
    {
      source: "/(.*)",
      headers: [
        { key: "Content-Security-Policy", value: policy },
        { key: "X-Content-Type-Options", value: "nosniff" },
        // YouTube's player needs to know which website it is on.
        { key: "Referrer-Policy", value: "strict-origin-when-cross-origin" },
        { key: "Permissions-Policy", value: "camera=(), microphone=(), geolocation=(), payment=(), usb=()" },
      ],
    },
  ],
};

export default nextConfig;
