import { expect, test } from '@playwright/test';
import { caseFor, decideInQueue, expectAccessible, login, sendPayment, tag } from './support';

// TC-27 (AC-US-13.3): a held payment reaches the queue and is decided in three clicks.
test('analyst escalates a held payment from the queue in three clicks', async ({ page }) => {
  await login(page, 'analyst1');
  const paymentId = await sendPayment(`Review Flow ${tag()}`);
  const caseId = await caseFor(page, paymentId);

  await page.goto('/alerts');
  await expect(page.getByRole('heading', { name: 'Alerts', exact: true })).toBeVisible();
  await expect(page.locator(`a[href="/cases/${caseId}"]`)).toBeVisible();
  await expectAccessible(page);

  await decideInQueue(page, caseId, 'Escalate', `Same name as a listed person ${tag()}`);

  await expect(page.getByRole('status')).toContainText('Sent for approval');
  await expect(page.locator(`a[href="/cases/${caseId}"]`)).toHaveCount(0);
});

test('a decision without a reason is refused before it is sent', async ({ page }) => {
  await login(page, 'analyst1');
  const caseId = await caseFor(page, await sendPayment(`No Reason ${tag()}`));
  await page.goto('/alerts');
  await page.locator('tbody tr', { has: page.locator(`a[href="/cases/${caseId}"]`) }).click();

  await page.getByRole('button', { name: 'Clear', exact: true }).click();

  await expect(page.getByRole('alert')).toContainText('Write why');
  await expect(page.locator(`a[href="/cases/${caseId}"]`)).toBeVisible();
});
