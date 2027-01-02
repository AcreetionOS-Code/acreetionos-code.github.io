// @ts-check
const { test, expect } = require('@playwright/test');

// Every public page that must load. Keep in sync with sitemap.xml.
const PAGES = [
  '/',
  '/about.html',
  '/beginner.html',
  '/changelog.html',
  '/community-reviews.html',
  '/compare.html',
  '/contact.html',
  '/contributors.html',
  '/docs.html',
  '/faq.html',
  '/features.html',
  '/flash.html',
  '/governance.html',
  '/immutable.html',
  '/lightweight.html',
  '/newsletter.html',
  '/privacy.html',
  '/reader.html',
  '/requirements.html',
  '/status.html',
  '/translator.html',
  '/unofficial.html',
  '/wiki.html',
];

// Every page loads consent-init.js, whose opt-in prompt is fixed to the
// bottom of the viewport (z-index 9999) and sits on top of the wiki modal
// controls these tests click (#784). Consent is not what the smoke suite is
// testing: pre-seed an opt-in choice so no prompt renders, and stub GTM and
// Clarity so the grant path makes no request off the runner (#810: the
// granted path now loads the Clarity tag next to GTM).
test.beforeEach(async ({ page }) => {
  await page.route('https://www.googletagmanager.com/**', (route) => route.fulfill({
    status: 200,
    contentType: 'application/javascript',
    body: '',
  }));
  await page.route('https://www.clarity.ms/**', (route) => route.fulfill({
    status: 200,
    contentType: 'application/javascript',
    body: '',
  }));
  await page.context().addCookies([
    { name: 'acreetion-analytics-choice', value: 'granted', url: 'http://127.0.0.1:8823' },
  ]);
});

test('homepage loads with a title', async ({ page }) => {
  await page.goto('/');
  await expect(page).toHaveTitle(/AcreetionOS/i);
});

test('homepage has no console errors on load', async ({ page }) => {
  const errors = [];
  page.on('pageerror', (err) => errors.push(String(err)));
  await page.goto('/');
  // Allow client-side JS to run before asserting.
  await page.waitForTimeout(1500);
  expect(errors.filter((e) => !e.includes('Failed to fetch'))).toEqual([]);
});

for (const path of PAGES) {
  test(`page ${path} returns 200 with a non-empty title`, async ({ page }) => {
    const res = await page.goto(path);
    expect(res.status()).toBe(200);
    // page.title() returns document.title; avoids toHaveText's whitespace
    // normalization edge cases with multi-line <title> tags.
    const title = (await page.title()).trim();
    expect(title.length).toBeGreaterThan(0);
  });
}

test('reader renders an ingested document without its chrome', async ({ page }) => {
  await page.goto('/reader.html?src=wiki-guides/wifi.html&source=Test%20Wiki');
  await expect(page.locator('#reader-article')).toBeVisible();
  await expect(page.locator('#reader-title')).not.toBeEmpty();
  await expect(page.locator('#reader-source')).toContainText('Test Wiki');
  await expect(page.locator('#reader-content script')).toHaveCount(0);
});

test('wiki guide falls back to sanitized rendered HTML and Show raw source works', async ({ page }) => {
  await page.route('https://iso.acreetionos.org:8448/wikiapi.php**', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        parse: {
          text: '<div class="mw-parser-output"><script>window.__wikiXss=1</script><p onclick="window.__wikiXss=2">Install <a href="/title/Firefox/Privacy">Firefox</a></p><table><tr><td>Package</td></tr></table></div>',
          wikitext: '[[Category:Web browser]]\n{{Related articles start}}\nActual wikitext'
        }
      }),
    });
  });
  await page.route('**/api/chat', (route) => route.fulfill({
    status: 502,
    contentType: 'application/json',
    body: JSON.stringify({ error: 'AI service unavailable' }),
  }));
  await page.goto('/wiki.html');
  await page.evaluate(() => produceGuide('Firefox'));
  const fallback = page.locator('#modal-body .wiki-fallback');
  await expect(fallback).toBeVisible();
  await expect(fallback).toContainText('Install Firefox');
  await expect(fallback).not.toContainText('[[Category');
  await expect(fallback.locator('script')).toHaveCount(0);
  await expect(fallback.locator('[onclick]')).toHaveCount(0);
  await expect(fallback.locator('a')).toHaveAttribute('href', 'https://wiki.archlinux.org/title/Firefox/Privacy');
  await page.click('#show-raw-btn');
  await expect(page.locator('#raw-source')).toBeVisible();
  await expect(page.locator('#raw-source-text')).toContainText('Category:Web browser');
  await page.click('#show-raw-btn');
  await expect(page.locator('#raw-source')).toBeHidden();
});

test('reader refuses an off-site document', async ({ page }) => {
  await page.goto('/reader.html?src=https://example.com/page.html');
  await expect(page.locator('#reader-status')).toBeVisible();
  await expect(page.locator('#reader-status')).toContainText(/license/i);
  await expect(page.locator('#reader-article')).toBeHidden();
});

test('reader explains itself with no document given', async ({ page }) => {
  await page.goto('/reader.html');
  await expect(page.locator('#reader-intro')).toBeVisible();
});
