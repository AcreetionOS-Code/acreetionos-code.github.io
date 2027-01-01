// Regression tests for #760 (newsletter delivery dead end-to-end).
//
// Three bugs that together made the R2 path look empty and every unsubscribe
// link 400:
//   1. handleNewsletterUnsubscribe/handleHostingUnsubscribe read
//      `request.url.searchParams` — request.url is a string, so email/token
//      were always ''.
//   2. listR2 read `result.objects`, but R2 answers `result: [ ... ]` with a
//      cursor in result_info — so every R2 listing was silently empty.
//   3. listSubscribers({confirmedOnly:true}) skipped every R2 row instead of
//      filtering on confirmed_at.
//
// Run with: npm run test:unit  (node --test, no browser required)
import { test } from 'node:test';
import assert from 'node:assert/strict';
import worker from '../../index.js';
import { listSubscribers, listR2 } from '../../storage.js';

const ACCOUNT = 'acct-test';
const BUCKET = 'acreetionos-hosting';
const BASE = `https://api.cloudflare.com/client/v4/accounts/${ACCOUNT}/r2/buckets/${BUCKET}`;

const ENV = {
  CLOUDFLARE_API_TOKEN: 'cf-test-token',
  CLOUDFLARE_ACCOUNT_ID: ACCOUNT,
  SECRET_SAUCE: 'admin-secret',
};

const ALICE = {
  email: 'alice@example.com',
  list: 'newsletter',
  unsubscribe_token: 'alice-token',
  subscribed: '2026-12-01T00:00:00.000Z',
  confirmed_at: '2026-12-01T00:01:00.000Z',
};
const BOB = {
  email: 'bob@example.com',
  list: 'newsletter',
  unsubscribe_token: 'bob-token',
  subscribed: '2026-12-02T00:00:00.000Z',
  confirmed_at: null,
};

// Minimal in-memory R2 REST mock: list returns the real `result: []` shape
// (optionally split across pages to exercise the cursor loop), get returns
// the raw object body, delete reports success and records the key.
function mockR2(t, records, { pageSize = 0 } = {}) {
  const store = new Map(records.map((r) => [keyFor(r), r]));
  const calls = [];
  const deleted = [];
  const original = globalThis.fetch;
  globalThis.fetch = async (input, init = {}) => {
    const url = new URL(String(input));
    const method = (init.method || 'GET').toUpperCase();
    calls.push({ method, url: url.toString() });
    if (!url.toString().startsWith(BASE)) return new Response('unexpected url', { status: 500 });

    if (url.pathname === `/client/v4/accounts/${ACCOUNT}/r2/buckets/${BUCKET}/objects`) {
      const prefix = url.searchParams.get('prefix') || '';
      const keys = [...store.keys()].filter((k) => k.startsWith(prefix)).sort();
      const cursor = url.searchParams.get('cursor');
      const start = cursor ? Number(cursor) : 0;
      const end = pageSize ? Math.min(start + pageSize, keys.length) : keys.length;
      const page = keys.slice(start, end).map((key) => ({ key }));
      const truncated = end < keys.length;
      return Response.json({
        success: true,
        result: page,
        result_info: truncated ? { is_truncated: true, cursor: String(end) } : { is_truncated: false },
      });
    }

    const key = decodeURIComponent(url.pathname.slice((`/client/v4/accounts/${ACCOUNT}/r2/buckets/${BUCKET}/objects/`).length));
    if (method === 'DELETE') {
      deleted.push(key);
      store.delete(key);
      return new Response(null, { status: 204 });
    }
    const rec = store.get(key);
    if (!rec) return new Response('not found', { status: 404 });
    return Response.json(rec);
  };
  t.after(() => { globalThis.fetch = original; });
  return { calls, deleted };
}

function keyFor(rec) {
  const prefix = rec.list === 'newsletter' ? 'nl-subscriber-' : 'subscriber-';
  return prefix + rec.email.replace(/[@.]/g, '_');
}

test('newsletter unsubscribe reads email/token from the real query string and deletes the row', async (t) => {
  const { deleted } = mockR2(t, [ALICE, BOB]);
  const res = await worker.fetch(
    new Request('https://acreetionos.org/api/newsletter/unsubscribe?email=alice%40example.com&token=alice-token'),
    ENV,
    { waitUntil() {} },
  );
  assert.equal(res.status, 200);
  assert.equal((await res.json()).success, true);
  assert.deepEqual(deleted, ['nl-subscriber-alice_example_com']);
});

test('newsletter unsubscribe still rejects a wrong token once parsing works', async (t) => {
  const { deleted } = mockR2(t, [ALICE]);
  const res = await worker.fetch(
    new Request('https://acreetionos.org/api/newsletter/unsubscribe?email=alice@example.com&token=wrong'),
    ENV,
    { waitUntil() {} },
  );
  assert.equal(res.status, 403);
  assert.deepEqual(deleted, []);
});

test('hosting unsubscribe has the same fix', async (t) => {
  const hosting = { ...ALICE, email: 'host@example.com', list: 'hosting', unsubscribe_token: 'host-token' };
  const { deleted } = mockR2(t, [hosting]);
  const res = await worker.fetch(
    new Request('https://acreetionos.org/api/hosting/unsubscribe?email=host%40example.com&token=host-token'),
    ENV,
    { waitUntil() {} },
  );
  assert.equal(res.status, 200);
  assert.deepEqual(deleted, ['subscriber-host_example_com']);
});

test('listR2 follows the R2 response shape and the pagination cursor', async (t) => {
  const recs = [1, 2, 3, 4, 5].map((i) => ({
    email: `user${i}@example.com`, list: 'newsletter', unsubscribe_token: `t${i}`, confirmed_at: null,
  }));
  mockR2(t, recs, { pageSize: 2 });
  const objects = await listR2(ENV, BUCKET, 'nl-subscriber-');
  assert.equal(objects.length, 5);
  assert.deepEqual(objects.map((o) => o.key).sort(), recs.map(keyFor).sort());
});

test('confirmed-only listing filters on confirmed_at instead of dropping every R2 row', async (t) => {
  mockR2(t, [ALICE, BOB]);
  const confirmed = await listSubscribers(ENV, { list: 'newsletter', confirmedOnly: true });
  assert.deepEqual(confirmed.map((s) => s.email), ['alice@example.com']);

  const all = await listSubscribers(ENV, { list: 'newsletter' });
  assert.equal(all.length, 2);
});

test('subscribe enqueues a confirmation the db shim accepts (id <= 64 chars)', async (t) => {
  // db-api.py: mail_queue_enqueue fails with 400 "id required" when id is not
  // a string <= 64 chars. "newsletter-confirm-" + 48-hex token was 67, so the
  // sqlite backend answered 400 and subscribe 500'd (#760).
  const DB = 'https://db.test';
  const mail = [];
  const original = globalThis.fetch;
  globalThis.fetch = async (input, init = {}) => {
    const url = new URL(String(input));
    const method = (init.method || 'GET').toUpperCase();
    const body = init.body ? JSON.parse(init.body) : null;
    // Compare origin, not a string prefix — CodeQL flags URL substring checks.
    if (url.origin !== DB) return new Response('unexpected url', { status: 500 });
    if (url.pathname === '/subscribers' && method === 'GET') {
      return Response.json({ subscribers: [] });
    }
    if (url.pathname === '/subscribers' && method === 'PUT') {
      return Response.json({ ok: true });
    }
    if (url.pathname === '/mail-queue' && method === 'POST') {
      if (typeof body.id !== 'string' || body.id.length > 64) {
        return Response.json({ error: 'id required' }, { status: 400 });
      }
      mail.push(body);
      return Response.json({ ok: true, queued: true });
    }
    return new Response('not found', { status: 404 });
  };
  t.after(() => { globalThis.fetch = original; });

  const res = await worker.fetch(
    new Request('https://acreetionos.org/api/newsletter/subscribe', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email: 'new@example.com' }),
    }),
    { DB_BACKEND: 'sqlite', DB_API_BASE: DB, DB_API_TOKEN: 'db-token' },
    { waitUntil() {} },
  );
  const json = await res.json();
  assert.equal(res.status, 200, JSON.stringify(json));
  assert.equal(json.pending, true);
  assert.equal(mail.length, 1);
  assert.ok(mail[0].id.length <= 64, `id too long: ${mail[0].id.length}`);
  assert.equal(mail[0].kind, 'confirm');
  assert.equal(mail[0].to_email, 'new@example.com');
});
