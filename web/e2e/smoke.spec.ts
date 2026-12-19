import { expect, test, type Page } from '@playwright/test';

const ROLES = ['admin', 'manager', 'staff'] as const;

/** Collects uncaught errors and console errors; each test expects none. */
function watchErrors(page: Page) {
  const errors: string[] = [];
  page.on('pageerror', (e) => errors.push(`pageerror: ${e.message}`));
  page.on('console', (m) => {
    if (m.type() === 'error') errors.push(`console: ${m.text()} (${m.location().url})`);
  });
  return errors;
}

async function signIn(page: Page, role: (typeof ROLES)[number]) {
  await page.goto('/login');
  await page.getByRole('button', { name: new RegExp(`Sign in as ${role}`) }).click();
  await expect(page.getByRole('heading', { level: 1, name: /Good to see you/ })).toBeVisible();
}

async function go(page: Page, link: string) {
  const menu = page.getByRole('button', { name: 'Open menu' });
  if (await menu.isVisible()) await menu.click();
  await page.getByRole('navigation', { name: 'Main' }).filter({ visible: true }).getByRole('link', { name: link }).click();
}

async function noHorizontalScroll(page: Page) {
  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
  expect(overflow, 'page scrolls sideways').toBeLessThanOrEqual(0);
}

for (const role of ROLES) {
  test(`${role} can open every page`, async ({ page }) => {
    const errors = watchErrors(page);
    await signIn(page, role);
    await expect(page.getByText('Stock value', { exact: true })).toBeVisible();
    await noHorizontalScroll(page);

    await go(page, 'Products');
    await expect(page.getByRole('heading', { level: 1, name: 'Products' })).toBeVisible();
    await page.locator('table a').first().click();
    await expect(page.getByRole('heading', { name: 'Movement ledger' })).toBeVisible();
    await expect(page.locator('table').last().locator('tbody tr').first()).toBeVisible();
    await noHorizontalScroll(page);

    await go(page, 'Stock ledger');
    await expect(page.getByRole('heading', { level: 1, name: 'Stock ledger' })).toBeVisible();
    await expect(page.locator('tbody tr').first()).toBeVisible();

    for (const [nav, heading] of [
      ['Purchase orders', 'Purchase orders'],
      ['Sales orders', 'Sales orders'],
    ]) {
      await go(page, nav);
      await expect(page.getByRole('heading', { level: 1, name: heading })).toBeVisible();
      await page.locator('tbody a').first().click();
      await expect(page.getByRole('link', { name: heading })).toBeVisible();
      await noHorizontalScroll(page);
    }

    await go(page, 'Alerts');
    await expect(page.getByRole('heading', { level: 1, name: 'Alerts' })).toBeVisible();

    const auditLink = page.getByRole('link', { name: 'Audit log' });
    if (role === 'admin') {
      await go(page, 'Audit log');
      await expect(page.getByRole('heading', { level: 1, name: 'Audit log' })).toBeVisible();
      await expect(page.locator('tbody tr').first()).toBeVisible();
    } else {
      await expect(auditLink).toHaveCount(0);
      await page.goto('/audit');
      await expect(page.getByRole('heading', { name: 'Not available for your role' })).toBeVisible();
    }

    expect(errors).toEqual([]);
  });
}

test('staff records a stock movement and sees it in the ledger', async ({ page }) => {
  const errors = watchErrors(page);
  await signIn(page, 'staff');
  await go(page, 'Products');
  await page.getByLabel('Search products').fill('MS-SH');
  await expect(page.locator('tbody a').first()).toContainText('MS sheet');
  await page.locator('tbody a').first().click();
  await expect(page.getByRole('heading', { name: 'Movement ledger' })).toBeVisible();
  await page.getByRole('main').getByRole('link', { name: 'Record movement' }).click();
  await expect(page.getByLabel('Product')).not.toHaveValue('');

  await expect(page.getByRole('heading', { level: 1, name: 'Record movement' })).toBeVisible();
  await expect(page.getByLabel(/Adjustment/)).toBeDisabled();
  await page.getByLabel(/Stock in/).check();
  await page.getByLabel('Store', { exact: true }).selectOption({ label: 'MAIN · Main store, Dada Nagar' });
  await page.getByLabel(/Quantity/).fill('3');
  await page.getByLabel('Reference').fill('E2E-CHALLAN');
  await page.getByRole('button', { name: 'Record movement' }).click();

  await expect(page.getByRole('status').filter({ hasText: `Recorded: in 3` })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Movement ledger' })).toBeVisible();
  const row = page.locator('tbody tr').filter({ hasText: 'E2E-CHALLAN' }).first();
  await expect(row).toBeVisible();
  await expect(row).toContainText('+3');
  expect(errors).toEqual([]);
});

test('taking out more than is in stock is refused with a clear reason', async ({ page }) => {
  const errors = watchErrors(page);
  await signIn(page, 'staff');
  await page.goto('/movements/new');
  await page.getByLabel(/Stock out/).check();
  await page.getByLabel('Product').fill('MS-SH');
  await page.getByRole('listbox').getByRole('option').first().click();
  await page.getByLabel('Store', { exact: true }).selectOption({ index: 1 });
  await page.getByLabel(/Quantity/).fill('999999');
  await page.getByRole('button', { name: 'Record movement' }).click();
  await expect(page.getByRole('alert')).toContainText(/^Only .* available in/);
  expect(errors.filter((e) => !e.includes('409'))).toEqual([]);
});

test('manager takes a purchase order and a sales order through their whole flow', async ({ page }) => {
  const errors = watchErrors(page);
  await signIn(page, 'manager');

  await page.goto('/purchase-orders/new');
  await page.getByLabel('Supplier').selectOption({ index: 1 });
  await page.getByLabel('Deliver to').selectOption({ label: 'MAIN · Main store, Dada Nagar' });
  await page.getByLabel('Product 1').fill('BLT-M10');
  await page.getByRole('listbox').getByRole('option').first().click();
  await page.getByLabel('Quantity').fill('4');
  await page.getByRole('button', { name: 'Create draft' }).click();
  await expect(page.getByText('Draft', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Place order' }).click();
  await page.getByRole('button', { name: 'Yes, place order' }).click();
  await expect(page.getByText('Ordered', { exact: true }).first()).toBeVisible();
  await page.getByRole('button', { name: 'Receive goods' }).click();
  await page.getByRole('button', { name: 'Yes, goods received' }).click();
  await expect(page.getByRole('link', { name: 'See the stock movements' })).toBeVisible();

  await page.goto('/sales-orders/new');
  await page.getByLabel('Customer').fill('E2E Fabricators');
  await page.getByLabel('Ship from').selectOption({ label: 'MAIN · Main store, Dada Nagar' });
  await page.getByLabel('Product 1').fill('BLT-M10');
  await page.getByRole('listbox').getByRole('option').first().click();
  await page.getByLabel('Quantity').fill('2');
  await page.getByRole('button', { name: 'Create draft' }).click();
  await page.getByRole('button', { name: 'Reserve stock' }).click();
  await page.getByRole('button', { name: 'Yes, reserve stock' }).click();
  await page.getByRole('button', { name: 'Ship order' }).click();
  await page.getByRole('button', { name: 'Yes, shipped' }).click();
  await expect(page.getByRole('link', { name: 'See the stock movements' })).toBeVisible();
  await page.getByRole('link', { name: 'See the stock movements' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Stock ledger' })).toBeVisible();
  await expect(page.locator('tbody tr')).toHaveCount(1);
  await expect(page.locator('tbody tr')).toContainText('−2');

  expect(errors).toEqual([]);
});
