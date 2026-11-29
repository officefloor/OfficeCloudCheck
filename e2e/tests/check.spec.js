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
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();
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
  await expect(page.getByRole('button', { name: 'Sign in', exact: true })).toBeVisible();

  // The front end's own routes return the page
  const route = await page.goto('/account/settings');
  expect(route.status()).toBe(200);
  await expect(page.getByRole('heading', { name: 'OfficeCloud check' })).toBeVisible();
});

test('wrong password refused', async ({ page }) => {
  await page.goto('/');
  await page.getByLabel('User name').fill(username);
  await page.getByLabel('Password').fill('not-the-password');
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();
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
  await expect(page.getByRole('button', { name: 'Sign in', exact: true })).toBeVisible();
  const notes = await page.request.get('/api/notes');
  expect(notes.status()).toBe(401);
});

// Signing in through a provider needs real accounts in AWS, so is checked by hand there
for (const provider of ['Google', 'Facebook', 'Apple', 'Amazon']) {
  test(`signs in with ${provider}`, async ({ page }) => {
    test.skip(!isLocal, 'Checked by hand in AWS');
    await page.goto('/');
    await page.getByRole('button', { name: `Sign in with ${provider}` }).click();

    // Local stand in for Cognito and the provider
    await expect(page.getByRole('heading', { name: /Sign in with/ })).toBeVisible();
    await page.getByRole('button', { name: `Continue as ${username}` }).click();

    // Back in the application, signed in
    await expect(page.getByText(`Signed in as ${username}`)).toBeVisible();
    await page.getByRole('button', { name: 'Sign out' }).click();
    await expect(page.getByRole('button', { name: 'Sign in', exact: true })).toBeVisible();
  });
}

// A 1 by 1 pixel PNG
const PIXEL = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==',
  'base64'
);

test('uploads an image and shows it', async ({ page }) => {
  await signIn(page);
  const before = await page.getByRole('img', { name: 'Uploaded image' }).count();
  await page.getByLabel('Image').setInputFiles({ name: 'pixel.png', mimeType: 'image/png', buffer: PIXEL });
  await page.getByRole('button', { name: 'Upload image' }).click();
  await expect(page.getByRole('status')).toHaveText('Image uploaded');

  // Shown, straight from S3
  const images = page.getByRole('img', { name: 'Uploaded image' });
  await expect(images).toHaveCount(before + 1);
  const last = images.last();
  await expect.poll(() => last.evaluate((img) => img.complete && img.naturalWidth)).toBe(1);
});

test('sends an email', async ({ page }) => {
  await signIn(page);
  await page.getByLabel('To').fill(emailTo);
  await page.getByRole('button', { name: 'Send email' }).click();
  await expect(page.getByRole('status')).toHaveText('Email sent');
});
