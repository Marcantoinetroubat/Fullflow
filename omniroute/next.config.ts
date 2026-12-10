import type { NextConfig } from "next";

const nextConfig: NextConfig = {
  reactStrictMode: true,
  transpilePackages: [
    "@omniroute/open-sse",
    "@omniroute/ui-kit",
    "@omniroute/browser-pool",
  ],
  outputFileTracingRoot: process.cwd(),
  experimental: {
    typedRoutes: false,
  },
};

export default nextConfig;
