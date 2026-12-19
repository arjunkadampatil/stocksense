// Captures README screenshots from the running preview build (npm run preview, API on :8080 with demo data).
import { chromium } from '@playwright/test';

const OUT = new URL('../../docs/screenshots/', import.meta.url);
const BASE = process.env.BASE_URL ?? 'http://localhost:4178';

const browser = await chromium.launch({ channel: 'chrome' });
async function shoot(name, { path, theme = 'light', width = 1440, height = 900, role = 'manager', setup } = {}) {
  const context = await browser.newContext({ viewport: { width, height }, deviceScaleFactor: width < 500 ? 2 : 1, colorScheme: theme });
  await context.addInitScript((t) => localStorage.setItem('theme', t), theme);
  const page = await context.newPage();
  if (role) {
    await page.goto(`${BASE}/login`);
    await page.getByRole('button', { name: new RegExp(`Sign in as ${role}`) }).click();
    await page.getByRole('heading', { level: 1, name: /Good to see you/ }).waitFor();
  }
  await page.goto(`${BASE}${path}`);
  await page.locator('h1').first().waitFor();
  if (setup) await setup(page);
  await page.waitForTimeout(1500);
  await page.screenshot({ path: new URL(`${name}.png`, OUT).pathname.replace(/^\/([A-Z]:)/, '$1') });
  await context.close();
}

await shoot('login', { path: '/login', role: null });
await shoot('overview', { path: '/' });
await shoot('overview-dark', { path: '/', theme: 'dark' });
await shoot('products', { path: '/products?lowStock=true' });
await shoot('product-detail', { path: '/products', setup: async (p) => { await p.locator('tbody a').first().click(); await p.getByRole('heading', { name: 'Movement ledger' }).waitFor(); } });
await shoot('record-movement', { path: '/movements/new', role: 'staff' });
await shoot('sales-order', { path: '/sales-orders?status=RESERVED', setup: async (p) => { await p.locator('tbody a').first().click(); await p.getByText('Stock reserved').waitFor(); } });
await shoot('alerts', { path: '/alerts' });
await shoot('mobile-overview', { path: '/', width: 360, height: 780 });
await shoot('mobile-products-dark', { path: '/products', width: 360, height: 780, theme: 'dark' });
await browser.close();
