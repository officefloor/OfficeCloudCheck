import { defineConfig, devices } from '@playwright/test';

/*
 * The application's address is given, so the same tests run against the
 * local emulator and the application deployed to AWS:
 *
 *   CHECK_BASE_URL   address of the application
 *   CHECK_LOCAL      true when local, trusting its self signed certificate
 *   CHECK_USERNAME   user to sign in as
 *   CHECK_PASSWORD   password of the user, never logged
 *   CHECK_EMAIL_TO   address to send the email to
 */
const baseURL = process.env.CHECK_BASE_URL;
if (!baseURL) {
  throw new Error('Set CHECK_BASE_URL to the address of the application');
}

export default defineConfig({
  testDir: './tests',
  fullyParallel: false,
  workers: 1,
  retries: 0,
  timeout: 60_000,
  reporter: [['list']],
  use: {
    baseURL,
    ignoreHTTPSErrors: process.env.CHECK_LOCAL === 'true',
    trace: 'off',
    screenshot: 'off',
    video: 'off'
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }]
});
