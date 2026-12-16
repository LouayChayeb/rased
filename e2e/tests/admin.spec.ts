import { expect, test } from '@playwright/test';
import { expectAccessible, login } from './support';

// TC-04 (AC-US-04.*): the sanctions lists screen is for admins only.
test('an admin sees list versions', async ({ page }) => {
  await login(page, 'admin1');
  await page.getByRole('link', { name: 'Sanctions Lists' }).click();

  await expect(page.getByRole('heading', { level: 1, name: 'Sanctions Lists' })).toBeVisible();
  await expectAccessible(page);
});

// FR-AUD-02: the audit trail shows the chain and checks it end to end.
test('an admin checks the audit chain from the audit trail', async ({ page }) => {
  await login(page, 'admin1');
  await page.getByRole('link', { name: 'Audit Trail' }).click();

  await expect(page.getByRole('heading', { level: 1, name: 'Audit Trail' })).toBeVisible();
  await page.getByRole('button', { name: 'Check the whole chain' }).click();
  await expect(page.getByRole('status').last()).toContainText('Intact');
  await expectAccessible(page);
});

test('an analyst opening the admin page is told it is for administrators', async ({ page }) => {
  await login(page, 'analyst1');
  await page.goto('/admin');

  await expect(page.getByRole('alert')).toContainText('Only administrators');
  await expect(page.getByRole('button', { name: 'Download now' })).toHaveCount(0);
});
