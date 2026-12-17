/// <reference types="vitest/config" />
import react from "@vitejs/plugin-react";
import { copyFileSync, mkdirSync, readFileSync } from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { defineConfig, type Plugin } from "vite";

const here = path.dirname(fileURLToPath(import.meta.url));
const outDir = path.join(here, "dist");
const assetDir = path.resolve(here, "../../data/src/main/assets/web-upload");

function publishAssets(): Plugin {
  return {
    name: "publish-web-upload-assets",
    apply: "build",
    closeBundle() {
      const html = readFileSync(path.join(outDir, "index.html"), "utf8");
      if (!html.includes('src="/app.js"') || !html.includes('href="/style.css"')) {
        throw new Error(`构建结果必须引用 /app.js 与 /style.css，实际页面是：\n${html}`);
      }
      if (/<script(?![^>]*\bsrc=)/i.test(html)) {
        throw new Error("index.html 含内联脚本，页面 CSP 不会放行");
      }
      for (const file of ["app.js", "style.css"]) {
        const text = readFileSync(path.join(outDir, file), "utf8");
        if (/fonts\.googleapis|fonts\.gstatic|unpkg\.com|cdnjs\.|esm\.sh|jsdelivr|cdn\.jsdelivr/.test(text)) {
          throw new Error(`${file} 含外部资源地址，Wi-Fi 页面必须完全离线`);
        }
      }
      mkdirSync(assetDir, { recursive: true });
      for (const file of ["index.html", "app.js", "style.css"]) {
        copyFileSync(path.join(outDir, file), path.join(assetDir, file));
      }
    },
  };
}

export default defineConfig({
  base: "/",
  plugins: [react(), publishAssets()],
  resolve: { alias: { "@": path.join(here, "src") } },
  build: {
    outDir,
    emptyOutDir: true,
    cssCodeSplit: false,
    sourcemap: false,
    modulePreload: false,
    assetsInlineLimit: 0,
    rollupOptions: {
      output: {
        inlineDynamicImports: true,
        entryFileNames: "app.js",
        chunkFileNames: "app.js",
        assetFileNames: (info) => (info.names?.some((name) => name.endsWith(".css")) || info.name?.endsWith(".css") ? "style.css" : "[name][extname]"),
      },
    },
  },
  test: {
    environment: "jsdom",
    setupFiles: "./test/setup.ts",
    include: ["src/**/*.test.ts", "src/**/*.test.tsx", "scripts/**/*.test.ts"],
  },
});
