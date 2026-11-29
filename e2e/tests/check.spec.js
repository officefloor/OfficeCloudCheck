import { expect, test } from '@playwright/test';

function required(name) {
  const value = process.env[name];
  if (!value) {
    throw new Error(`Set ${name}`);
  }
  return value;
}

const username = required('CHECK_USERNAME');
const password = required('CHECK_PASSWORD');
const emailTo = required('CHECK_EMAIL_TO');
const isLocal = process.env.CHECK_LOCAL === 'true';

async function signIn(page) {
  await page.goto('/');
  await page.getByLabel('User name').fill(username);
  await page.getByLabel('Password').fill(password);
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page.getByText(`Signed in as ${username}`)).toBeVisible();
}

test('front end served with security headers', async ({ page }) => {
  const response = await page.goto('/');
  expect(response.status()).toBe(200);
  if (!isLocal) {
    // Added by CloudFront, so only in AWS
    const headers = response.headers();
    expect(headers['content-security-policy']).toContain("default-src 'self'");
    expect(headers['strict-transport-security']).toBeTruthy();
    expect(headers['x-content-type-options']).toBe('nosniff');
    expect(headers['x-frame-options']).toBe('DENY');
  }
  await expect(page.getByRole('heading', { name: 'OfficeCloud check' })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Sign in' })).toBeVisible();

  // The front end's own routes return the page
  const route = await page.goto('/account/settings');
  expect(route.status()).toBe(200);
  await expect(page.getByRole('heading', { name: 'OfficeCloud check' })).toBeVisible();
});

test('wrong password refused', async ({ page }) => {
  await page.goto('/');
  await page.getByLabel('User name').fill(username);
  await page.getByLabel('Password').fill('not-the-password');
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page.getByRole('status')).toContainText('Sign in failed');
});

test('API needs a signed in user', async ({ request }) => {
  const response = await request.get('/api/notes');
  expect(response.status()).toBe(401);
});

test('signs in, keeps a note in the database, and signs out', async ({ page }) => {
  await signIn(page);

  // Kept in the database
  const note = `Checked at ${new Date().toISOString()}`;
  await page.getByLabel('Note').fill(note);
  await page.getByRole('button', { name: 'Add note' }).click();
  await expect(page.getByRole('status')).toHaveText('Note added');
  await expect(page.getByRole('listitem').filter({ hasText: note })).toBeVisible();

  // Still there when the page is loaded again, as the session is kept
  await page.reload();
  await expect(page.getByRole('listitem').filter({ hasText: note })).toBeVisible();

  // Signed out
  await page.getByRole('button', { name: 'Sign out' }).click();
  await expect(page.getByRole('button', { name: 'Sign in' })).toBeVisible();
  const notes = await page.request.get('/api/notes');
  expect(notes.status()).toBe(401);
});

test('sends an email', async ({ page }) => {
  await signIn(page);
  await page.getByLabel('To').fill(emailTo);
  await page.getByRole('button', { name: 'Send email' }).click();
  await expect(page.getByRole('status')).toHaveText('Email sent');
});
