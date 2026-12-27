# Blink GPT

Native Android portfolio companion. Local-first, read-only. No brokerage login or trading.

Build with Java 17, Android SDK 35 and Gradle 8.9: `gradle :app:assembleDebug`. GitHub Actions builds a downloadable debug APK.

## Market prices
Optional personal-use, unofficial Yahoo Finance regular-session quotes. Only ticker symbols are requested. Prices may be delayed, cached or unavailable; no guarantee of uptime or real-time data. Check the provider's terms before use or redistribution. Imported transaction history is not assumed to be complete; valuations derived from net trades are provisional.

## 0.4 portfolio toolkit
Local daily USD securities snapshots, allocation and exclusions, editable monthly plan and allocation-gap illustration, future-value calculator, historical quote research, ChatGPT prompts, encrypted portable backups, optional device credential at launch, PDF sharing for assisted extraction, and calendar reminder handoff. Yahoo query1/query2 are two endpoints of the same provider, not independent sources. Historical charts are raw closing prices; no fabricated fundamentals. No automated trading, paid API, or server.

Includes indicative USD/ILS conversion, imported cash-flow summaries, and price alerts checked during quote refresh while the app is active. Alerts are not a continuous background feed. No broker conversion rates or missing dividends are estimated.

## 0.5
Optional Android WorkManager background price checks (30-minute minimum configured interval; OS scheduling may delay). Finnhub token is optional US quote fallback, never exported; Yahoo works without a token. Local PDF text extraction for text PDFs with review/copy; scanned documents still require assisted extraction. XIRR and TWR use a separate, user-verified complete USD account valuation ledger; XIRR currently rejects withdrawals/multiple-sign patterns. Neither return is inferred from incomplete trade history.

Android home-screen widget with private-by-default shortcut and optional holding/transaction counts. News link opens the provider website; no in-app news feed is claimed.

## 0.6
On-device Hebrew + English Tesseract OCR for images and scanned PDFs, with an explicit one-time language-model download and review before use. Limited to 20 pages/images per job; no automated transaction inference. Hebrew navigation and main controls with RTL layout; technical dialogs remain English. Rounded native buttons, corporate action event hints and GitHub release version check. APK updates require matching signing certificates; debug artifacts may not update one another. Never uninstall before backing up. Full Material 3, automatic corporate-action accounting, verified on-device OCR and full translation are not complete.

### Persistent signed releases
The signed release workflow runs on version tags. A repository owner must configure BLINK_RELEASE_KEYSTORE_B64, BLINK_RELEASE_KEYSTORE_PASSWORD, BLINK_RELEASE_KEY_ALIAS, and BLINK_RELEASE_KEY_PASSWORD as private Actions secrets once, using a private signing keystore. Keep the keystore and passwords backed up securely. No public debug key or shared test key is used for releases. Existing debug APKs signed differently cannot be updated in place; export an encrypted backup before migrating. Do not delete the existing app until the backup is verified. The release workflow refuses to publish without signing secrets. No secrets have been configured by this commit.

## 0.7
Material 3 theme and buttons, more Hebrew dialog controls, optional Finnhub company profile/metrics/headlines (token and provider entitlement required), verified split adjustment ledger for derived positions, and in-app APK download with package/version/signer verification and Android installer confirmation. Signed releases require private owner-controlled signing credentials. The app does not bypass Android update signature checks. Translations are still partial, fund data depends on providers, and split adjustments require broker verification. Device tests are required before production use.

### Verification
An Android emulator workflow launches the application, exercises all six sections, saves and reloads synthetic holdings, and switches the primary interface to Hebrew. It does not use personal account data. Device OCR, provider network availability, notifications under real battery restrictions, and a signed in-place upgrade still require separate end-to-end tests.

## 0.8 ChatGPT workspace
Dedicated AI tab, editable investment profile, task templates, reviewable versioned JSON packets, optional transactions/history/previous analyses/journal, share sheet file or clipboard export, saved request identifiers, strict analysis-only JSON import and journal. Incoming analyses never mutate brokerage records. No ChatGPT credentials or direct conversation access. External app file-share support depends on the Android ChatGPT version; copy/paste or manually attach the JSON as needed. Workspace included in encrypted backup.

### Advanced toolkit
Transparent ticker-level concentration and data quality, source-dated manually verified ETF look-through / overlap and covered fee estimates, watchlist, independent paper positions, savings goals, Monte Carlo illustration, common-date three-month price-return comparison, annual imported tax/dividend/fee summaries and diagnostics. These are not official tax calculations, complete ETF coverage, executable trades, or full historical strategy backtests. Fund research, goals and watchlist can be included in the AI context.

Report folder scanning uses Android's Storage Access Framework to identify Blink CSV headers in a user-selected accessible folder (up to 100 matches, non-recursive), followed by normal review. Android may restrict the Downloads root; select an accessible subfolder. No Gmail OAuth or inbox access. AI requests can also be saved as JSON for manual attachment. Financial calendar uses manually verified events, and the screener filters cached tracked USD quotes; ChatGPT research templates support broader research. The emulator smoke test includes both new tabs.

## 0.9 navigation and visual redesign
Five persistent primary destinations (Home, ChatGPT, Research, Plan, More), a quote-aware portfolio hero with honest partial/estimated labels, recorded history sparkline, compact holdings and recent activity, searchable transaction history, explicit ChatGPT task groups and categorized advanced tool screens. All existing data stores remain unchanged; advanced controls remain reachable. Responsive content width is capped at 720dp for larger displays; Hebrew primary navigation supported. Smoke tests cover the new destinations. No mock prices are shown in production.

The import page highlights the recommended Blink CSV workflow and groups alternate formats. Holdings are separated from transaction history. Automated emulator screenshots use synthetic demonstration values and are collected as a GitHub Actions artifact; they are not actual brokerage data or generated mockups.

## 2.1 Cloud-first Android dashboard
When linked, Home, Portfolio, Insights, Plan and Activity display the cached shared records, not a second local portfolio. Missing snapshot values remain unknown; trade-derived quantities are provisional. Currency-specific allocation and recorded history ranges use saved values only. Settings groups connection, privacy and maintenance. Legacy offline tools and encrypted backups remain accessible separately. Linked imports are staged locally and routed to migration review before cloud submission. No backend changes or automatic trading.

Optional market estimates use the synced position symbols and matching quote currencies only. They remain separate from recorded values; timestamps and incomplete coverage are visible. The app does not silently alter the cloud snapshot or calculate returns from these estimates.

## 2.1.2 simplified shared dashboard
The main card chooses one valuation basis (complete matching market quotes when possible, otherwise a recorded or explicitly partial valuation). Latest reported cash is shown and combined only with market estimates or a same-date recorded holdings snapshot. Net deposits and credits are separate. Change after deposits and credits is suppressed unless currency-specific cash flows reconcile and all displayed positions have matching quotes; it is not a time-weighted or money-weighted return. Holdings and allocation use the same valuation basis. Empty analysis cards are removed from Home; transaction history and plan are in Portfolio. Legacy tools and local export remain in advanced settings. No actual portfolio data is included in tests.

## 2.2.0 Portfolio review
Linked Home now includes recent activity and a shortcut to data quality. Tap a holding to inspect its displayed valuation basis, quantity and cost provenance, same-currency weight, quote timestamp and fetch status; open transaction history already filtered by holding. Data quality shows the saved revision, valuation coverage, matching/cached quotes and refresh failures without inferring missing prices. The transaction page supports month, currency, type and multi-term search, paginated results and signed saved-amount totals by currency (not balances or returns); filters work in both local and linked mode. The linked plan compares current same-currency securities weights against saved allocation targets, excluding explicitly excluded holdings and withholding the comparison when valuations are incomplete, derived, or otherwise unsuitable. No orders, additional data providers, sync protocol changes, account relinking, or portfolio writes are involved. New controls include Hebrew labels.

## 2.3.0 Resilient updates and recorded history
The in-app updater uses a dedicated transfer worker, progress and pause controls, bounded automatic retries, and resumable HTTP range requests for assets with a published SHA-256 digest. It verifies the published size/checksum, exact release version, newer version code, application ID and installed signing certificate before invoking Android's normal confirmation screen. An interrupted download can resume after checking the same update again if the device cache has not been cleared. If GitHub omits the digest, downloads restart rather than resuming; package identity/signature checks still apply. No security settings are bypassed, and the Android installer remains responsible for final installation and any device-specific installation errors. The signed release now verifies in-place upgrade on Android 15 (API 35), retaining Android 11 (API 30) instrumentation.

The linked portfolio gains a full recorded-history view with 1W/1M/3M/1Y/all ranges, date-proportional charts, same-currency snapshot differences and paginated recorded balances. Only complete valid snapshots are displayed; cash and investment returns are not inferred. Linked foreground refresh now also checks explicitly configured local price alerts. Quote batches prioritize least recently attempted symbols so larger tracked lists can rotate instead of repeatedly omitting the tail. Existing sync state, preferences, server contracts and signing identity are unchanged.
