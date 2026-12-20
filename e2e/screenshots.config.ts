import { defineConfig, devices } from "@playwright/test";

/**
 * README screenshots (`npx playwright test -c screenshots.config.ts`), taken from the real running
 * stack with the real lists and real traffic: the `screenshots` workflow starts everything, sends
 * payments, then runs this. Images go to docs/screenshots/.
 */
export default defineConfig({
  testDir: "./screenshots",
  workers: 1,
  fullyParallel: false,
  retries: 0,
  // The AI answer comes from an 8B model on a CPU runner.
  timeout: 15 * 60_000,
  reporter: "list",
  use: {
    baseURL: process.env.UI_URL ?? "http://localhost:4200",
    ...devices["Desktop Chrome"],
    viewport: { width: 1440, height: 900 },
    deviceScaleFactor: 2,
    colorScheme: "dark",
  },
});
