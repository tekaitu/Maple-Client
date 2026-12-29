import { defineConfig } from "vitest/config";
import react from "@vitejs/plugin-react";

export default defineConfig({
  plugins: [react()],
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
  build: { target: "es2020", outDir: "dist" },
  // Component tests opt in to jsdom with a `// @vitest-environment jsdom` comment.
  test: { environment: "node", setupFiles: ["tests/helpers/setup.ts"], include: ["tests/**/*.test.{ts,tsx}"], testTimeout: 15000, hookTimeout: 15000, maxWorkers: 4 },
});
