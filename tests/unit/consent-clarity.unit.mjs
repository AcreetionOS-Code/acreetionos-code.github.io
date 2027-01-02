// Regression tests for #810: consent-init.js must load the Microsoft Clarity
// tag (project zfm163rh20) ONLY after the analytics opt-in grant, with ad
// storage always denied -- and never for GPC, no choice, or a decline.
// Run with: npm run test:unit  (node --test, no browser required)
import { test } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import vm from 'node:vm';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../..');
const source = fs.readFileSync(path.join(root, 'consent-init.js'), 'utf8');

function makeEnv({ cookie = '', gpc = false } = {}) {
  const created = [];
  const appended = [];
  const anchor = { tagName: 'SCRIPT', parentNode: null };
  const head = {
    children: [],
    appendChild(el) { this.children.push(el); appended.push(el); el.parentNode = this; return el; },
  };
  anchor.parentNode = {
    insertBefore(el) { appended.push(el); el.parentNode = this; return el; },
  };

  function makeEl(tag) {
    const el = {
      tagName: tag.toUpperCase(),
      style: {},
      attrs: {},
      children: [],
      textContent: '',
      setAttribute(k, v) { this.attrs[k] = String(v); },
      appendChild(c) { this.children.push(c); appended.push(c); c.parentNode = el; return c; },
      addEventListener() {},
    };
    created.push(el);
    return el;
  }

  const body = makeEl('body');
  const doc = {
    readyState: 'complete',
    cookie,
    body,
    head,
    createElement: makeEl,
    createTextNode: (t) => ({ text: t }),
    getElementById: () => null,
    querySelectorAll: () => [],
    addEventListener: () => {},
    getElementsByTagName: (name) => (String(name).toLowerCase() === 'script' ? [anchor] : []),
  };

  const location = {
    protocol: 'https:',
    hostname: 'acreetionos.org',
    pathname: '/wiki.html',
    search: '',
    href: 'https://acreetionos.org/wiki.html',
  };

  const sandbox = {
    document: doc,
    location,
    navigator: { globalPrivacyControl: gpc },
    console,
    setTimeout,
  };
  sandbox.window = sandbox;
  vm.createContext(sandbox);
  vm.runInContext(source, sandbox);

  const scripts = () => appended
    .filter((el) => el && el.tagName === 'SCRIPT' && typeof el.src === 'string')
    .map((el) => el.src);
  const promptShown = () => body.children.some((c) => c.id === 'acreetion-analytics-prompt');

  return { sandbox, doc, location, scripts, promptShown, created, appended };
}

test('no choice: prompt, no Clarity, no GTM', () => {
  const env = makeEnv();
  assert.equal(env.promptShown(), true);
  assert.deepEqual(env.scripts(), []);
});

test('granted: Clarity tag + GTM load, consentv2 has ad_Storage denied', () => {
  const env = makeEnv({ cookie: 'acreetion-analytics-choice=granted' });
  // Compare parsed URLs (origin + path), not substrings -- the scripts run in
  // a sandbox where a loose string match would also accept another host.
  const urls = env.scripts().map((s) => {
    try { return new URL(s); } catch { return null; }
  }).filter(Boolean);
  assert.ok(urls.some((u) => u.origin === 'https://www.googletagmanager.com'
    && u.pathname === '/gtm.js' && u.searchParams.get('id') === 'GTM-WW9RFH5B'), 'GTM loaded');
  assert.ok(urls.some((u) => u.origin === 'https://www.clarity.ms'
    && u.pathname === '/tag/zfm163rh20'), 'Clarity tag loaded');
  assert.equal(env.sandbox.clarity.q.length, 1);
  const [cmd, payload] = env.sandbox.clarity.q[0];
  assert.equal(cmd, 'consentv2');
  assert.equal(payload.ad_Storage, 'denied');
  assert.equal(payload.analytics_Storage, 'granted');
  assert.equal(env.promptShown(), false);
});

test('GPC overrides a stored grant: nothing loads, no prompt, no redirect', () => {
  const env = makeEnv({ cookie: 'acreetion-analytics-choice=granted', gpc: true });
  assert.deepEqual(env.scripts(), []);
  assert.equal(env.promptShown(), false);
  assert.equal(env.location.href, 'https://acreetionos.org/wiki.html');
});

test('declined: redirect to noanalytic, Clarity never loads', () => {
  const env = makeEnv({ cookie: 'acreetion-analytics-choice=declined' });
  assert.deepEqual(env.scripts(), []);
  assert.equal(env.location.href, 'https://noanalytic.acreetionos.org/wiki.html');
});

test('data-clarity-mask marks the visitor-content areas', () => {
  const reader = fs.readFileSync(path.join(root, 'reader.html'), 'utf8');
  const translator = fs.readFileSync(path.join(root, 'translator.html'), 'utf8');
  const ai = fs.readFileSync(path.join(root, 'ai-assistant.js'), 'utf8');
  assert.match(reader, /id="reader-article"[^>]*data-clarity-mask="true"|data-clarity-mask="true"[^>]*id="reader-article"/);
  assert.match(translator, /id="translation-result"[^>]*data-clarity-mask="true"/);
  assert.match(ai, /data-clarity-mask/);
});
