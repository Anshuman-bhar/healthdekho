// READ-ONLY checks against the main containerized stack (the cloned database). Creates no policies or payments.
import assert from 'node:assert/strict';
const base = process.env.TEST_API_URL, password = process.env.DEMO_PASSWORD;
assert.ok(base && password, 'Set TEST_API_URL and DEMO_PASSWORD');
async function call(path, { token, body, status = 200 } = {}) {
  const r = await fetch(base + path, {
    method: body === undefined ? 'GET' : 'POST',
    headers: { 'Content-Type': 'application/json', ...(token && { Authorization: `Bearer ${token}` }) },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const t = await r.text();
  assert.equal(r.status, status, `${path}: ${r.status} ${t.slice(0, 200)}`);
  return t ? JSON.parse(t) : undefined;
}
await call('/policies', { status: 401 });
await call('/auth/login', { body: { email: 'aarav.sharma@example.com', password: 'wrong-password' }, status: 401 });
const aarav = (await call('/auth/login', { body: { email: 'aarav.sharma@example.com', password } })).token;
assert.equal((await call('/me', { token: aarav })).name, 'Aarav Sharma');
const policies = await call('/policies', { token: aarav });
const sample = policies.find(p => p.number === 'HDP-2026-0001');
assert.ok(sample && sample.totalBasePremium === '300000.00' && sample.maturityDate === '2046-11-19');
assert.equal((await call(`/policies/${sample.number}/installments`, { token: aarav })).length, 240);
assert.ok((await call('/products', { token: aarav })).every(p => p.id !== 201), 'held product is not offered again');
const found = await call(`/policies/search?number=${sample.number}&dob=1990-04-15`, { token: aarav });
assert.equal(found.totalElements, 1);
assert.equal((await call('/policies/search?name=aarav', { token: aarav })).totalElements, policies.length);
await call('/policies/search?dob=1990-04-15', { token: aarav, status: 400 });
const rohan = (await call('/auth/login', { body: { email: 'rohan.verma@example.com', password } })).token;
await call(`/policies/${sample.number}`, { token: rohan, status: 404 });
console.log(`PASS read-only: login 401/200, profile, dashboard (${policies.length} policies for Aarav), 240 installments, catalog exclusion, JPA search by number+DOB and by name, validation 400, tenant isolation 404`);
