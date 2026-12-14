import { defineConfig, devices } from '@playwright/test';

/**
 * End-to-end tests against a running stack (README, "Browser tests"):
 * Keycloak on :8180, the backend on :8080, the English UI on :4200 and the French UI on :4201.
 * The tests start nothing themselves, so the same suite runs on a laptop and in CI.
 */
export default defineConfig({
  testDir: './tests',
  // The flows share one database and act on the alert queue, so they run one at a time.
  workers: 1,
  fullyParallel: false,
  retries: process.env.CI ? 1 : 0,
  timeout: 60_000,
  reporter: process.env.CI ? [['list'], ['html', { open: 'never' }]] : 'list',
  use: {
    baseURL: process.env.UI_URL ?? 'http://localhost:4200',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    ...devices['Desktop Chrome'],
  },
});
