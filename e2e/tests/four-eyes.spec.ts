import { expect, test } from '@playwright/test';
import { caseFor, decideInQueue, expectAccessible, login, sendPayment, tag } from './support';

// TC-17 (AC-US-15.*): a risky action waits for a second person, and nobody approves their own.
test('a supervisor cannot approve their own escalation; another supervisor can', async ({ browser }) => {
  const reason = `Birth year matches ${tag()}`;

  const maker = await (await browser.newContext()).newPage();
  await login(maker, 'supervisor1');
  const caseId = await caseFor(maker, await sendPayment(`Four Eyes ${tag()}`));
  await decideInQueue(maker, caseId, 'Escalate', reason);
  await expect(maker.getByRole('status')).toContainText('Sent for approval');

  await maker.goto('/approvals');
  const own = maker.locator('article', { hasText: reason });
  await expect(own).toContainText('You proposed this');
  await expect(own.getByRole('button')).toHaveCount(0);

  const checker = await (await browser.newContext()).newPage();
  await login(checker, 'supervisor2');
  await checker.goto('/approvals');
  const proposal = checker.locator('article', { hasText: reason });
  await expect(proposal.getByRole('button', { name: 'Approve' })).toBeVisible();
  await expectAccessible(checker);
  await proposal.locator('textarea').fill('Checked the evidence, agree.');
  await proposal.getByRole('button', { name: 'Approve' }).click();

  await expect(checker.getByRole('status')).toContainText('Escalated');
  await checker.goto(`/cases/${caseId}`);
  await expect(checker.locator('dl.facts [data-status]').first()).toHaveAttribute('data-status', 'ESCALATED');
  await expect(checker.locator('.history')).toContainText('supervisor2');
});
