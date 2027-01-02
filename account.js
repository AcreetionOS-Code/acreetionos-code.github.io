// Acreetion Accounts + OAuth 2.0 / OpenID Connect provider
//
// Written from scratch for the AcreetionOS Worker: no third-party auth
// framework and no external identity service. State is stored as JSON objects
// in the existing R2 bucket via the Cloudflare API (the same bucket the rest
// of the Worker already uses). Cryptography uses WebCrypto only.

const BUCKET = 'acreetionos-hosting';
const ACCOUNT_PREFIX = '/api/account';
const SESSION_COOKIE = 'acre_session';
const SESSION_TTL = 30 * 24 * 60 * 60;       // 30 days
const CODE_TTL = 5 * 60;                     // 5 minutes
const ACCESS_TTL = 60 * 60;                  // 1 hour
const REFRESH_TTL = 30 * 24 * 60 * 60;       // 30 days
const PBKDF2_ITERATIONS = 100000;
const SUPPORTED_SCOPES = ['openid', 'profile', 'email'];
const CLIENT_ID_PREFIX = 'acr_';
const CLIENT_SECRET_PREFIX = 'acs_';

const rateBuckets = new Map();

function json(data, status = 200, extra = {}) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      'Content-Type': 'application/json; charset=utf-8',
      'Cache-Control': 'no-store',
      'Access-Control-Allow-Origin': '*',
      ...extra,
    },
  });
}

function oauthError(error, description, status = 400, extra = {}) {
  return json({ error, error_description: description, ...extra }, status);
}

function redirect(location, status = 302, extra = {}) {
  return new Response(null, { status, headers: { Location: location, 'Cache-Control': 'no-store', ...extra } });
}

function nowSec() { return Math.floor(Date.now() / 1000); }

function randomBytes(n) {
  const b = new Uint8Array(n);
  crypto.getRandomValues(b);
  return b;
}

function toBase64Url(bytes) {
  let s = '';
  for (const b of bytes) s += String.fromCharCode(b);
  return btoa(s).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

function fromBase64Url(str) {
  const pad = str.length % 4 ? '='.repeat(4 - (str.length % 4)) : '';
  const bin = atob(str.replace(/-/g, '+').replace(/_/g, '/') + pad);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}

function randomToken(bytes = 32) { return toBase64Url(randomBytes(bytes)); }

function hex(buf) {
  return Array.from(new Uint8Array(buf), b => b.toString(16).padStart(2, '0')).join('');
}

async function sha256Hex(text) {
  const d = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(text));
  return hex(d);
}

async function sha256Base64Url(text) {
  const d = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(text));
  return toBase64Url(new Uint8Array(d));
}

function timingSafeEqual(a, b) {
  a = String(a || ''); b = String(b || '');
  let diff = a.length ^ b.length;
  const len = Math.max(a.length, b.length);
  for (let i = 0; i < len; i++) diff |= (a.charCodeAt(i) || 0) ^ (b.charCodeAt(i) || 0);
  return diff === 0;
}

function normalizeEmail(email) { return String(email || '').trim().toLowerCase(); }
function normalizeUsername(u) { return String(u || '').trim().toLowerCase(); }

function validEmail(email) {
  return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email) && email.length <= 254;
}
function validUsername(u) {
  return /^[a-zA-Z0-9][a-zA-Z0-9._-]{2,31}$/.test(u);
}

// ── R2 JSON store (with in-memory test backend) ────────────────────────────
async function storeGet(env, key) {
  if (env.ACCOUNT_TEST_STORE) {
    const v = env.ACCOUNT_TEST_STORE.get(key);
    return v === undefined ? null : JSON.parse(v);
  }
  if (!env.CLOUDFLARE_API_TOKEN || !env.CLOUDFLARE_ACCOUNT_ID) return null;
  const url = `https://api.cloudflare.com/client/v4/accounts/${env.CLOUDFLARE_ACCOUNT_ID}/r2/buckets/${BUCKET}/objects/${encodeURIComponent(key)}`;
  const res = await fetch(url, { headers: { Authorization: `Bearer ${env.CLOUDFLARE_API_TOKEN}` } });
  if (!res.ok) return null;
  try { return await res.json(); } catch { return null; }
}

async function storePut(env, key, value) {
  if (env.ACCOUNT_TEST_STORE) {
    env.ACCOUNT_TEST_STORE.set(key, JSON.stringify(value));
    return true;
  }
  if (!env.CLOUDFLARE_API_TOKEN || !env.CLOUDFLARE_ACCOUNT_ID) return false;
  const url = `https://api.cloudflare.com/client/v4/accounts/${env.CLOUDFLARE_ACCOUNT_ID}/r2/buckets/${BUCKET}/objects/${encodeURIComponent(key)}`;
  const res = await fetch(url, {
    method: 'PUT',
    headers: {
      Authorization: `Bearer ${env.CLOUDFLARE_API_TOKEN}`,
      'Content-Type': 'application/json',
    },
    body: JSON.stringify(value),
  });
  return res.ok;
}

async function storeDelete(env, key) {
  if (env.ACCOUNT_TEST_STORE) { env.ACCOUNT_TEST_STORE.delete(key); return true; }
  if (!env.CLOUDFLARE_API_TOKEN || !env.CLOUDFLARE_ACCOUNT_ID) return false;
  const url = `https://api.cloudflare.com/client/v4/accounts/${env.CLOUDFLARE_ACCOUNT_ID}/r2/buckets/${BUCKET}/objects/${encodeURIComponent(key)}`;
  const res = await fetch(url, { method: 'DELETE', headers: { Authorization: `Bearer ${env.CLOUDFLARE_API_TOKEN}` } });
  return res.ok;
}

// ── Password hashing (PBKDF2-SHA256) ───────────────────────────────────────
async function hashPassword(password, saltB64 = null) {
  const salt = saltB64 ? fromBase64Url(saltB64) : randomBytes(16);
  const baseKey = await crypto.subtle.importKey('raw', new TextEncoder().encode(password), 'PBKDF2', false, ['deriveBits']);
  const bits = await crypto.subtle.deriveBits(
    { name: 'PBKDF2', salt, iterations: PBKDF2_ITERATIONS, hash: 'SHA-256' },
    baseKey,
    256
  );
  return {
    algorithm: 'pbkdf2-sha256',
    iterations: PBKDF2_ITERATIONS,
    salt: toBase64Url(salt),
    hash: toBase64Url(new Uint8Array(bits)),
  };
}

async function verifyPassword(password, record) {
  if (!record || record.algorithm !== 'pbkdf2-sha256') return false;
  const baseKey = await crypto.subtle.importKey('raw', new TextEncoder().encode(password), 'PBKDF2', false, ['deriveBits']);
  const bits = await crypto.subtle.deriveBits(
    { name: 'PBKDF2', salt: fromBase64Url(record.salt), iterations: record.iterations, hash: 'SHA-256' },
    baseKey,
    256
  );
  return timingSafeEqual(toBase64Url(new Uint8Array(bits)), record.hash);
}

// ── Public user/client representations ─────────────────────────────────────
function publicUser(user) {
  return {
    sub: user.sub,
    email: user.email,
    username: user.username,
    name: user.name || user.username,
    created_at: user.created_at,
    updated_at: user.updated_at,
  };
}

function userClaims(user, scope = '') {
  const scopes = new Set(String(scope).split(/\s+/).filter(Boolean));
  const out = { sub: user.sub };
  if (scopes.has('profile')) {
    out.name = user.name || user.username;
    out.preferred_username = user.username;
    out.updated_at = Math.floor(new Date(user.updated_at || user.created_at).getTime() / 1000);
  }
  if (scopes.has('email')) {
    out.email = user.email;
    out.email_verified = false;
  }
  return out;
}

// ── Sessions ───────────────────────────────────────────────────────────────
function parseCookies(request) {
  const out = {};
  const raw = request.headers.get('Cookie') || '';
  for (const part of raw.split(';')) {
    const i = part.indexOf('=');
    if (i < 0) continue;
    out[part.slice(0, i).trim()] = decodeURIComponent(part.slice(i + 1).trim());
  }
  return out;
}

async function getSession(request, env) {
  const sid = parseCookies(request)[SESSION_COOKIE];
  if (!sid) return null;
  const rec = await storeGet(env, 'account-session-' + await sha256Hex(sid));
  if (!rec || rec.expires_at < nowSec()) return null;
  const user = await storeGet(env, 'account-user-' + rec.sub);
  if (!user) return null;
  return { sid, rec, user };
}

async function createSession(env, user) {
  const sid = randomToken(32);
  const rec = {
    sub: user.sub,
    created_at: nowSec(),
    expires_at: nowSec() + SESSION_TTL,
    auth_time: nowSec(),
  };
  await storePut(env, 'account-session-' + await sha256Hex(sid), rec);
  return { sid, rec };
}

function sessionCookie(sid, maxAge = SESSION_TTL) {
  return `${SESSION_COOKIE}=${encodeURIComponent(sid)}; Path=/; HttpOnly; Secure; SameSite=Lax; Max-Age=${maxAge}`;
}

function clearSessionCookie() {
  return `${SESSION_COOKIE}=; Path=/; HttpOnly; Secure; SameSite=Lax; Max-Age=0`;
}

// ── Signing key + JWT (RS256) ──────────────────────────────────────────────
async function getSigningKey(env) {
  const existing = await storeGet(env, 'account-signing-key.json');
  if (existing && existing.privateJwk && existing.publicJwk) {
    const privateKey = await crypto.subtle.importKey(
      'jwk', existing.privateJwk, { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['sign']
    );
    return { kid: existing.kid, privateKey, publicJwk: existing.publicJwk };
  }
  const pair = await crypto.subtle.generateKey(
    { name: 'RSASSA-PKCS1-v1_5', modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: 'SHA-256' },
    true, ['sign', 'verify']
  );
  const privateJwk = await crypto.subtle.exportKey('jwk', pair.privateKey);
  const publicJwk = await crypto.subtle.exportKey('jwk', pair.publicKey);
  const kid = 'acr-' + randomToken(8);
  const record = { kid, privateJwk, publicJwk: { ...publicJwk, kid, use: 'sig', alg: 'RS256' } };
  await storePut(env, 'account-signing-key.json', record);
  const privateKey = await crypto.subtle.importKey(
    'jwk', record.privateJwk, { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['sign']
  );
  return { kid, privateKey, publicJwk: record.publicJwk };
}

async function signJwt(env, payload, headerExtra = {}) {
  const key = await getSigningKey(env);
  const header = { alg: 'RS256', typ: 'JWT', kid: key.kid, ...headerExtra };
  const encoder = new TextEncoder();
  const signingInput = toBase64Url(encoder.encode(JSON.stringify(header))) + '.' +
                       toBase64Url(encoder.encode(JSON.stringify(payload)));
  const sig = await crypto.subtle.sign('RSASSA-PKCS1-v1_5', key.privateKey, encoder.encode(signingInput));
  return signingInput + '.' + toBase64Url(new Uint8Array(sig));
}

function issuer(env, origin) {
  // Stable canonical issuer; the API is also reachable at account.acreetionos.org.
  return (env.ACCOUNT_ISSUER || ('https://acreetionos.org' + ACCOUNT_PREFIX)).replace(/\/$/, '');
}

function absolute(env, origin, path) {
  return issuer(env, origin) + path;
}

// ── Clients ────────────────────────────────────────────────────────────────
async function getClient(env, clientId) {
  if (!clientId || !/^[A-Za-z0-9_.-]{4,120}$/.test(clientId)) return null;
  return storeGet(env, 'account-client-' + clientId);
}

async function authenticateClient(request, params, env) {
  let clientId = params.get('client_id') || '';
  let clientSecret = params.get('client_secret') || '';
  const auth = request.headers.get('Authorization') || '';
  if (auth.startsWith('Basic ')) {
    try {
      const decoded = atob(auth.slice(6).trim());
      const i = decoded.indexOf(':');
      if (i >= 0) {
        clientId = decodeURIComponent(decoded.slice(0, i));
        clientSecret = decodeURIComponent(decoded.slice(i + 1));
      }
    } catch {}
  }
  if (!clientId) return { error: 'invalid_client', description: 'client_id is required' };
  const client = await getClient(env, clientId);
  if (!client) return { error: 'invalid_client', description: 'Unknown client' };
  if (!client.public) {
    const suppliedHash = await sha256Hex(clientSecret);
    if (!clientSecret || !timingSafeEqual(suppliedHash, client.secret_hash || '')) {
      return { error: 'invalid_client', description: 'Invalid client credentials' };
    }
  }
  return { client };
}

function validateRedirectUris(list) {
  if (!Array.isArray(list) || list.length === 0 || list.length > 20) return null;
  const out = [];
  for (const uri of list) {
    let u;
    try { u = new URL(uri); } catch { return null; }
    if (u.hash) return null;
    const isLocal = u.hostname === 'localhost' || u.hostname === '127.0.0.1';
    if (u.protocol !== 'https:' && !(isLocal && u.protocol === 'http:')) return null;
    out.push(uri);
  }
  return [...new Set(out)];
}

// ── OAuth codes/tokens ─────────────────────────────────────────────────────
async function issueTokenSet(env, origin, user, client, scope, nonce = null, authTime = null) {
  const access = randomToken(32);
  const refresh = randomToken(40);
  const now = nowSec();
  const scopeStr = scope || 'openid profile email';
  const accessRec = {
    token_type: 'access',
    sub: user.sub,
    client_id: client.client_id,
    scope: scopeStr,
    iat: now,
    exp: now + ACCESS_TTL,
  };
  const refreshRec = {
    token_type: 'refresh',
    sub: user.sub,
    client_id: client.client_id,
    scope: scopeStr,
    iat: now,
    exp: now + REFRESH_TTL,
  };
  await storePut(env, 'account-access-' + await sha256Hex(access), accessRec);
  await storePut(env, 'account-refresh-' + await sha256Hex(refresh), refreshRec);
  const body = {
    access_token: access,
    token_type: 'Bearer',
    expires_in: ACCESS_TTL,
    refresh_token: refresh,
    scope: scopeStr,
  };
  if (String(scopeStr).split(/\s+/).includes('openid')) {
    const iss = issuer(env, origin);
    const idPayload = {
      iss,
      sub: user.sub,
      aud: client.client_id,
      azp: client.client_id,
      iat: now,
      exp: now + ACCESS_TTL,
      auth_time: authTime || now,
      ...userClaims(user, scopeStr),
    };
    if (nonce) idPayload.nonce = nonce;
    body.id_token = await signJwt(env, idPayload);
  }
  return body;
}

function appendQuery(uri, params) {
  const u = new URL(uri);
  for (const [k, v] of Object.entries(params)) {
    if (v !== null && v !== undefined) u.searchParams.set(k, v);
  }
  return u.toString();
}

function sanitizeReturn(to) {
  if (!to) return '/account/';
  if (to.startsWith('/') && !to.startsWith('//')) return to;
  try {
    const u = new URL(to);
    if (u.protocol === 'https:' && (u.hostname === 'acreetionos.org' || u.hostname === 'www.acreetionos.org')) return to;
  } catch {}
  return '/account/';
}

// ── Handlers ───────────────────────────────────────────────────────────────
async function handleRegister(request, env, origin) {
  let body;
  try { body = await request.json(); } catch { return json({ error: 'invalid_json', message: 'Send JSON.' }, 400); }
  const email = normalizeEmail(body.email);
  const username = String(body.username || '').trim() || email.split('@')[0];
  const password = String(body.password || '');
  const name = String(body.name || username).trim().slice(0, 100);
  if (!validEmail(email)) return json({ error: 'invalid_email', message: 'Enter a valid email address.' }, 400);
  if (!validUsername(username)) return json({ error: 'invalid_username', message: 'Username must be 3-32 characters: letters, numbers, dot, dash, underscore.' }, 400);
  if (password.length < 8) return json({ error: 'weak_password', message: 'Password must be at least 8 characters.' }, 400);
  if (password.length > 256) return json({ error: 'invalid_password', message: 'Password is too long.' }, 400);
  const emailKey = 'account-email-' + await sha256Hex(email);
  const userKey = 'account-username-' + await sha256Hex(normalizeUsername(username));
  if (await storeGet(env, emailKey)) return json({ error: 'email_taken', message: 'An account with that email already exists.' }, 409);
  if (await storeGet(env, userKey)) return json({ error: 'username_taken', message: 'That username is already taken.' }, 409);
  const sub = 'usr_' + randomToken(12);
  const now = new Date().toISOString();
  const user = {
    sub, email, username, name,
    password: await hashPassword(password),
    created_at: now, updated_at: now,
  };
  if (!await storePut(env, 'account-user-' + sub, user)) return json({ error: 'storage_error', message: 'Could not save account.' }, 500);
  await storePut(env, emailKey, { sub });
  await storePut(env, userKey, { sub });
  const { sid } = await createSession(env, user);
  return json({ authenticated: true, user: publicUser(user) }, 201, { 'Set-Cookie': sessionCookie(sid) });
}

async function handleLogin(request, env) {
  let body;
  try { body = await request.json(); } catch { return json({ error: 'invalid_json', message: 'Send JSON.' }, 400); }
  const identifier = String(body.identifier || body.email || body.username || '').trim();
  const password = String(body.password || '');
  if (!identifier || !password) return json({ error: 'missing_credentials', message: 'Enter your email/username and password.' }, 400);
  // Small per-isolate brake against rapid password guessing.
  const ip = request.headers.get('CF-Connecting-IP') || 'unknown';
  const k = 'login:' + ip;
  const bucket = rateBuckets.get(k) || { count: 0, reset: Date.now() + 10 * 60 * 1000 };
  if (bucket.reset < Date.now()) { bucket.count = 0; bucket.reset = Date.now() + 10 * 60 * 1000; }
  if (bucket.count >= 20) return json({ error: 'rate_limited', message: 'Too many attempts. Try again in a few minutes.' }, 429);
  bucket.count++; rateBuckets.set(k, bucket);

  let ref = null;
  if (identifier.includes('@')) ref = await storeGet(env, 'account-email-' + await sha256Hex(normalizeEmail(identifier)));
  else ref = await storeGet(env, 'account-username-' + await sha256Hex(normalizeUsername(identifier)));
  if (!ref) {
    // Avoid a cheap timing distinction between missing accounts and wrong passwords.
    await hashPassword(password);
    return json({ error: 'invalid_credentials', message: 'Incorrect email/username or password.' }, 401);
  }
  const user = await storeGet(env, 'account-user-' + ref.sub);
  if (!user || !(await verifyPassword(password, user.password))) {
    return json({ error: 'invalid_credentials', message: 'Incorrect email/username or password.' }, 401);
  }
  const { sid } = await createSession(env, user);
  return json({ authenticated: true, user: publicUser(user) }, 200, { 'Set-Cookie': sessionCookie(sid) });
}

async function handleLogout(request, env) {
  const sid = parseCookies(request)[SESSION_COOKIE];
  if (sid) await storeDelete(env, 'account-session-' + await sha256Hex(sid));
  return json({ authenticated: false }, 200, { 'Set-Cookie': clearSessionCookie() });
}

async function handlePasswordChange(request, env) {
  const session = await getSession(request, env);
  if (!session) return json({ error: 'unauthorized', message: 'Sign in first.' }, 401);
  let body;
  try { body = await request.json(); } catch { return json({ error: 'invalid_json' }, 400); }
  const current = String(body.current_password || '');
  const next = String(body.new_password || '');
  if (!(await verifyPassword(current, session.user.password))) return json({ error: 'invalid_credentials', message: 'Current password is incorrect.' }, 401);
  if (next.length < 8) return json({ error: 'weak_password', message: 'New password must be at least 8 characters.' }, 400);
  const user = await storeGet(env, 'account-user-' + session.user.sub);
  user.password = await hashPassword(next);
  user.updated_at = new Date().toISOString();
  await storePut(env, 'account-user-' + user.sub, user);
  return json({ ok: true, user: publicUser(user) });
}

async function handleAuthorize(request, env, url, origin) {
  const p = url.searchParams;
  const clientId = p.get('client_id') || '';
  const redirectUri = p.get('redirect_uri') || '';
  const responseType = p.get('response_type') || '';
  const scope = p.get('scope') || 'openid profile email';
  const state = p.get('state');
  const nonce = p.get('nonce');
  const codeChallenge = p.get('code_challenge');
  const codeChallengeMethod = p.get('code_challenge_method');

  const client = await getClient(env, clientId);
  if (!client) return json({ error: 'invalid_client', message: 'Unknown client_id.' }, 400);
  if (!redirectUri || !client.redirect_uris.includes(redirectUri)) {
    return json({ error: 'invalid_request', message: 'redirect_uri is missing or does not match a registered URI.' }, 400);
  }
  const redirectError = (error, description) =>
    redirect(appendQuery(redirectUri, { error, error_description: description, state }));
  if (responseType !== 'code') return redirectError('unsupported_response_type', 'Only response_type=code is supported.');
  if (client.public && (!codeChallenge || codeChallengeMethod !== 'S256')) {
    return redirectError('invalid_request', 'Public clients must use PKCE with code_challenge_method=S256.');
  }
  if (codeChallenge && codeChallengeMethod !== 'S256') return redirectError('invalid_request', 'Only S256 PKCE is supported.');
  const allowed = new Set((client.scopes && client.scopes.length ? client.scopes : SUPPORTED_SCOPES));
  const requested = String(scope).split(/\s+/).filter(Boolean);
  const granted = requested.filter(s => allowed.has(s));
  if (granted.length === 0) return redirectError('invalid_scope', 'No requested scope is allowed for this client.');

  const session = await getSession(request, env);
  if (!session) {
    return redirect(origin + '/account/?return=' + encodeURIComponent(url.pathname + url.search));
  }
  const code = randomToken(32);
  const rec = {
    client_id: client.client_id,
    redirect_uri: redirectUri,
    sub: session.user.sub,
    scope: granted.join(' '),
    code_challenge: codeChallenge || null,
    code_challenge_method: codeChallengeMethod || null,
    nonce: nonce || null,
    auth_time: session.rec.auth_time || nowSec(),
    expires_at: nowSec() + CODE_TTL,
  };
  await storePut(env, 'account-code-' + await sha256Hex(code), rec);
  return redirect(appendQuery(redirectUri, { code, state }));
}

async function readTokenParams(request) {
  const ct = (request.headers.get('Content-Type') || '').toLowerCase();
  if (ct.includes('application/json')) {
    try {
      const j = await request.json();
      const p = new URLSearchParams();
      for (const [k, v] of Object.entries(j || {})) if (v !== null && v !== undefined) p.set(k, String(v));
      return p;
    } catch { return null; }
  }
  try { return new URLSearchParams(await request.text()); } catch { return null; }
}

async function handleToken(request, env, origin) {
  if (request.method !== 'POST') return oauthError('invalid_request', 'POST required', 405);
  const p = await readTokenParams(request);
  if (!p) return oauthError('invalid_request', 'Malformed request body');
  const auth = await authenticateClient(request, p, env);
  if (auth.error) return oauthError(auth.error, auth.description, 401);
  const client = auth.client;
  const grantType = p.get('grant_type') || '';
  const now = nowSec();

  if (grantType === 'authorization_code') {
    const code = p.get('code') || '';
    const redirectUri = p.get('redirect_uri') || '';
    if (!code) return oauthError('invalid_request', 'code is required');
    const codeKey = 'account-code-' + await sha256Hex(code);
    const rec = await storeGet(env, codeKey);
    if (!rec) return oauthError('invalid_grant', 'Authorization code is invalid or already used');
    await storeDelete(env, codeKey);
    if (rec.expires_at < now) return oauthError('invalid_grant', 'Authorization code has expired');
    if (rec.client_id !== client.client_id) return oauthError('invalid_grant', 'Authorization code was issued to another client');
    if (redirectUri && redirectUri !== rec.redirect_uri) return oauthError('invalid_grant', 'redirect_uri mismatch');
    if (rec.code_challenge) {
      const verifier = p.get('code_verifier') || '';
      if (!verifier) return oauthError('invalid_grant', 'code_verifier is required');
      const computed = await sha256Base64Url(verifier);
      if (!timingSafeEqual(computed, rec.code_challenge)) return oauthError('invalid_grant', 'PKCE verification failed');
    } else if (client.public) {
      return oauthError('invalid_grant', 'Public clients must use PKCE');
    }
    const user = await storeGet(env, 'account-user-' + rec.sub);
    if (!user) return oauthError('invalid_grant', 'Account no longer exists');
    const tokens = await issueTokenSet(env, origin, user, client, rec.scope, rec.nonce, rec.auth_time);
    return json(tokens);
  }

  if (grantType === 'refresh_token') {
    const raw = p.get('refresh_token') || '';
    if (!raw) return oauthError('invalid_request', 'refresh_token is required');
    const key = 'account-refresh-' + await sha256Hex(raw);
    const rec = await storeGet(env, key);
    if (!rec || rec.expires_at < now || rec.client_id !== client.client_id) return oauthError('invalid_grant', 'Refresh token is invalid or expired');
    await storeDelete(env, key); // rotate on every use
    const user = await storeGet(env, 'account-user-' + rec.sub);
    if (!user) return oauthError('invalid_grant', 'Account no longer exists');
    const tokens = await issueTokenSet(env, origin, user, client, rec.scope, null, now);
    return json(tokens);
  }

  return oauthError('unsupported_grant_type', 'Supported grants: authorization_code, refresh_token');
}

async function bearerRecord(request, env) {
  const auth = request.headers.get('Authorization') || '';
  if (!auth.startsWith('Bearer ')) return null;
  const raw = auth.slice(7).trim();
  if (!raw) return null;
  const rec = await storeGet(env, 'account-access-' + await sha256Hex(raw));
  if (!rec || rec.expires_at < nowSec()) return null;
  return { raw, rec };
}

async function handleUserinfo(request, env) {
  const b = await bearerRecord(request, env);
  if (!b) return json({ error: 'invalid_token', error_description: 'Missing or expired access token' }, 401, { 'WWW-Authenticate': 'Bearer error="invalid_token"' });
  const user = await storeGet(env, 'account-user-' + b.rec.sub);
  if (!user) return json({ error: 'invalid_token' }, 401);
  return json(userClaims(user, b.rec.scope));
}

async function handleIntrospect(request, env) {
  if (request.method !== 'POST') return oauthError('invalid_request', 'POST required', 405);
  const p = await readTokenParams(request);
  if (!p) return oauthError('invalid_request', 'Malformed request body');
  const raw = p.get('token') || '';
  if (!raw) return json({ active: false });
  const hash = await sha256Hex(raw);
  for (const kind of ['access', 'refresh']) {
    const rec = await storeGet(env, 'account-' + kind + '-' + hash);
    if (rec && rec.expires_at > nowSec()) {
      return json({
        active: true,
        scope: rec.scope,
        client_id: rec.client_id,
        sub: rec.sub,
        token_type: kind === 'access' ? 'Bearer' : 'refresh_token',
        exp: rec.expires_at,
        iat: rec.iat,
      });
    }
  }
  return json({ active: false });
}

async function handleRevoke(request, env) {
  if (request.method !== 'POST') return oauthError('invalid_request', 'POST required', 405);
  const p = await readTokenParams(request);
  if (!p) return oauthError('invalid_request', 'Malformed request body');
  const raw = p.get('token') || '';
  if (raw) {
    const hash = await sha256Hex(raw);
    await storeDelete(env, 'account-access-' + hash);
    await storeDelete(env, 'account-refresh-' + hash);
  }
  return new Response(null, { status: 200, headers: { 'Cache-Control': 'no-store' } });
}

async function handleCreateClient(request, env) {
  if (request.method !== 'POST') return json({ error: 'method_not_allowed' }, 405);
  const adminKey = request.headers.get('X-Admin-Key') || '';
  if (!env.SECRET_SAUCE || !timingSafeEqual(adminKey, env.SECRET_SAUCE)) {
    return json({ error: 'unauthorized', message: 'X-Admin-Key is required.' }, 401);
  }
  let body;
  try { body = await request.json(); } catch { return json({ error: 'invalid_json' }, 400); }
  const name = String(body.name || '').trim().slice(0, 120);
  if (!name) return json({ error: 'invalid_client_name', message: 'name is required.' }, 400);
  const redirectUris = validateRedirectUris(body.redirect_uris);
  if (!redirectUris) return json({ error: 'invalid_redirect_uris', message: 'Provide HTTPS redirect URIs (http://localhost allowed for development).' }, 400);
  const isPublic = body.public !== false; // default public (PKCE); set false for confidential clients
  const scopes = Array.isArray(body.scopes) ? body.scopes.filter(s => SUPPORTED_SCOPES.includes(s)) : SUPPORTED_SCOPES;
  const clientId = CLIENT_ID_PREFIX + randomToken(12);
  const clientSecret = isPublic ? null : CLIENT_SECRET_PREFIX + randomToken(24);
  const record = {
    client_id: clientId,
    name,
    redirect_uris: redirectUris,
    public: isPublic,
    scopes: scopes.length ? scopes : SUPPORTED_SCOPES,
    secret_hash: clientSecret ? await sha256Hex(clientSecret) : null,
    created_at: new Date().toISOString(),
  };
  if (!await storePut(env, 'account-client-' + clientId, record)) return json({ error: 'storage_error' }, 500);
  return json({
    client_id: clientId,
    client_secret: clientSecret,
    name,
    redirect_uris: redirectUris,
    public: isPublic,
    scopes: record.scopes,
    token_endpoint_auth_method: isPublic ? 'none' : 'client_secret_post',
  }, 201);
}

async function handleDiscovery(env, origin) {
  const base = issuer(env, origin);
  return json({
    issuer: base,
    authorization_endpoint: base + '/oauth/authorize',
    token_endpoint: base + '/oauth/token',
    userinfo_endpoint: base + '/oauth/userinfo',
    jwks_uri: base + '/jwks.json',
    introspection_endpoint: base + '/oauth/introspect',
    revocation_endpoint: base + '/oauth/revoke',
    response_types_supported: ['code'],
    response_modes_supported: ['query'],
    grant_types_supported: ['authorization_code', 'refresh_token'],
    subject_types_supported: ['public'],
    id_token_signing_alg_values_supported: ['RS256'],
    scopes_supported: SUPPORTED_SCOPES,
    token_endpoint_auth_methods_supported: ['client_secret_basic', 'client_secret_post', 'none'],
    code_challenge_methods_supported: ['S256'],
    claims_supported: ['sub', 'iss', 'aud', 'exp', 'iat', 'auth_time', 'nonce', 'name', 'preferred_username', 'email', 'email_verified', 'updated_at'],
  }, 200, { 'Cache-Control': 'public, max-age=300' });
}

async function handleJwks(env) {
  const key = await getSigningKey(env);
  return json({ keys: [key.publicJwk] }, 200, { 'Cache-Control': 'public, max-age=300' });
}

export async function handleAccountRequest(request, env) {
  try {
    return await handleAccountRequestUnsafe(request, env);
  } catch (err) {
    console.error("account_error", err && err.stack || String(err));
    return json({ error: "server_error", message: "The account service hit an unexpected error. Please try again." }, 500);
  }
}

async function handleAccountRequestUnsafe(request, env) {
  const url = new URL(request.url);
  const origin = url.origin;
  let path = url.pathname.startsWith(ACCOUNT_PREFIX) ? url.pathname.slice(ACCOUNT_PREFIX.length) : url.pathname;
  if (!path) path = '/';
  const method = request.method.toUpperCase();

  if (method === 'OPTIONS') return new Response(null, { status: 204, headers: { 'Access-Control-Allow-Origin': '*', 'Access-Control-Allow-Headers': 'Content-Type, Authorization, X-Admin-Key', 'Access-Control-Allow-Methods': 'GET, POST, OPTIONS' } });

  if (path === '/.well-known/openid-configuration' || path === '/oauth/.well-known/openid-configuration') {
    return handleDiscovery(env, origin);
  }
  if (path === '/jwks.json') return handleJwks(env);

  if (path === '/register' && method === 'POST') return handleRegister(request, env, origin);
  if (path === '/login' && method === 'POST') return handleLogin(request, env, origin);
  if (path === '/logout' && method === 'POST') return handleLogout(request, env);
  if (path === '/password' && method === 'POST') return handlePasswordChange(request, env);
  if (path === '/session' && method === 'GET') {
    const session = await getSession(request, env);
    if (!session) return json({ authenticated: false }, 200);
    return json({ authenticated: true, user: publicUser(session.user), auth_time: session.rec.auth_time }, 200);
  }

  if (path === '/oauth/authorize' && method === 'GET') return handleAuthorize(request, env, url, origin);
  if (path === '/oauth/token' && method === 'POST') return handleToken(request, env, origin);
  if (path === '/oauth/userinfo' && (method === 'GET' || method === 'POST')) return handleUserinfo(request, env);
  if (path === '/oauth/introspect' && method === 'POST') return handleIntrospect(request, env);
  if (path === '/oauth/revoke' && method === 'POST') return handleRevoke(request, env);
  if (path === '/admin/clients' && method === 'POST') return handleCreateClient(request, env);

  return json({ error: 'not_found', message: 'Unknown account endpoint.' }, 404);
}
