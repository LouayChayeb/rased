import { Browser, expect, Page, request, test } from "@playwright/test";
import { API, KEYCLOAK, login } from "../tests/support";

/**
 * Takes the README screenshots from the running system. Nothing is mocked: the payments go
 * through the real API, the lists are the real OFAC and UN files, and the AI answer comes from
 * the local model. One test, so a slow step doesn't start the next screen too early.
 */

const OUT = process.env.SHOTS_DIR ?? "../docs/screenshots";
const LISTED = process.env.LISTED_NAME ?? "";
const CUSTOMER = "C-10042";

async function shot(page: Page, name: string): Promise<void> {
  await page.waitForLoadState("networkidle").catch(() => undefined);
  await page.waitForTimeout(800); // charts and the graph layout settle
  await page.screenshot({ path: `${OUT}/${name}.png` });
}

async function channelToken(): Promise<string> {
  const api = await request.newContext();
  const r = await api.post(
    `${KEYCLOAK}/realms/rased/protocol/openid-connect/token`,
    {
      form: {
        grant_type: "client_credentials",
        client_id: "rased-channel",
        client_secret: process.env.RASED_CHANNEL_SECRET ?? "",
      },
    },
  );
  expect(r.status()).toBe(200);
  const token = ((await r.json()) as { access_token: string }).access_token;
  await api.dispose();
  return token;
}

let seq = 0;
async function pay(
  token: string,
  creditor: string,
  amount: string,
  info: string,
): Promise<string> {
  const api = await request.newContext();
  seq += 1;
  const r = await api.post(`${API}/api/v1/payments`, {
    headers: {
      Authorization: `Bearer ${token}`,
      "Idempotency-Key": `shot-${Date.now()}-${seq}`,
    },
    data: {
      endToEndId: `E2E-${new Date().toISOString().slice(0, 10).replaceAll("-", "")}-${String(seq).padStart(4, "0")}`,
      debtor: {
        name: "Sami Ben Salah",
        account: "TN5910005355001234562345",
        country: "TN",
        customerId: CUSTOMER,
      },
      creditor: {
        name: creditor,
        account: "AE070331234567890128811",
        country: "AE",
      },
      instructedAmount: { amount, currency: "TND" },
      remittanceInformation: info,
      channel: "TRANSFER",
      requestedExecutionDate: new Date().toISOString().slice(0, 10),
    },
  });
  expect(r.status(), await r.text()).toBe(200);
  const id = ((await r.json()) as { paymentId: string }).paymentId;
  await api.dispose();
  return id;
}

async function signedIn(browser: Browser, user: string): Promise<Page> {
  const page = await (await browser.newContext()).newPage();
  await login(page, user);
  return page;
}

async function caseOf(page: Page, paymentId: string): Promise<string> {
  const token = await page.evaluate(() => {
    for (let i = 0; i < sessionStorage.length; i++) {
      const m = /"access_token":"([^"]+)"/.exec(
        sessionStorage.getItem(sessionStorage.key(i) ?? "") ?? "",
      );
      if (m) return m[1];
    }
    return "";
  });
  const api = await request.newContext({
    extraHTTPHeaders: { Authorization: `Bearer ${token}` },
  });
  let caseId = "";
  await expect
    .poll(
      async () => {
        const r = await api.get(`${API}/api/v1/cases?size=200&status=OPEN`);
        const items = (
          (await r.json()) as { items: { caseId: string; paymentId: string }[] }
        ).items;
        caseId = items.find((i) => i.paymentId === paymentId)?.caseId ?? "";
        return caseId;
      },
      { timeout: 30_000 },
    )
    .toBeTruthy();
  await api.dispose();
  return caseId;
}

test("README screenshots", async ({ browser }) => {
  expect(LISTED, "LISTED_NAME: a name from the current lists").not.toBe("");

  // A customer who pays a listed person four times just under 5,000 TND within the hour
  // (sanctions match + structuring), plus some ordinary payments for the money-flow graph.
  const token = await channelToken();
  await pay(token, "Carthage Logistics", "1250.000", "Invoice 2291 freight");
  await pay(token, "Medina Textiles", "830.500", "Invoice 118");
  let held = "";
  for (const amount of ["4900.000", "4850.000", "4920.000", "4880.000"]) {
    held = await pay(token, LISTED, amount, "Consulting services");
  }

  // Keycloak's login page, before anyone signs in.
  const anon = await (await browser.newContext()).newPage();
  await anon.goto("/");
  await expect(anon.locator("#username")).toBeVisible({ timeout: 30_000 });
  await shot(anon, "login");

  const analyst = await signedIn(browser, "analyst1");
  await analyst.goto("/dashboard");
  await shot(analyst, "dashboard");
  await analyst.goto("/payments");
  await shot(analyst, "payments");
  await analyst.goto("/alerts");
  await analyst.locator("tbody tr").first().click();
  await shot(analyst, "alerts");
  await analyst.goto("/cases");
  await shot(analyst, "cases");

  const caseId = await caseOf(analyst, held);
  await analyst.goto(`/cases/${caseId}`);
  await analyst.getByRole("tab", { name: "Screening evidence" }).click();
  await shot(analyst, "case-evidence");
  await analyst.getByRole("tab", { name: "Entity graph" }).click();
  await analyst.waitForTimeout(2_000);
  await shot(analyst, "case-graph");

  await analyst.getByRole("tab", { name: /^AI$/ }).click();
  await analyst.locator(".chip").first().click();
  await expect(analyst.getByTestId("assistant-answer")).toBeVisible({
    timeout: 10 * 60_000,
  });
  await shot(analyst, "case-assistant");

  // Escalate: a risky action, so it waits for a supervisor (four eyes).
  await analyst.goto("/alerts");
  const row = analyst.locator("tbody tr", {
    has: analyst.locator(`a[href="/cases/${caseId}"]`),
  });
  await row.click();
  await analyst.locator("#comment").click();
  await analyst.keyboard.type(
    "Payee matches the listed name; four payments just under 5,000 TND in one hour.",
  );
  await analyst.getByRole("button", { name: "Escalate", exact: true }).click();
  await analyst.waitForTimeout(1_000);

  await analyst.goto(
    `/entities?kind=PARTY&key=${encodeURIComponent("Sami Ben Salah")}`,
  );
  await analyst.waitForTimeout(2_000);
  await shot(analyst, "entities");

  const supervisor = await signedIn(browser, "supervisor1");
  await supervisor.goto("/approvals");
  await shot(supervisor, "approvals");

  const admin = await signedIn(browser, "admin1");
  await admin.goto("/lists");
  await shot(admin, "lists");
  await admin.goto("/audit");
  await admin.locator("button.verify").click();
  await expect(
    admin.getByRole("status").or(admin.getByRole("alert")).first(),
  ).toBeVisible({ timeout: 60_000 });
  await shot(admin, "audit");
  await admin.goto("/system");
  await shot(admin, "system");
});
