// Regression tests for #754: the Worker agent-readiness route must not turn a
// false raw.githubusercontent.com 404 into a site 404 when jsDelivr can serve
// the same file from repo@main. Raw stays the source of truth: when raw
// answers 200 the fallback must never be called.
// Run with: npm run test:unit  (node --test, no browser required)
import { test } from 'node:test';
import assert from 'node:assert/strict';
import worker from '../../index.js';

const RAW = 'https://raw.githubusercontent.com/AcreetionOS-Code/acreetionos-code.github.io/main';
const JSD = 'https://cdn.jsdelivr.net/gh/AcreetionOS-Code/acreetionos-code.github.io@main';

const notFound = () => new Response('not found', { status: 404 });
const css = () => new Response('body{color:red}', { status: 200, headers: { 'Content-Type': 'text/css' } });
const notFoundPage = () => new Response('<!doctype html><h1>404</h1>', { status: 200, headers: { 'Content-Type': 'text/html' } });

function mockFetch(t, handler) {
  const calls = [];
  const original = globalThis.fetch;
  globalThis.fetch = async (input) => {
    const url = String(input);
    calls.push(url);
    return handler(url);
  };
  t.after(() => { globalThis.fetch = original; });
  return calls;
}

function get(path) {
  return worker.fetch(new Request('https://acreetionos.org' + path), {}, {});
}

test('raw 404 falls back to jsDelivr and serves css', async (t) => {
  const calls = mockFetch(t, (url) => (url.startsWith(RAW) ? notFound() : css()));

  const res = await get('/ai-assistant.css');

  assert.equal(res.status, 200);
  assert.equal(res.headers.get('Content-Type'), 'text/css; charset=utf-8');
  assert.deepEqual(calls, [RAW + '/ai-assistant.css', JSD + '/ai-assistant.css']);
});

test('raw 200 never calls the jsDelivr fallback', async (t) => {
  const calls = mockFetch(t, () => css());

  const res = await get('/ai-assistant.css');

  assert.equal(res.status, 200);
  assert.deepEqual(calls, [RAW + '/ai-assistant.css']);
});

test('raw throw falls back to jsDelivr', async (t) => {
  const calls = mockFetch(t, (url) => {
    if (url.startsWith(RAW)) throw new Error('raw unreachable');
    return css();
  });

  const res = await get('/ai-assistant.css');

  assert.equal(res.status, 200);
  assert.equal(res.headers.get('Content-Type'), 'text/css; charset=utf-8');
  assert.deepEqual(calls, [RAW + '/ai-assistant.css', JSD + '/ai-assistant.css']);
});

test('both origins 404 still serves the site 404 page', async (t) => {
  const calls = mockFetch(t, (url) => (url.endsWith('/404.html') ? notFoundPage() : notFound()));

  const res = await get('/ai-assistant.css');

  assert.equal(res.status, 404);
  assert.equal(res.headers.get('Content-Type'), 'text/html; charset=utf-8');
  assert.match(await res.text(), /<h1>404<\/h1>/);
  assert.deepEqual(calls, [
    RAW + '/ai-assistant.css',
    JSD + '/ai-assistant.css',
    RAW + '/404.html',
  ]);
});

test('both origins throwing returns 502', async (t) => {
  mockFetch(t, () => { throw new Error('offline'); });

  const res = await get('/ai-assistant.css');

  assert.equal(res.status, 502);
  assert.equal(await res.text(), 'Origin unavailable');
});
