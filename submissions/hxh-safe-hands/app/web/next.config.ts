import type { NextConfig } from "next";
import os from "node:os";
import path from "node:path";

function getLocalNetworkIps(): string[] {
  const ips = new Set<string>(["127.0.0.1"]);
  for (const ifaces of Object.values(os.networkInterfaces())) {
    for (const iface of ifaces ?? []) {
      if (iface.family === "IPv4" && !iface.internal) {
        ips.add(iface.address);
      }
    }
  }
  return Array.from(ips);
}

const nextConfig: NextConfig = {
  /* config options here */
  allowedDevOrigins: getLocalNetworkIps(),
  experimental: {
    agentFeedback: true,
  },
  cacheComponents: true,
  partialPrefetching: true,
  turbopack: {
    root: path.resolve(process.cwd()),
    rules: {
      "*.css": {
        loaders: ["@tailwindcss/turbopack"],
      },
    },
  },
};

export default nextConfig;
