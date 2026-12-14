# Blink GPT 2.0 — shared sync prototype

Status: **source-only prototype, not a deployed or authenticated service**. The existing Android app remains unchanged. No personal data, credentials, production database or brokerage access are included.

## One backend, two clients
Use the same durable user-scoped record for the canonical private Sites MCP plugin and Android HTTPS API. The source in core.mjs is a storage-independent domain model. MemoryTestStore is exclusively for tests; do not expose it or deploy it as persistent storage.

### Required feasibility gate
1. In ChatGPT Work with Sites, read the current Sites MCP server guidance and create a private test Site. Let Sites provision its canonical plugin; do not create a second plugin.
2. Verify a persistent transactional database is available. Check whether external Android HTTPS clients are supported, with a documented secure user authentication mechanism. If not, stop and report the limitation; do not publish private data or invent authentication.
3. Derive the internal principal (subject, client, scopes) exclusively from verified server-side authentication. Never accept these fields, user IDs, or confirmation claims from request bodies. Map the same authenticated owner across both clients using a documented account-linking flow. Android should use system-browser OAuth authorization code with PKCE if supported, or an equally secure documented mechanism; store credentials in Android Keystore-backed storage. No embedded shared secrets.
4. Wire authenticated read and write adapters to readRecord/applyRecord. Durable database operations must be atomic under a transaction/row lock or compare-and-swap revision, including receipts and audit metadata. Deny cross-user access, limit request size/rate, support token expiry/revocation, use HTTPS only, and keep private data out of logs. No public data endpoints.
5. MCP writes require explicit approval of a preview in trusted UI or a trusted host confirmation mechanism; if unavailable, leave MCP read-only. Do not mistake a model-supplied confirmation flag for trusted approval. Android import/plan writes likewise require user review. Keep imported report originals private; do not retain unless necessary and approved.

## Proposed contract (not yet exposed)
- GET /api/v1/portfolio -> blink-gpt.sync.v1, revision, holdings, transactions, analyses, plan. User scoped. Paginate before production.
- POST /api/v1/changes -> idempotencyKey, expectedRevision, operation, payload; returns revision and operation. 409 on stale revision or conflicting transaction reference. Retry the exact request with same key only after a network failure. Refresh and review conflicts.
- MCP get_portfolio -> authenticated read; import_transactions, replace_holdings, save_analysis, update_investment_plan -> same mutation path with trusted approval. No trading operations.
- Use decimal strings for amounts and quantities, basis points for allocation. Separate USD and ILS. UNKNOWN is allowed for unresolved imports; never convert or sum silently. Holdings snapshots and transaction ledger are distinct. AI analysis is unverified and cannot mutate holdings.
- Import adapter must map existing Android schema, verify currency and normalize stable per-row references (including occurrence count) before upload. Do not upload raw account numbers. Stage and preview before merging. Preserve original Android backup until verified migration.

## Verify
Run `node sync/roundtrip.test.mjs` from repository root. Tests exercise the exact same domain functions through two simulated clients, replay, stale revisions, duplicate/conflicting rows, tenant isolation, read-only access, analysis isolation, invalid payloads and plan updates. These tests do NOT establish real network, identity, persistent storage, or device connectivity.

Live acceptance: ChatGPT saves synthetic snapshot -> Android retrieves it; Android imports synthetic transaction -> ChatGPT retrieves it; restart backend and app -> both see records; expired/revoked credential and other owner denied; concurrent edits conflict; no sensitive logs; clear synthetic records. Only after these pass migrate real data and begin Compose dashboard. No new paid services or branches.

## Synthetic relay deployment

The owner-private Sites deployment authenticates ChatGPT and the browser approval page. Sites sends a verified, Site-scoped subject over a separate server credential to the Cloudflare Worker. Android never receives that credential. The Worker holds the shared synthetic portfolio in Cloudflare D1 when the relay is enabled. Sites' original prototype D1 remains separate and is not read during relay operation. The Worker accepts only fixed synthetic writes.

The debug APK includes a separate **Blink GPT Sync Test** launcher. The device generates its verifier locally. The browser opens the private approval page with only its SHA-256 challenge. After approval, **Finish linking** exchanges the verifier exactly once for a 15-minute bearer token. **Revoke this test session** invalidates that token. The test client keeps the credential in memory. The debug launcher is excluded from release APKs.

Run `node sync/relay/worker.test.mjs` alongside the original tests. Local tests verify SQLite-backed atomic challenge exchange, session expiry and revocation, subject isolation, both write directions, and database reopen. They do not substitute for an authenticated device run against the live Site and Worker.

## Shared portfolio routes

The real portfolio uses a table distinct from synthetic fixtures. Enable
`BLINK_PORTFOLIO_ENABLED=true` on both the relay and the private Site after
applying the relay migrations. Devices pair through the authenticated Site and
receive separately scoped access and rotating refresh credentials. The
Android app keeps credentials and its offline snapshot encrypted with an
Android Keystore key. The same Site user identifier scopes approvals, reads,
and proposals. The relay accepts reviewed proposals only through an authenticated Site call.

Android migration builds a restricted payload from the reviewed local rows.
It hashes transaction references and discards fields outside the sync contract.
Opening Migration preview reads only the local portfolio. Staging a migration
requires an explicit confirmation that its contents will be sent for private
review. The shared portfolio changes only after approval on the private Site.
The local portfolio and the shared snapshot are displayed independently during migration.
