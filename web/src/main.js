/*
 * Front end of the OfficeCloud check application. Plain browser code, so the
 * check is about OfficeCloud, not a framework.
 */

const status = document.getElementById('status');

// Shows failures apart from successes
new MutationObserver(() => {
  status.classList.toggle('failed', /failed/i.test(status.textContent));
}).observe(status, { childList: true, characterData: true, subtree: true });

/**
 * SHA 256 of the body, in hex. CloudFront signs requests to the function
 * URL, and needs it for a request with a body.
 */
async function sha256(body) {
  const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(body));
  return [...new Uint8Array(digest)].map((byte) => byte.toString(16).padStart(2, '0')).join('');
}

async function post(path, value) {
  const body = JSON.stringify(value ?? {});
  return fetch(path, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'x-amz-content-sha256': await sha256(body) },
    body
  });
}

function show(isSignedIn) {
  document.getElementById('signed-in').hidden = !isSignedIn;
  document.getElementById('signed-out').hidden = isSignedIn;
}

async function loadNotes() {
  const response = await fetch('/api/notes');
  if (!response.ok) {
    status.textContent = `Failed to load notes (${response.status})`;
    return;
  }
  const list = document.getElementById('notes');
  list.replaceChildren(
    ...(await response.json()).map((note) => {
      const item = document.createElement('li');
      item.textContent = note.text;
      return item;
    })
  );
}

const PROVIDER_NAMES = { google: 'Google', facebook: 'Facebook', apple: 'Apple', amazon: 'Amazon' };

async function loadProviders() {
  const response = await fetch('/api/providers');
  if (!response.ok) {
    return;
  }
  document.getElementById('providers').replaceChildren(
    ...(await response.json()).map((id) => {
      const button = document.createElement('button');
      button.type = 'button';
      button.textContent = `Sign in with ${PROVIDER_NAMES[id] ?? id}`;
      // The server sends the browser on to Cognito and the provider
      button.addEventListener('click', () => window.location.assign(`/auth/login/${encodeURIComponent(id)}`));
      return button;
    })
  );
}

async function loadImages() {
  const response = await fetch('/api/images');
  if (!response.ok) {
    status.textContent = `Failed to load images (${response.status})`;
    return;
  }
  document.getElementById('images').replaceChildren(
    ...(await response.json()).map((image) => {
      const img = document.createElement('img');
      img.src = image.url;
      img.alt = 'Uploaded image';
      return img;
    })
  );
}

async function refresh() {
  const me = await fetch('/auth/me');
  if (me.status !== 200) {
    show(false);
    await loadProviders();
    return;
  }
  const user = await me.json();
  document.getElementById('user').textContent = user.username ?? '';
  show(true);
  await Promise.all([loadNotes(), loadImages()]);
}

document.getElementById('sign-in').addEventListener('submit', async (event) => {
  event.preventDefault();
  const form = new FormData(event.target);
  const response = await post('/auth/login', { username: form.get('username'), password: form.get('password') });
  event.target.reset();
  status.textContent = response.ok ? 'Signed in' : `Sign in failed (${response.status})`;
  await refresh();
});

document.getElementById('sign-out').addEventListener('click', async () => {
  await post('/auth/logout');
  status.textContent = 'Signed out';
  await refresh();
});

document.getElementById('add-note').addEventListener('submit', async (event) => {
  event.preventDefault();
  const form = new FormData(event.target);
  const response = await post('/api/notes', { text: form.get('text') });
  event.target.reset();
  status.textContent = response.ok ? 'Note added' : `Failed to add note (${response.status})`;
  await loadNotes();
});

document.getElementById('upload-image').addEventListener('submit', async (event) => {
  event.preventDefault();
  const file = new FormData(event.target).get('image');

  // Where to upload, straight to S3
  const request = await post('/api/images', { contentType: file.type, size: file.size });
  if (!request.ok) {
    status.textContent = `Failed to upload image (${request.status})`;
    return;
  }
  const { uploadUrl } = await request.json();
  try {
    const upload = await fetch(uploadUrl, { method: 'PUT', headers: { 'Content-Type': file.type }, body: file });
    status.textContent = upload.ok ? 'Image uploaded' : `Failed to upload image (${upload.status})`;
  } catch {
    // Such as refused by the bucket's CORS rules or the content security policy
    status.textContent = 'Failed to upload image (not reachable)';
  }
  event.target.reset();
  await loadImages();
});

document.getElementById('send-email').addEventListener('submit', async (event) => {
  event.preventDefault();
  const form = new FormData(event.target);
  const response = await post('/api/email', { to: form.get('to') });
  status.textContent = response.ok ? 'Email sent' : `Failed to send email (${response.status})`;
});

refresh();
