// Regression tests for #754: sw.js must never reject respondWith() on a failed
// cache lookup or asset fetch. Response.error() is a valid resolution (the
// browser shows its own network error); a rejected promise is what Firefox
// reports as "ServiceWorker intercepted the request and encountered an
// unexpected error" on the asset.
// Run with: npm run test:unit  (node --test, no browser required)
import { test } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import vm from 'node:vm';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../..');
const source = fs.readFileSync(path.join(root, 'sw.js'), 'utf8');

// Evaluate sw.js in a tiny ServiceWorker-shaped sandbox. Only the fetch
// handler is exercised; install/activate just need to register.
function loadSw({ match, put, fetchImpl }) {
  const handlers = {};
  const messages = [];
  const sandbox = {
    URL,
    Response,
    Promise,
    caches: {
      match: match || (async () => undefined),
      open: async () => ({ put: put || (async () => {}) }),
      keys: async () => [],
      delete: async () => true,
    },
    fetch: fetchImpl,
    self: {
      location: { origin: 'https://acreetionos.org' },
      addEventListener(type, fn) { handlers[type] = fn; },
      skipWaiting() {},
      clients: { claim() {}, get: async () => ({ postMessage: (m) => messages.push(m) }) },
    },
    console,
  };
  vm.runInNewContext(source, sandbox, { filename: 'sw.js' });
  return { handlers, messages };
}

function dispatch(handlers, url) {
  const request = {
    url: 'https://acreetionos.org' + url,
    method: 'GET',
    clientId: 'client-1',
    clone() { return request; },
  };
  let responded;
  handlers.fetch({ request, respondWith(p) { responded = p; } });
  return responded;
}

const okResponse = (body) => new Response(body, { status: 200 });

test('cache-first asset: offline and uncached resolves to Response.error()', async () => {
  const { handlers } = loadSw({
    fetchImpl: async () => { throw new Error('offline'); },
  });

  const res = await dispatch(handlers, '/ai-assistant.css');

  assert.equal(res.type, 'error');
  assert.equal(res.status, 0);
});

test('cache-first asset: cached copy is served without touching the network', async () => {
  let fetched = false;
  const { handlers } = loadSw({
    match: async () => okResponse('cached-css'),
    fetchImpl: async () => { fetched = true; throw new Error('should not fetch'); },
  });

  const res = await dispatch(handlers, '/ai-assistant.css');

  assert.equal(res.status, 200);
  assert.equal(await res.text(), 'cached-css');
  assert.equal(fetched, false);
});

test('cache-first asset: cache lookup rejection falls back to a direct fetch', async () => {
  const { handlers } = loadSw({
    match: async () => { throw new Error('quota'); },
    fetchImpl: async () => okResponse('fresh-css'),
  });

  const res = await dispatch(handlers, '/ai-assistant.css');

  assert.equal(res.status, 200);
  assert.equal(await res.text(), 'fresh-css');
});

test('cache-first asset: cache.put rejection does not reject respondWith()', async () => {
  const { handlers } = loadSw({
    put: async () => { throw new Error('quota'); },
    fetchImpl: async () => okResponse('fresh-css'),
  });

  const res = await dispatch(handlers, '/ai-assistant.css');
  await new Promise((r) => setImmediate(r));

  assert.equal(res.status, 200);
});

test('network-first html: offline and uncached resolves to Response.error() and does not claim cached', async () => {
  const { handlers, messages } = loadSw({
    fetchImpl: async () => { throw new Error('offline'); },
  });

  const res = await dispatch(handlers, '/about.html');
  await new Promise((r) => setImmediate(r));

  assert.equal(res.type, 'error');
  assert.equal(messages.length, 0);
});

test('network-first html: offline with cached copy serves it and discloses it', async () => {
  const { handlers, messages } = loadSw({
    match: async () => okResponse('cached-html'),
    fetchImpl: async () => { throw new Error('offline'); },
  });

  const res = await dispatch(handlers, '/about.html');
  await new Promise((r) => setImmediate(r));

  assert.equal(res.status, 200);
  assert.equal(await res.text(), 'cached-html');
  // vm-realm object vs host-realm object: compare fields, not prototypes.
  assert.equal(messages.length, 1);
  assert.equal(messages[0].type, 'SERVED_FROM_CACHE');
});
