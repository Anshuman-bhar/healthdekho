// Repeatable checks against the containerized stack (through nginx). Writes data: one policy and one payment per run.
import assert from 'node:assert/strict';
const base = process.env.TEST_API_URL, password = process.env.DEMO_PASSWORD;
assert.ok(base && password, 'Set TEST_API_URL and DEMO_PASSWORD');
async function call(path, { token, body, status = 200, headers = {} } = {}) {
  const r = await fetch(base + path, {
    method: body === undefined ? 'GET' : 'POST',
    headers: { 'Content-Type': 'application/json', ...(token && { Authorization: `Bearer ${token}` }), ...headers },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const t = await r.text();
  assert.equal(r.status, status, `${path}: ${r.status} ${t.slice(0, 300)}`);
  return t ? JSON.parse(t) : undefined;
}
const login = async email => (await call('/auth/login', { body: { email, password } })).token;

// 1. Seeded data survives container restarts (it lives in the named PostgreSQL volume).
const aarav = await login('aarav.sharma@example.com');
const seeded = (await call('/policies', { token: aarav })).find(p => p.number === 'HDP-2026-0001');
assert.ok(seeded, 'seeded policy HDP-2026-0001 exists');
assert.equal(seeded.principalPaid, '1750.00');
console.log('PASS persistence/migrations: seeded HDP-2026-0001 present, principal paid 1750.00');

// 2. Live Bedrock from inside the container, then register from the recommendation.
let done = false;
for (const email of ['meera.iyer@example.com', 'rohan.verma@example.com', 'aarav.sharma@example.com']) {
  const token = await login(email);
  const open = await call('/products', { token });
  if (open.length === 0) continue;
  const want = open[0]; // ask for a product the customer really can buy so the model's claims are checkable
  const rec = await call('/recommendations', { token, status: 201,
    body: { type: want.type, preferredTermMonths: want.termMonths, goals: want.type.toLowerCase() } });
  assert.equal(rec.outcome, 'SUCCESS');
  const ids = new Set(open.map(p => p.id));
  assert.ok(rec.items.length >= 1 && rec.items.every(i => ids.has(i.productId)), 'items are open catalog products');
  const pick = rec.items[0];
  const today = new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Kolkata' }).format(new Date());
  const policy = await call('/policies', { token, status: 201,
    body: { productId: pick.productId, startDate: today, recommendationItemId: pick.id } });
  assert.equal((await call(`/recommendations/${rec.id}`, { token })).items.find(i => i.id === pick.id).selected, true);
  console.log(`PASS live Bedrock (${email}): ${rec.items.length} item(s); registered ${pick.code} as ${policy.number}; rationale: "${pick.rationale}"`);

  // 3. Payment recording on the new policy.
  const [first] = await call(`/policies/${policy.number}/installments`, { token });
  await call(`/policies/${policy.number}/payments`, { token, status: 201,
    headers: { 'Idempotency-Key': crypto.randomUUID() },
    body: { method: 'UPI', items: [{ installmentId: first.id, amount: '500.00' }] } });
  const after = await call(`/policies/${policy.number}`, { token });
  assert.equal(after.principalPaid, '500.00');
  const found = await call(`/policies/search?number=${policy.number}`, { token });
  assert.equal(found.totalElements, 1);
  console.log(`PASS payment/search: 500.00 recorded; remaining ${after.principalRemaining}; search finds the policy`);
  done = true;
  break;
}
assert.ok(done, 'no demo customer had an open product left; start from a fresh volume (docker compose down -v on a THROWAWAY stack only)');
