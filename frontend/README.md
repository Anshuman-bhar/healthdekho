# HealthDekho member portal

Use Node 22.12+ (or a newer LTS). Run from `frontend/`:

```sh
npm ci
npm run dev
npm test
npm run build
```

Open the local URL printed by Vite. Start the backend on `localhost:8080`; the Vite dev server proxies `/api` there. In production, serve `dist/` with an SPA fallback to `index.html` and reverse-proxy `/api/v1/` to the backend before applying that fallback.

Sign in with a provisioned customer account. The bearer token stays in memory: reloading the page, signing out or an expired session requires signing in again. From Overview, open a policy number to see its installment schedule, record partial or batch payments, and review history. Browse products or request recommendations to preview and register a policy. Policy Search supports exact number, customer name, and exact number with DOB.

`npm test` runs browser-component tests against mocked API responses, without a database or model provider. Financial values, maturity dates, eligibility and recommendations in the actual UI come from the API, not from a local simulation.
