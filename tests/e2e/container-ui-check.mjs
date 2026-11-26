// Browser check of the containerized stack through nginx: the SPA must load under the CSP, sign in, and call the API.
// Usage: node container-ui-check.mjs http://localhost:8081
import assert from 'node:assert/strict';
import path from 'node:path';
import { chromium } from 'playwright-core';

const base = process.argv[2] || 'http://localhost:8081';
const chromePath = path.join(process.env.LOCALAPPDATA, 'ms-playwright', 'chromium-1243', 'chrome-win64', 'chrome.exe');
const browser = await chromium.launch({ executablePath: chromePath, headless: true });
const page = await (await browser.newContext({ viewport: { width: 1440, height: 900 } })).newPage();
const problems = [];
page.on('console', m => { if (['error', 'warning'].includes(m.type())) problems.push(`console ${m.type()}: ${m.text()}`); });
page.on('pageerror', e => problems.push(`pageerror: ${e.message}`));
page.on('response', r => { if (r.status() >= 400 && r.url().includes('/api/')) problems.push(`HTTP ${r.status()} ${new URL(r.url()).pathname}`); });

await page.goto(base + '/login');
await page.getByLabel('Email address').fill('aarav.sharma@example.com');
await page.getByLabel('Password').fill(process.env.DEMO_PASSWORD);
await page.getByRole('button', { name: 'Sign in' }).click();
await page.getByRole('heading', { level: 1, name: /^Welcome,/ }).waitFor();
await page.getByText('HDP-2026-0001').first().waitFor({ timeout: 30000 });
assert.ok(await page.getByText('HDP-2026-0001').first().isVisible(), 'dashboard shows the seeded policy');
await page.getByRole('navigation', { name: 'Member navigation' }).getByRole('link', { name: 'Recommendations' }).click();
await page.getByRole('heading', { name: 'Recommendations' }).first().waitFor();
await page.getByLabel('Product type').selectOption('HEALTH');
await page.getByLabel('Preferred term (months)').fill('12');
await page.getByRole('button', { name: 'Find recommendations' }).click();
await page.getByRole('table', { name: 'Recommended products' }).waitFor({ timeout: 60000 });
const rows = await page.getByRole('table', { name: 'Recommended products' }).getByRole('row').count();
assert.ok(rows >= 2, 'a live recommendation row is rendered');
// Deep link must fall back to the SPA shell (reload loses the in-memory token and returns to sign-in).
const deep = await page.goto(base + '/recommendations');
assert.equal(deep.status(), 200);
await browser.close();

const csp = problems.filter(p => /Content Security Policy|Refused to/i.test(p));
assert.equal(csp.length, 0, `CSP violations: ${csp.join(' | ')}`);
console.log(`PASS UI through nginx (${base}): sign-in, dashboard, live Bedrock recommendation table (${rows - 1} row), SPA deep link 200.`);
console.log(problems.length ? `Other browser messages (${problems.length}):\n - ${problems.join('\n - ')}` : 'No console errors or failing API calls.');
