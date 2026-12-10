import { fileURLToPath } from "node:url";
import { defineConfig } from "vitest/config";

const root = fileURLToPath(new URL(".", import.meta.url));

export default defineConfig({
  test: {
    environment: "node",
    include: ["tests/**/*.test.ts"],
  },
  resolve: {
    alias: {
      "@": fileURLToPath(new URL("./src", import.meta.url)),
      "@omniroute/open-sse": fileURLToPath(new URL("./open-sse/index.ts", import.meta.url)),
      "@omniroute/ui-kit": fileURLToPath(new URL("./packages/ui-kit/src/index.tsx", import.meta.url)),
    },
  },
  root,
});
