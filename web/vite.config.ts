/// <reference types="vitest/config" />
import tailwindcss from '@tailwindcss/vite';
import react from '@vitejs/plugin-react';
import { defineConfig, type Plugin } from 'vite';
import vercel from './vercel.json' with { type: 'json' };

// The API runs separately (Spring Boot locally, Render in production); dev and preview proxy /api to it like Vercel does.
const API = process.env.API_URL ?? 'http://127.0.0.1:8080';
const proxy = { '/api': { target: API, changeOrigin: true } };
const prodHeaders = Object.fromEntries(vercel.headers[0].headers.map((h) => [h.key, h.value]));

function preloadFonts(): Plugin {
  return {
    name: 'preload-fonts',
    apply: 'build',
    transformIndexHtml(_html, ctx) {
      const files = Object.keys(ctx.bundle ?? {}).filter((f) => /(inter|plus-jakarta-sans)-latin-wght-normal-.*\.woff2$/.test(f));
      return files.map((f) => ({ tag: 'link', attrs: { rel: 'preload', href: `/${f}`, as: 'font', type: 'font/woff2', crossorigin: '' }, injectTo: 'head' }));
    },
  };
}

export default defineConfig({
  plugins: [react(), tailwindcss(), preloadFonts()],
  server: { proxy },
  preview: { proxy, headers: prodHeaders },
  build: { target: 'es2022' },
  test: {
    environment: 'jsdom',
    setupFiles: ['./src/test/setup.ts'],
    include: ['src/**/*.test.{ts,tsx}'],
    coverage: { provider: 'v8', include: ['src/**'], exclude: ['src/**/*.test.*', 'src/test/**', 'src/main.tsx'] },
  },
});
