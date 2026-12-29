import { defineConfig } from "vitest/config";
import react from "@vitejs/plugin-react";
import { rmSync } from "node:fs";
import type { Plugin } from "vite";

/**
 * `public/assets/aistudio` holds design exports, lock files and pasted build logs that no screen uses.
 * Everything in dist is compiled into the launcher, so the folder stays in the repository but not in the app.
 */
function leaveOutDesignExports(): Plugin {
  return {
    name: "leave-out-design-exports",
    apply: "build",
    closeBundle: () => rmSync("dist/assets/aistudio", { recursive: true, force: true }),
  };
}

export default defineConfig({
  plugins: [react(), leaveOutDesignExports()],
  clearScreen: false,
  server: {
    host: "0.0.0.0",
    port: 3000,
    strictPort: true,
    allowedHosts: true,
    // Rust builds write executable and generated HTML files under src-tauri/target.
    // They are not frontend sources and must not trigger Vite reloads or file-watch errors.
    watch: { ignored: ["**/src-tauri/target/**"] },
  },
  build: {
    target: "es2020",
    outDir: "dist",
    // The desktop window's security policy blocks data: fonts, so small font files stay files.
    assetsInlineLimit: (file) => (/\.woff2?$/.test(file) ? false : undefined),
  },
  // Component tests opt in to jsdom with a `// @vitest-environment jsdom` comment.
  test: { environment: "node", setupFiles: ["tests/helpers/setup.ts"], include: ["tests/**/*.test.{ts,tsx}"], testTimeout: 15000, hookTimeout: 15000, maxWorkers: 4 },
});
