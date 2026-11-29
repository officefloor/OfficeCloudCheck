/*
 * Front end of the OfficeCloud check application. Plain browser code, so the
 * check is about OfficeCloud, not a framework.
 */

const status = document.getElementById('status');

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

async function refresh() {
  const me = await fetch('/auth/me');
  if (me.status !== 200) {
    show(false);
    return;
  }
  const user = await me.json();
  document.getElementById('user').textContent = user.username ?? '';
  show(true);
  await loadNotes();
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

document.getElementById('send-email').addEventListener('submit', async (event) => {
  event.preventDefault();
  const form = new FormData(event.target);
  const response = await post('/api/email', { to: form.get('to') });
  status.textContent = response.ok ? 'Email sent' : `Failed to send email (${response.status})`;
});

refresh();
