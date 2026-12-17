import type { NextConfig } from "next";

const nextConfig: NextConfig = {
  // Let phones on the local network use the dev server (e.g. http://192.168.0.104:3124).
  allowedDevOrigins: ["192.168.0.104"],
  images: {
    qualities: [75, 100],
  },
};

export default nextConfig;
