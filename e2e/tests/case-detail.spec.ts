import { expect, test } from '@playwright/test';
import { caseFor, expectAccessible, login, sendPayment, UI_FR } from './support';

const ARABIC = 'محمد بن علي';

// TC-18 (AC-US-16.1): the Arabic name reads right to left, next to its Latin form.
test('case screen shows an Arabic name right to left next to its Latin form', async ({ page }) => {
  await login(page, 'analyst1');
  const caseId = await caseFor(page, await sendPayment(ARABIC));

  await page.goto(`/cases/${caseId}`);
  const name = page.locator('[data-party="DEBTOR"] .name bdi');
  await expect(name).toHaveText(ARABIC);
  await expect(name).toHaveAttribute('lang', 'ar');
  expect(await name.evaluate((el) => getComputedStyle(el).direction)).toBe('rtl');
  await expect(page.locator('[data-party="DEBTOR"] .latin')).toHaveText('Mhmd Bn Aly');
  // FR-CAS-07: the full account only here.
  await expect(page.locator('[data-party="DEBTOR"] .account')).toHaveText('TN5910005355001234567812');
  await expectAccessible(page);
});

// TC-18 (AC-US-16.2): the same case in French: labels change, data doesn't.
test('the French build shows the same case with French labels', async ({ page }) => {
  await login(page, 'analyst1');
  const caseId = await caseFor(page, await sendPayment(ARABIC));
  await page.goto(`/cases/${caseId}`);
  const amountEn = await page.locator('.amount .value').textContent();

  await login(page, 'analyst1', UI_FR);
  await page.goto(`${UI_FR}/cases/${caseId}`);

  await expect(page.getByRole('heading', { level: 2, name: 'Paiement' })).toBeVisible();
  await expect(page.getByRole('heading', { level: 2, name: 'Éléments de preuve' })).toBeVisible();
  // same amount, written the French way (48 500,00 instead of 48,500.00)
  const amountFr = await page.locator('.amount .value').textContent();
  expect(amountFr?.replace(/\D/g, '')).toBe(amountEn?.replace(/\D/g, ''));
  await expect(page.locator('[data-party="DEBTOR"] .name bdi')).toHaveText(ARABIC);
  await expect(page.locator('html')).toHaveAttribute('lang', 'fr');
  await expectAccessible(page);
});
