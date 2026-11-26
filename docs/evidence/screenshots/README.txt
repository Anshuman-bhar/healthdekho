HealthDekho evidence screenshots (EV-01 .. EV-15b)

These are RAW, UNANNOTATED browser captures (Chromium via Playwright, 1440x900 viewport,
deviceScaleFactor 2, full-page PNG) of the real running application: Spring Boot jar plus
React/Vite dev server, against a disposable PostgreSQL demo database (healthdekho_e2e,
demo profile seed data).

- EV-01 .. EV-05b: backend with the demo seed, signed in as the demo users listed in manifest.json.
- EV-06: backend started WITHOUT AWS_REGION / BEDROCK_MODEL_ID (provider unavailable).
- EV-15a / EV-15b: backend with LIVE Amazon Bedrock (apac.amazon.nova-lite-v1:0, ap-south-1).
  The recommendation reason text was written by the model.

The user MUST annotate these images (callouts, highlights, captions) before using them in
any report or submission. Nothing has been edited, cropped or composed.

Notes:
- EV-01 and EV-02 are the same page (Aarav's Overview), as are EV-04a and EV-04b (the policy
  billing page after the payment); the full-page capture contains both areas.
- Policy numbers generated during capture are random per run.

Regenerate: see tests/e2e/capture.mjs (node capture.mjs a, then node capture.mjs b).
manifest.json lists each file, UI route, user and capture timestamp (+05:30).
