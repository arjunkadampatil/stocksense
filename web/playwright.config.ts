import { defineConfig, devices } from '@playwright/test';

// Needs the API on :8080 with demo data (see README); `npm run preview` serves the production build and proxies /api to it.
export default defineConfig({
  testDir: './e2e',
  timeout: 60_000,
  retries: process.env.CI ? 1 : 0,
  workers: 1,
  reporter: process.env.CI ? [['list'], ['html', { open: 'never' }]] : 'list',
  use: { baseURL: 'http://localhost:4178', channel: 'chrome', trace: 'retain-on-failure' },
  projects: [
    { name: 'desktop', use: { ...devices['Desktop Chrome'], channel: 'chrome' } },
    { name: 'mobile-360', use: { ...devices['Pixel 5'], viewport: { width: 360, height: 780 }, channel: 'chrome' } },
  ],
  webServer: { command: 'npm run preview', url: 'http://localhost:4178', reuseExistingServer: !process.env.CI, timeout: 60_000 },
});
