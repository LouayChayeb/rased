import { expect, test } from '@playwright/test';
import { expectAccessible, login } from './support';

// TC-04 (AC-US-04.*): the sanctions lists screen is for admins only.
test('an admin sees list versions and can check the audit chain', async ({ page }) => {
  await login(page, 'admin1');
  await page.getByRole('link', { name: 'Sanctions Lists' }).click();

  await expect(page.getByRole('heading', { level: 1, name: 'Sanctions Lists' })).toBeVisible();
  await page.getByRole('button', { name: 'Check the audit chain now' }).click();
  await expect(page.getByRole('status').last()).toContainText('Intact');
  await expectAccessible(page);
});

test('an analyst opening the admin page is told it is for administrators', async ({ page }) => {
  await login(page, 'analyst1');
  await page.goto('/admin');

  await expect(page.getByRole('alert')).toContainText('Only administrators');
  await expect(page.getByRole('button', { name: /audit/ })).toHaveCount(0);
});
