// Run only against a freshly seeded, disposable demo database. This test creates a policy and payments.
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
const base = process.env.TEST_API_URL;
const password = process.env.DEMO_PASSWORD;
assert.ok(base && password, 'Set TEST_API_URL and DEMO_PASSWORD explicitly for the disposable demo.');
async function call(path, { token, body, status = 200, key } = {}) {
  const response = await fetch(base + path, {
    method: body === undefined ? 'GET' : 'POST',
    headers: {
      'Content-Type': 'application/json',
      ...(token && { Authorization: `Bearer ${token}` }),
      ...(key && { 'Idempotency-Key': key }),
    },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const text = await response.text();
  assert.equal(response.status, status, `${path}: ${response.status} ${text.slice(0, 400)}`);
  return text ? JSON.parse(text) : undefined;
}
const login = async email => (await call('/auth/login', { body: { email, password } })).token;
await call('/policies', { status: 401 });
await call('/auth/login', { body: { email: 'rohan.verma@example.com', password: 'invalid' }, status: 401 });
const aarav = await login('aarav.sharma@example.com');
const rohan = await login('rohan.verma@example.com');
assert.equal((await call('/me', { token: rohan })).name, 'Rohan Verma');
const sample = (await call('/policies', { token: aarav }))[0];
assert.equal(sample.number, 'HDP-2026-0001');
assert.equal(sample.maturityDate, '2046-11-19');
assert.equal(sample.totalBasePremium, '300000.00');
assert.equal(sample.principalPaid, '1750.00');
assert.equal((await call(`/policies/${sample.number}/installments`, { token: aarav })).length, 240);
assert.ok(!(await call('/products', { token: aarav })).some(p => p.id === 201));
await call(`/policies/${sample.number}`, { token: rohan, status: 404 });
assert.equal((await call(`/policies/search?number=${sample.number}`, { token: rohan })).totalElements, 0);
await call('/policies/search?dob=2000-01-10', { token: rohan, status: 400 });
const date = new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Kolkata', year:'numeric', month:'2-digit', day:'2-digit' }).format(new Date());
// Historical request is owned by Rohan, and references the Family Health product.
const historical = await call('/recommendations/6002', { token: rohan });
assert.equal(historical.items[0].productId, 202);
await call('/recommendations/6002', { token: aarav, status: 404 });
const registration = { productId: 202, startDate: date, recommendationItemId: historical.items[0].id };
const preview = await call('/policies/preview', { token: rohan, body: registration });
assert.equal(preview.totalBasePremium, '18000.00');
const results = await Promise.all([0, 1].map(() => fetch(base + '/policies', {
  method: 'POST', headers: { Authorization: `Bearer ${rohan}`, 'Content-Type': 'application/json' }, body: JSON.stringify(registration),
})));
assert.deepEqual(results.map(r => r.status).sort(), [201, 409]);
const policy = await results.find(r => r.status === 201).json();
assert.equal((await call('/recommendations/6002', { token: rohan })).items[0].selected, true);
const path = `/policies/${policy.number}`;
const [first] = await call(path + '/installments', { token: rohan });
const payment = amount => ({ method: 'UPI', items: [{ installmentId: first.id, amount }] });
const key = randomUUID();
const posts = await Promise.all([0, 1].map(() => call(path + '/payments', { token: rohan, key, body: payment('500.00'), status: 201 })));
assert.equal(posts[0][0].reference, posts[1][0].reference);
await call(path + '/payments', { token: rohan, key, body: payment('499.00'), status: 409 });
assert.equal((await call(path + '/payments', { token: rohan })).length, 1);
const search = await call(`/policies/search?number=${policy.number}&dob=2000-01-10`, { token: rohan });
assert.equal(search.content[0].principalRemaining, '17500.00');
await call(path + '/payments', { token: rohan, key: randomUUID(), body: payment('17500.00'), status: 201 });
const paid = await call(path, { token: rohan });
assert.equal(paid.totalOutstanding, '0.00');
assert.equal(paid.coverageStatus, 'ACTIVE');
assert.equal((await call('/policies/search?name=Rohan', { token: rohan })).totalElements, 1);
if (process.env.TEST_EXPECT_AI === 'true') {
  const meera = await login('meera.iyer@example.com');
  const rec = await call('/recommendations', { token: meera, status: 201,
    body: { type: 'SAVINGS', preferredTermMonths: 120, goals: 'retirement savings' } });
  assert.equal(rec.outcome, 'SUCCESS');
  const open = new Set((await call('/products', { token: meera })).map(p => p.id));
  assert.ok(rec.items.length >= 1 && rec.items.every(i => open.has(i.productId)), 'AI items must be open catalog products');
  assert.ok(rec.items.every(i => i.rationale.length >= 20 && !/guarantee/i.test(i.rationale)));
  const pick = rec.items[0];
  await call('/policies', { token: meera, status: 201, body: { productId: pick.productId, startDate: date, recommendationItemId: pick.id } });
  assert.equal((await call(`/recommendations/${rec.id}`, { token: meera })).items.find(i => i.id === pick.id).selected, true);
  console.log(`PASS (live AI): ${rec.items.length} Bedrock recommendation(s) from the catalog; registered ${pick.code} from item ${pick.id}; rationale: "${pick.rationale}"`);
}
console.log('PASS: authentication, ownership, 240-installment sample, recommendation selection, concurrent registration, idempotent payments, scoped search and full settlement.');
