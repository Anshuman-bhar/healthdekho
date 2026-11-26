// Captures raw evidence screenshots. Usage: node capture.mjs a|b
// a: Vite 5191 -> backend 18691 (Bedrock); b: Vite 5192 -> backend 18692 (no AI provider)
import { chromium } from 'playwright-core';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const outDir = path.resolve(here, '..', '..', 'docs', 'evidence', 'screenshots');
const manifestPath = path.join(outDir, 'manifest.json');
const chromePath = path.join(process.env.LOCALAPPDATA, 'ms-playwright', 'chromium-1243', 'chrome-win64', 'chrome.exe');
const PASSWORD = 'DemoHealth123!';
const pass = process.argv[2];
fs.mkdirSync(outDir, { recursive: true });

const base = pass === 'a' ? 'http://localhost:5191' : 'http://localhost:5192';
const entries = [];

function stamp() {
  const d = new Date(Date.now() + 330 * 60000);
  return d.toISOString().replace('Z', '+05:30');
}

async function newSession(browser, email) {
  const context = await browser.newContext({ viewport: { width: 1440, height: 900 }, deviceScaleFactor: 2 });
  const page = await context.newPage();
  await page.goto(base + '/login');
  await page.getByLabel('Email address').fill(email);
  await page.getByLabel('Password').fill(PASSWORD);
  await page.getByRole('button', { name: 'Sign in' }).click();
  await page.getByRole('heading', { level: 1, name: /^Welcome,/ }).waitFor();
  return { context, page };
}

async function shot(page, file, route, user, description) {
  await page.waitForTimeout(400);
  await page.screenshot({ path: path.join(outDir, file), fullPage: true, type: 'png' });
  entries.push({ file, route, user, captured_at: stamp(), description });
  console.log('captured', file);
}

// SPA navigation without a reload, because the token is held in memory.
async function nav(page, name) {
  await page.getByRole('navigation', { name: 'Member navigation' }).getByRole('link', { name }).click();
}

async function registerFamilyHealth(page) {
  await page.getByRole('table', { name: 'Available products' }).getByRole('row', { name: /Family Health/ }).getByRole('link', { name: 'Register' }).click();
  await page.getByRole('heading', { level: 1, name: 'Policy registration' }).waitFor();
  await page.getByRole('button', { name: 'Preview policy' }).click();
  await page.getByText('Total base premium').waitFor();
}

async function passA(browser) {
  // EV-01 / EV-02 / EV-05a: Aarav
  let s = await newSession(browser, 'aarav.sharma@example.com');
  let page = s.page;
  await page.getByRole('table', { name: 'Your policies' }).getByRole('link', { name: 'HDP-2026-0001' }).waitFor();
  await page.getByRole('table', { name: 'Available products' }).waitFor();
  await shot(page, 'EV-01-dashboard-aarav.png', '/', 'aarav.sharma@example.com', 'Overview showing HDP-2026-0001');
  await shot(page, 'EV-02-available-products-aarav.png', '/', 'aarav.sharma@example.com', 'Available products catalog for Aarav (Secure Term excluded)');

  await nav(page, 'Policy search');
  await page.getByRole('textbox', { name: 'Policy number' }).fill('HDP-2026-0001');
  await page.getByRole('button', { name: 'Search' }).click();
  await page.getByRole('table', { name: 'Search results' }).getByRole('link', { name: 'HDP-2026-0001' }).waitFor();
  await shot(page, 'EV-05a-search-aarav-found.png', '/search', 'aarav.sharma@example.com', 'Aarav searches HDP-2026-0001 and finds it');
  await s.context.close();

  // EV-02b, EV-03, EV-04, EV-05b: Rohan
  s = await newSession(browser, 'rohan.verma@example.com');
  page = s.page;
  await page.getByRole('table', { name: 'Available products' }).waitFor();
  await shot(page, 'EV-02b-available-products-rohan.png', '/', 'rohan.verma@example.com', 'Available products catalog for Rohan (all three products)');

  await registerFamilyHealth(page);
  await shot(page, 'EV-03a-registration-preview-rohan.png', '/register/:id', 'rohan.verma@example.com', 'Family Health policy preview, total base premium 18,000.00');
  await page.getByRole('button', { name: 'Confirm registration' }).click();
  await page.getByRole('heading', { name: 'Policy registered' }).waitFor();
  const number = (await page.getByText(/Your policy number is/).innerText()).match(/HDP-[\w-]+/)[0];
  console.log('Rohan policy', number);
  await shot(page, 'EV-03b-registration-confirmation-rohan.png', '/register/:id', 'rohan.verma@example.com', `Registration confirmation, policy ${number}`);

  await page.getByRole('link', { name: number }).click();
  await page.getByRole('heading', { level: 1, name: `Policy ${number}` }).waitFor();
  await page.getByRole('table', { name: 'Installments' }).waitFor();
  await page.getByRole('checkbox', { name: 'Select installment 1' }).check();
  await page.getByLabel('Amount for installment 1').fill('500.00');
  await page.getByRole('button', { name: 'Record payment' }).click();
  await page.getByRole('heading', { name: 'Payment recorded' }).waitFor();
  await page.getByRole('table', { name: 'Payment receipt' }).getByText('₹500.00').first().waitFor();
  await page.getByText('₹17500.00').first().waitFor();
  await shot(page, 'EV-04a-payment-receipt-rohan.png', `/policies/${number}`, 'rohan.verma@example.com', '500.00 partial payment recorded');
  await page.evaluate(() => window.scrollTo(0, 0));
  await shot(page, 'EV-04b-policy-summary-remaining-rohan.png', `/policies/${number}`, 'rohan.verma@example.com', 'Policy summary showing remaining principal 17,500.00');

  await nav(page, 'Policy search');
  await page.getByRole('textbox', { name: 'Policy number' }).fill('HDP-2026-0001');
  await page.getByRole('button', { name: 'Search' }).click();
  await page.getByText('No matching policies found.').waitFor();
  await shot(page, 'EV-05b-search-rohan-no-result.png', '/search', 'rohan.verma@example.com', "Rohan searches Aarav's policy number: no matching policies");
  await s.context.close();

  // EV-15: Meera with live Bedrock
  s = await newSession(browser, 'meera.iyer@example.com');
  page = s.page;
  await nav(page, 'Recommendations');
  await page.getByLabel('Preferred term (months)').fill('120');
  await page.getByLabel('Product type').selectOption('SAVINGS');
  await page.getByLabel('Goals or preferences').fill('retirement savings');
  await page.getByRole('button', { name: 'Find recommendations' }).click();
  const table = page.getByRole('table', { name: 'Recommended products' });
  await table.waitFor({ timeout: 90000 });
  await shot(page, 'EV-15a-live-bedrock-recommendations-meera.png', '/recommendations', 'meera.iyer@example.com', 'Live Amazon Bedrock recommendations (SAVINGS, 120 months, retirement savings)');
  await table.getByRole('row').nth(1).getByRole('link', { name: 'Register' }).click();
  await page.getByRole('heading', { level: 1, name: 'Policy registration' }).waitFor();
  await page.getByRole('button', { name: 'Preview policy' }).click();
  await page.getByRole('button', { name: 'Confirm registration' }).click();
  await page.getByRole('heading', { name: 'Policy registered' }).waitFor();
  await shot(page, 'EV-15b-registered-from-recommendation-meera.png', '/register/:id?item=:itemId', 'meera.iyer@example.com', 'Policy registered from the first recommendation row');
  await s.context.close();
}

async function passB(browser) {
  const s = await newSession(browser, 'rohan.verma@example.com');
  const page = s.page;
  await nav(page, 'Recommendations');
  await page.getByRole('button', { name: 'Find recommendations' }).click();
  await page.getByRole('alert').filter({ hasText: 'Recommendations are unavailable right now' }).waitFor({ timeout: 90000 });
  await shot(page, 'EV-06-recommendations-unavailable.png', '/recommendations', 'rohan.verma@example.com', 'Recommendations unavailable (backend without AI provider configuration)');
  await s.context.close();
}

const browser = await chromium.launch({ executablePath: chromePath, headless: true });
try {
  if (pass === 'a') await passA(browser); else if (pass === 'b') await passB(browser); else throw new Error('usage: node capture.mjs a|b');
} finally {
  await browser.close();
  let existing = [];
  if (fs.existsSync(manifestPath)) existing = JSON.parse(fs.readFileSync(manifestPath, 'utf8')).screenshots ?? [];
  const merged = [...existing.filter(e => !entries.some(n => n.file === e.file)), ...entries].sort((x, y) => x.file.localeCompare(y.file));
  fs.writeFileSync(manifestPath, JSON.stringify({ generated_by: 'tests/e2e/capture.mjs', raw_unannotated: true, screenshots: merged }, null, 2));
}
