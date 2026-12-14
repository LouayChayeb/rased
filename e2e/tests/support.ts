import AxeBuilder from '@axe-core/playwright';
import { APIRequestContext, expect, Page, request } from '@playwright/test';

export const KEYCLOAK = process.env.KEYCLOAK_URL ?? 'http://localhost:8180';
export const API = process.env.API_URL ?? 'http://localhost:8080';
export const UI_FR = process.env.UI_FR_URL ?? 'http://localhost:4201';

function required(name: string): string {
  const value = process.env[name];
  if (!value) {
    throw new Error(`${name} is not set (same value as in your .env)`);
  }
  return value;
}

/**
 * Signs in through the real Keycloak login page and waits for the home screen. A browser that
 * already has a Keycloak session (same user, other language) is let straight in.
 */
export async function login(page: Page, user: string, baseUrl?: string): Promise<void> {
  await page.goto(baseUrl ? `${baseUrl}/` : '/');
  const signedIn = page.locator('.topbar .name');
  await expect(page.locator('#username').or(signedIn)).toBeVisible({ timeout: 20_000 });
  if (await signedIn.isVisible()) {
    await expect(signedIn).toHaveText(user);
    return;
  }
  await page.fill('#username', user);
  await page.fill('#password', required('RASED_DEMO_PASSWORD'));
  await page.click('#kc-login');
  await expect(page.locator('.topbar .name')).toHaveText(user);
}

/** A unique tag, so a test finds its own data among everything else in the database. */
export function tag(): string {
  return `e2e-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 6)}`;
}

async function channelToken(api: APIRequestContext): Promise<string> {
  const response = await api.post(`${KEYCLOAK}/realms/rased/protocol/openid-connect/token`, {
    form: {
      grant_type: 'client_credentials',
      client_id: 'rased-channel',
      client_secret: required('RASED_CHANNEL_SECRET'),
    },
  });
  expect(response.status()).toBe(200);
  return ((await response.json()) as { access_token: string }).access_token;
}

/** Sends a payment as the demo channel; returns its id. Without search, it is held (fail closed). */
export async function sendPayment(debtorName: string): Promise<string> {
  const api = await request.newContext();
  const token = await channelToken(api);
  const response = await api.post(`${API}/api/v1/payments`, {
    headers: { Authorization: `Bearer ${token}`, 'Idempotency-Key': tag() },
    data: {
      endToEndId: tag(),
      debtor: { name: debtorName, account: 'TN5910005355001234567812', country: 'TN' },
      creditor: { name: 'Acme Trading SARL', account: 'FR7630006000011234567890189', country: 'FR' },
      instructedAmount: { amount: '1250.00', currency: 'TND' },
      channel: 'TRANSFER',
    },
  });
  expect(response.status()).toBe(200);
  const body = (await response.json()) as { paymentId: string };
  await api.dispose();
  return body.paymentId;
}

/** The access token the signed-in page holds (angular-auth-oidc-client keeps it in sessionStorage). */
async function pageToken(page: Page): Promise<string> {
  const token = await page.evaluate(() => {
    for (let i = 0; i < sessionStorage.length; i++) {
      const value = sessionStorage.getItem(sessionStorage.key(i) ?? '') ?? '';
      const match = /"access_token":"([^"]+)"/.exec(value);
      if (match) {
        return match[1];
      }
    }
    return null;
  });
  expect(token, 'access token in sessionStorage').toBeTruthy();
  return token as string;
}

/** The case opened for a payment, read through the API as the signed-in user. */
export async function caseFor(page: Page, paymentId: string): Promise<string> {
  const token = await pageToken(page);
  const api = await request.newContext({ extraHTTPHeaders: { Authorization: `Bearer ${token}` } });
  let caseId: string | undefined;
  await expect
    .poll(
      async () => {
        const r = await api.get(`${API}/api/v1/cases?size=200&status=OPEN`);
        const items = ((await r.json()) as { items: { caseId: string; paymentId: string }[] }).items;
        caseId = items.find((i) => i.paymentId === paymentId)?.caseId;
        return caseId;
      },
      { timeout: 15_000 },
    )
    .toBeTruthy();
  await api.dispose();
  return caseId as string;
}

/** Fails on any serious or critical accessibility issue (NFR-INT-01, TC-27). */
export async function expectAccessible(page: Page): Promise<void> {
  const results = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa']).analyze();
  const serious = results.violations
    .filter((v) => v.impact === 'serious' || v.impact === 'critical')
    .map((v) => `${v.id} (${v.impact}): ${v.help} — ${v.nodes.map((n) => n.target.join(' ')).join(', ')}`);
  expect(serious, 'serious accessibility issues').toEqual([]);
}

/**
 * Clear or escalate one case from the alert queue, the way an analyst does it: click the row,
 * click into the comment, write why, click the button. Three clicks (AC-US-13.3).
 */
export async function decideInQueue(
  page: Page,
  caseId: string,
  action: 'Clear' | 'Escalate',
  comment: string,
): Promise<void> {
  await page.goto('/alerts');
  const row = page.locator('tbody tr', { has: page.locator(`a[href="/cases/${caseId}"]`) });
  await row.click(); // 1
  await expect(row).toHaveAttribute('aria-selected', 'true');
  await page.locator('#comment').click(); // 2
  await page.keyboard.type(comment);
  await page.getByRole('button', { name: action, exact: true }).click(); // 3
}
