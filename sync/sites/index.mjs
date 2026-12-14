import { applyRecord, readRecord } from "../core.mjs";

const tools = [
  {
    name: "get_sync_test_portfolio",
    description: "Read the owner's synthetic synchronization test portfolio.",
    inputSchema: { type: "object", properties: {}, additionalProperties: false },
  },
  {
    name: "write_sync_test_record",
    description: "Write a fixed synthetic test transaction. Only use when the owner requests a sync test. Takes no financial data.",
    inputSchema: { type: "object", properties: {}, additionalProperties: false },
  },
];

const relayTools = [
  {
    name: "approve_sync_test_device",
    description: "Approve a one-time challenge for the synthetic test relay. Call only when the owner explicitly requests a device sync test.",
    inputSchema: {
      type: "object",
      properties: { challenge: { type: "string", pattern: "^[A-Za-z0-9_-]{43}$" } },
      required: ["challenge"],
      additionalProperties: false,
    },
  },
  {
    name: "revoke_sync_test_devices",
    description: "Revoke all synthetic test devices. Call only when requested by the owner.",
    inputSchema: { type: "object", properties: {}, additionalProperties: false },
  },
];

const portfolioReads = {
  get_portfolio_overview: "Read portfolio revision, source, dates and record counts.",
  get_portfolio_holdings: "Read the latest confirmed holdings snapshot without estimating missing prices.",
  get_portfolio_transactions: "Read up to 100 saved transaction rows, with offset pagination.",
  get_portfolio_performance: "Compare recorded starting and ending holdings valuations by currency. Explains whether account return can be calculated from available data.",
  get_portfolio_concentration: "Read single-security weights and coverage from the latest disclosed holdings values, grouped by currency.",
  get_portfolio_history: "Read dated holdings valuation snapshots by currency. Values exclude unrecorded cash and do not represent investment returns.",
  get_investor_workspace: "Read the saved investor profile, watchlist, calendar, goals and journal.",
  get_portfolio_data_quality: "Check missing currencies, prices, costs and transaction amounts.",
  get_portfolio_cash_activity: "Summarize saved cash activity, reported taxes, dividends and fees by currency and type.",
  get_investment_plan: "Read the current saved monthly investment plan.",
  get_saved_analyses: "Read up to 100 saved unverified analyses, with offset pagination.",
};
const paginationSchema = { offset: { type: "integer", minimum: 0 }, limit: { type: "integer", minimum: 1, maximum: 100 } };
const paginatedTools = new Set(["get_portfolio_transactions", "get_saved_analyses"]);
const liveCheckTool = {
  name: "verify_synthetic_sync",
  description: "Run a live HTTPS sync check against an isolated synthetic workspace. Use only when the owner asks to verify synchronization. It never reads or writes the owner's portfolio.",
  inputSchema: { type: "object", properties: {}, additionalProperties: false },
};

async function verifySyntheticSync(env) {
  const subject = "blink-check:" + crypto.randomUUID();
  const encode = bytes => btoa(String.fromCharCode(...bytes)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
  const verifier = encode(crypto.getRandomValues(new Uint8Array(32)));
  const challenge = encode(new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(verifier))));
  const service = (endpoint, body) => relayCall(env, subject, "/site/v2/" + endpoint, body);
  const device = async (endpoint, body, token, expected = 200) => {
    const response = await fetch(new URL("/device/v2/" + endpoint, env.BLINK_RELAY_ORIGIN), {
      method: body === undefined ? "GET" : "POST",
      headers: { "Content-Type": "application/json", ...(token ? { Authorization: "Bearer " + token } : {}) },
      body: body === undefined ? undefined : JSON.stringify(body),
      redirect: "manual", signal: AbortSignal.timeout(10000),
    });
    if (response.status !== expected) throw new Error("Unexpected synthetic device response");
    return response.json();
  };
  const assert = value => {
    if (!value) throw new Error("Synthetic synchronization did not match the expected record");
  };
  try {
    await device("portfolio", undefined, null, 401);
    await device("exchange", { verifier }, null, 401);
    await service("approve-device", { challenge });
    const lease = await device("exchange", { verifier });
    await device("exchange", { verifier }, null, 401);
    const plan = await service("propose", { expectedRevision: 0, operation: "plan.replace", payload: {
      currency: "USD", monthlyBudget: "1", targets: [{ symbol: "TEST", basisPoints: 10000 }],
    } });
    assert((await device("portfolio", undefined, lease.token)).plan === null);
    assert((await device("proposals", undefined, lease.token)).proposals[0]?.id === plan.id);
    await device("approve-proposal", { id: plan.id }, lease.token);
    assert((await device("portfolio", undefined, lease.token)).plan?.monthlyBudget === "1");
    const transaction = await device("propose", { expectedRevision: 1, operation: "transactions.import", payload: {
      transactions: [{ reference: "synthetic-round-trip", date: "2026-01-01", type: "deposit", amount: "1", currency: "USD" }],
    } }, lease.token);
    await device("approve-proposal", { id: transaction.id }, lease.token);
    const received = await service("portfolio");
    assert(received.revision === 2 && received.transactions[0]?.reference === "synthetic-round-trip");
    // Exercise the same production proposal validator while keeping all writes isolated.
    const holding = { symbol: "TEST", currency: "USD", quantity: null, value: "12.34", cost: null };
    const holdingsPayload = { asOf: "2026-01-01", source: "Synthetic value-only import", holdings: [holding] };
    try {
      await service("propose", { expectedRevision: received.revision, operation: "holdings.replace",
        payload: { ...holdingsPayload, holdings: [{ ...holding, value: null }] } });
      throw new Error("Relay accepted a holding with neither recorded value nor quantity.");
    } catch (cause) {
      if (cause.status !== 400 || cause.message !== "Holding requires a quantity or recorded value") {
        throw Object.assign(new Error("The relay did not return the expected value-only holdings validation error."), { status: 400 });
      }
    }
    const snapshot = await service("propose", { expectedRevision: received.revision, operation: "holdings.replace", payload: holdingsPayload });
    await service("approve-proposal", { id: snapshot.id });
    const imported = await device("portfolio", undefined, lease.token);
    assert(imported.revision === received.revision + 1 && imported.holdings?.holdings[0]?.value === "12.34" &&
      imported.holdings?.holdings[0]?.quantity === null && imported.transactions[0]?.reference === "synthetic-round-trip" &&
      imported.plan?.monthlyBudget === "1");
    const saved = await service("save-additions", {
      expectedRevision: imported.revision, operation: "holdings.merge",
      payload: { ...holdingsPayload, holdings: [{ symbol: "DEMO", currency: "USD", value: "3.21" }] },
    });
    const reconciled = await device("portfolio", undefined, lease.token);
    assert(saved.revision === 4 && reconciled.revision === 4 &&
      reconciled.holdings?.holdings.some(row => row.symbol === "DEMO" && row.value === "3.21") &&
      reconciled.holdings?.holdings.some(row => row.symbol === "TEST" && row.quantity === null && row.value === "12.34") &&
      reconciled.transactions.length === 1 && reconciled.plan?.monthlyBudget === "1");
    try {
      await service("save-additions", { expectedRevision: reconciled.revision, operation: "holdings.merge", payload: {
        ...holdingsPayload, holdings: [{ ...holding, value: "7.77" }],
      } });
      throw new Error("Direct save accepted a conflicting change");
    } catch (cause) {
      if(cause.status !== 409 || cause.message !== "Changing an existing holding requires review")throw cause;
    }
    assert((await service("portfolio")).revision === reconciled.revision);
    const renewed = await device("refresh", { refreshToken: lease.refreshToken });
    await device("portfolio", undefined, lease.token, 401);
    await device("refresh", { refreshToken: lease.refreshToken }, null, 401);
    await device("revoke", {}, renewed.token);
    await device("portfolio", undefined, renewed.token, 401);
    return { verified: true, directions: ["Sites to device", "device to Sites"], finalRevision: reconciled.revision,
      checked: ["unauthorized access", "single-use pairing", "review gating", "value-only holdings", "safe validation errors", "existing records preserved", "direct additions", "conflict review", "token rotation", "revocation"] };
  } finally {
    await service("clear-synthetic-check", {});
  }
}

const directAdditions = {
  name: "save_reviewed_portfolio_additions",
  description: "Directly save exact additions only after the owner explicitly asks to save the reviewed data in this conversation. Supports the first full holdings snapshot, new holdings or previously missing fields in a partial screenshot, new transactions with genuine stable references, and separate AI analyses. Never guess data. Do not call for drafts, ambiguous changes, replacements or conflicts; use propose_portfolio_update for review instead.",
  annotations: { readOnlyHint: false, destructiveHint: false, openWorldHint: false },
  inputSchema: { type: "object", additionalProperties: false, required: ["expectedRevision","operation","payload"], properties: {
    expectedRevision: {type:"integer",minimum:0},
    operation: {enum:["holdings.replace","holdings.merge","transactions.import","analysis.save"]},
    payload: {type:"object",description:"Exact observed data. Holdings: asOf, source, holdings with symbol, currency, quantity/value/cost (decimal string or null); at least quantity or value. Use null for unseen quantities. Transactions: array under transactions with real reference, date, type, currency and only verified amounts or quantities. Analysis: id, asOf, summary, basedOnRevision."},
  }},
};
const portfolioTools = [
  directAdditions,
  ...Object.entries(portfolioReads).map(([name, description]) => ({
    name, description, inputSchema: {
      type: "object", properties: paginatedTools.has(name) ? paginationSchema : {}, additionalProperties: false,
    },
  })),
  {
    name: "compare_etf_holdings",
    description: "Calculate weight overlap from two cited, dated fund holdings disclosures. Use stable security IDs shared across both disclosures. Supply reported weights in basis points without renormalizing missing holdings.",
    inputSchema: {
      type: "object", required: ["left", "right"], additionalProperties: false,
      properties: Object.fromEntries(["left", "right"].map(key => [key, {
        type: "object", required: ["symbol", "asOf", "source", "positions"], additionalProperties: false,
        properties: {
          symbol: { type: "string" }, asOf: { type: "string" }, source: { type: "string" },
          positions: { type: "array", maxItems: 1500, items: {
            type: "object", required: ["securityId", "basisPoints"], additionalProperties: false,
            properties: { securityId: { type: "string" }, basisPoints: { type: "integer", minimum: 0, maximum: 10000 } },
          } },
        },
      }])),
    },
  },
  {
    name: "submit_monthly_investment_plan",
    description: "Send a monthly plan for the owner's approval in Blink GPT. Use this for plan updates. Percentages must add to 100. Approval saves a plan and never executes trades.",
    inputSchema: {
      type: "object", additionalProperties: false, required: ["currency", "monthlyBudget", "targets"],
      properties: {
        currency: { type: "string", enum: ["USD", "ILS"] },
        monthlyBudget: { type: "number", minimum: 0.01, maximum: 1000000000 },
        targets: { type: "array", minItems: 1, maxItems: 100, items: {
          type: "object", additionalProperties: false, required: ["symbol", "percent"],
          properties: { symbol: { type: "string" }, percent: { type: "number", minimum: 0.01, maximum: 100 } },
        } },
        excluded: { type: "array", maxItems: 100, items: { type: "string" } },
      },
    },
  },
  {
    name: "propose_portfolio_update",
    description: "Stage an owner-reviewed update. Returns a private approval page. Read the latest revision before proposing. Only use holdings.replace for a reviewed full portfolio snapshot; use holdings.merge for one position or a partial view. For either include asOf (YYYY-MM-DD), source, and every holding with symbol, currency, quantity and value as decimal strings (null when not visible), and cost as decimal string or null. At least quantity or recorded value is required. Never infer missing quantities or transactions. Full snapshots may include metrics with currency and recorded securitiesValue, dailyChange, dailyChangePercent, sincePurchaseChange, and sincePurchasePercent as decimal strings; omit unobserved fields.",
    inputSchema: {
      type: "object", additionalProperties: false, required: ["expectedRevision", "operation", "payload"],
      properties: {
        expectedRevision: { type: "integer", minimum: 0 },
        operation: { enum: ["holdings.replace", "holdings.merge", "transactions.import", "analysis.save", "plan.replace", "workspace.replace"] },
        payload: { type: "object", description: "A Blink sync operation payload. Use decimal strings and preserve currencies and sources." },
      },
    },
  },
];

portfolioTools.push({
  ...portfolioTools.find(tool => tool.name === "submit_monthly_investment_plan"),
  name: "save_monthly_investment_plan",
  description: "Save a monthly plan directly to Blink GPT without a separate approval. Use only after the owner explicitly asks to save the exact plan. For drafts use submit_monthly_investment_plan. This saves a plan and never executes trades.",
});

function monthlyPlan(args) {
  const invalid = message => { throw Object.assign(new Error(message), { status: 400 }); };
  const cents = value => {
    const exact = value * 100;
    const rounded = Math.round(exact);
    return Number.isSafeInteger(rounded) && Math.abs(exact - rounded) < 0.0001 ? rounded : null;
  };
  if (!["USD", "ILS"].includes(args.currency) || typeof args.monthlyBudget !== "number" ||
      args.monthlyBudget <= 0 || args.monthlyBudget > 1000000000 || cents(args.monthlyBudget) === null) {
    invalid("Enter a positive USD or ILS budget with up to two decimal places.");
  }
  if (!Array.isArray(args.targets) || args.targets.length === 0 || args.targets.length > 100 ||
      (args.excluded !== undefined && (!Array.isArray(args.excluded) || args.excluded.length > 100))) {
    invalid("Provide one or more target allocations.");
  }
  const symbol = value => {
    const normalized = typeof value === "string" ? value.trim().toUpperCase() : "";
    if (!/^[A-Z0-9][A-Z0-9.-]{0,19}$/.test(normalized)) invalid("Enter valid ticker symbols.");
    return normalized;
  };
  const targets = args.targets.map(row => {
    if (!row || typeof row.percent !== "number" || row.percent <= 0 || row.percent > 100 ||
        cents(row.percent) === null) invalid("Use positive percentages with up to two decimal places.");
    return { symbol: symbol(row.symbol), basisPoints: cents(row.percent) };
  });
  if (targets.reduce((sum, target) => sum + target.basisPoints, 0) !== 10000 ||
      new Set(targets.map(target => target.symbol)).size !== targets.length) {
    invalid("Use unique tickers and percentages totaling 100.");
  }
  return { currency: args.currency, monthlyBudget: args.monthlyBudget.toFixed(2), targets,
    excluded: (args.excluded ?? []).map(symbol) };
}

function portfolioEnabled(env) {
  return env.BLINK_PORTFOLIO_ENABLED === "true" && !!env.BLINK_RELAY_ORIGIN && !!env.BLINK_SITE_KEY;
}

function paginated(args) {
  return Object.keys(args).every(key => Object.hasOwn(paginationSchema, key)) &&
    (args.offset === undefined || Number.isSafeInteger(args.offset) && args.offset >= 0) &&
    (args.limit === undefined || Number.isInteger(args.limit) && args.limit >= 1 && args.limit <= 100);
}

function scaledDecimal(value) {
  const negative = value.startsWith("-");
  const [whole, fraction = ""] = (negative ? value.slice(1) : value).split(".");
  const magnitude = BigInt(whole) * 1_000_000_000_000n + BigInt(fraction.padEnd(12, "0"));
  return negative ? -magnitude : magnitude;
}

function decimalString(value) {
  const magnitude = (value < 0n ? -value : value).toString().padStart(13, "0");
  const fraction = magnitude.slice(-12).replace(/0+$/, "");
  return (value < 0n ? "-" : "") + magnitude.slice(0, -12) + (fraction ? "." + fraction : "");
}

function cashActivity(transactions) {
  const groups = new Map();
  let withoutCurrency = 0;
  for (const row of transactions) {
    if (row.currency === "UNKNOWN") {
      withoutCurrency++;
      continue;
    }
    const key = row.currency + ":" + row.type;
    const group = groups.get(key) ?? {
      currency: row.currency, type: row.type, rows: 0, amounts: 0, fees: 0, amount: 0n, fee: 0n,
    };
    group.rows++;
    if (row.amount != null) {
      group.amounts++;
      group.amount += scaledDecimal(row.amount);
    }
    if (row.fee != null) {
      group.fees++;
      group.fee += scaledDecimal(row.fee);
    }
    groups.set(key, group);
  }
  return {
    withoutCurrency,
    groups: [...groups.values()].map(group => ({
      ...group, amount: group.amounts ? decimalString(group.amount) : null,
      fee: group.fees ? decimalString(group.fee) : null,
    })),
  };
}

function concentration(snapshot) {
  const currencies = [];
  const rows = snapshot?.holdings ?? [];
  for (const currency of ["USD", "ILS"]) {
    const known = rows.filter(row => row.currency === currency && row.value != null);
    const total = known.reduce((sum, row) => sum + scaledDecimal(row.value), 0n);
    if (total <= 0n) continue;
    const positions = known.map(row => ({ symbol: row.symbol, value: row.value,
      basisPoints: Number((scaledDecimal(row.value) * 10000n + total / 2n) / total) }))
      .sort((a, b) => b.basisPoints - a.basisPoints || a.symbol.localeCompare(b.symbol));
    currencies.push({ currency, disclosedValue: decimalString(total),
      positions, missingValueCount: rows.filter(row => row.currency === currency && row.value == null).length });
  }
  return { asOf: snapshot?.asOf ?? null, source: snapshot?.source ?? null, currencies,
    unknownCurrencyCount: rows.filter(row => row.currency === "UNKNOWN").length,
    coverage: "Weights use reported securities values in each currency. Cash, positions without values and look-through exposures are excluded." };
}

function holdingsPerformance(history) {
  const valuations = [];
  for (const currency of ["USD", "ILS"]) {
    const dated = history.filter(snapshot => snapshot.missing === 0 && snapshot.totals[currency] != null);
    if (dated.length < 2) continue;
    const first = dated[0];
    const last = dated.at(-1);
    valuations.push({ currency, firstDate: first.asOf, lastDate: last.asOf,
      firstValue: first.totals[currency], lastValue: last.totals[currency],
      difference: decimalString(scaledDecimal(last.totals[currency]) - scaledDecimal(first.totals[currency])) });
  }
  return { valuations, investmentReturn: null,
    coverage: "Holdings snapshots alone cannot establish account return. They can omit cash and reflect contributions, withdrawals and position changes." };
}

function fundDisclosure(input) {
  if (!input || typeof input !== "object" || !/^[A-Z0-9][A-Z0-9.-]{0,19}$/.test(input.symbol ?? "") ||
      typeof input.source !== "string" || !input.source.trim() || input.source.length > 1000 ||
      !/^\d{4}-\d{2}-\d{2}$/.test(input.asOf ?? "") || !Number.isFinite(Date.parse(input.asOf)) ||
      new Date(input.asOf).toISOString().slice(0, 10) !== input.asOf ||
      !Array.isArray(input.positions) || input.positions.length === 0 || input.positions.length > 1500) return null;
  const weights = new Map();
  let coverage = 0;
  for (const row of input.positions) {
    if (!row || typeof row.securityId !== "string" || !/^[A-Z0-9][A-Z0-9._:-]{0,39}$/.test(row.securityId) ||
        !Number.isInteger(row.basisPoints) || row.basisPoints < 0 || row.basisPoints > 10000 ||
        weights.has(row.securityId)) return null;
    weights.set(row.securityId, row.basisPoints);
    coverage += row.basisPoints;
  }
  if (coverage > 10000) return null;
  return { symbol: input.symbol, asOf: input.asOf, source: input.source, weights, coverage };
}

function compareFunds(args) {
  const left = fundDisclosure(args.left);
  const right = fundDisclosure(args.right);
  if (!left || !right) throw Object.assign(new Error("Invalid or duplicate fund weights. Provide dated, cited disclosures with unique IDs and weights totaling at most 10000 basis points."), { status: 400 });
  const shared = [];
  let overlap = 0;
  for (const [securityId, weight] of left.weights) {
    const basisPoints = Math.min(weight, right.weights.get(securityId) ?? 0);
    if (basisPoints > 0) {
      overlap += basisPoints;
      shared.push({ securityId, basisPoints });
    }
  }
  shared.sort((a, b) => b.basisPoints - a.basisPoints || a.securityId.localeCompare(b.securityId));
  const describe = ({ symbol, asOf, source, coverage }) => ({ symbol, asOf, source, coverageBasisPoints: coverage });
  return { left: describe(left), right: describe(right), disclosedOverlapBasisPoints: overlap,
    sharedCount: shared.length, largestSharedPositions: shared.slice(0, 50),
    completeCoverage: left.coverage === 10000 && right.coverage === 10000,
    sameDisclosureDate: left.asOf === right.asOf };
}

function portfolioOutput(name, state, args) {
  const { revision, holdings, transactions, analyses, plan } = state;
  if (name === "get_portfolio_holdings") return { revision, holdings, recordedMetrics: state.holdingsMetrics ?? null };
  if (name === "get_investor_workspace") return { revision, workspace: state.workspace ?? null };
  if (name === "get_portfolio_concentration") return { revision, ...concentration(holdings) };
  if (name === "get_portfolio_performance") return { revision, ...holdingsPerformance(state.holdingsHistory ?? []) };
  if (name === "get_portfolio_history") return { revision, snapshots: state.holdingsHistory ?? [] };
  if (name === "get_portfolio_data_quality") {
    const positions = holdings?.holdings ?? [];
    return { revision, missingSnapshot: holdings === null,
      partialSnapshot: holdings?.partial === true, mixedRecordedValuationDates: holdings?.mixedValuations === true,
      holdingsWithoutCurrency: positions.filter(row => row.currency === "UNKNOWN").length,
      holdingsWithoutValue: positions.filter(row => row.value == null).length,
      holdingsWithoutCost: positions.filter(row => row.cost == null).length,
      holdingsWithoutQuantity: positions.filter(row => row.quantity == null).length,
      transactionsWithoutAmount: transactions.filter(row => row.amount == null).length,
      transactionsWithoutCurrency: transactions.filter(row => row.currency === "UNKNOWN").length };
  }
  if (name === "get_portfolio_cash_activity") return { revision, ...cashActivity(transactions) };
  if (name === "get_investment_plan") return { revision, plan };
  if (paginatedTools.has(name)) {
    const items = name === "get_saved_analyses" ? analyses : transactions;
    const { offset = 0, limit = 25 } = args;
    return { revision, offset, count: items.length, items: items.slice(offset, offset + limit) };
  }
  return { revision, holdings: holdings?.holdings.length ?? 0, snapshotDate: holdings?.asOf ?? null,
    snapshotSource: holdings?.source ?? null, transactions: transactions.length, analyses: analyses.length,
    hasInvestmentPlan: plan !== null };
}

async function relayCall(env, subject, path, body) {
  const endpoint = new URL(path, env.BLINK_RELAY_ORIGIN);
  let response;
  try {
    response = await fetch(endpoint, {
    method: body === undefined ? "GET" : "POST",
    headers: {
      "X-Blink-Site-Key": env.BLINK_SITE_KEY,
      "X-Blink-Site-Subject": subject,
      "Content-Type": "application/json",
    },
    body: body === undefined ? undefined : JSON.stringify(body),
    redirect: "manual",
    signal: AbortSignal.timeout(15000),
    });
  } catch (error) {
    console.error("Blink relay connection failed", error.name, error.message);
    throw error;
  }
  if (!response.ok) {
    console.error("Blink relay returned HTTP", response.status);
    // Only expose fixed validation/conflict messages; never forward arbitrary upstream content.
    const safeMessages = new Set(["Unknown or invalid fields", "Expected decimal string", "Invalid text", "Unsupported currency", "Invalid symbol", "Invalid date", "Invalid list", "Duplicate position", "Holding requires a quantity or recorded value", "Partial holdings import is empty", "Invalid revision or payload", "Existing holdings require review before replacement", "Changing an existing holding requires review", "Conflicting holding currency requires review", "No recorded portfolio measurements", "Snapshot is older than the saved holdings", "Trade needs symbol and quantity", "Invalid transaction type", "Conflicting transaction reference", "Portfolio changed. Refresh the proposal.", "Revision conflict; refresh and review", "Too many pending proposals", "Unsupported portfolio operation"]);
    let detail = "";
    try { const body = await response.json(); if (safeMessages.has(body?.error)) detail = body.error; } catch {}
    throw Object.assign(new Error(detail || "Relay request rejected (HTTP " + response.status + ")"), { status: response.status });
  }
  return response.json();
}

const headers = { "Cache-Control": "no-store", "X-Content-Type-Options": "nosniff" };

function json(value, status = 200) {
  return Response.json(value, { status, headers });
}

async function read(db, subject) {
  const row = await db.prepare(
    "SELECT record FROM synthetic_portfolios WHERE subject = ?",
  ).bind(subject).first();
  return row ? JSON.parse(row.record) : null;
}

async function writeFixture(db, principal) {
  const current = await read(db, principal.subject);
  const reference = "synthetic-" + principal.client;
  if (current?.state.transactions.some(row => row.reference === reference)) {
    return readRecord(current, principal);
  }

  const revision = current?.state.revision ?? 0;
  const { record } = applyRecord(current, principal, {
    idempotencyKey: reference + "-fixture-v1",
    expectedRevision: revision,
    operation: "transactions.import",
    payload: { transactions: [{
      reference, type: "deposit", date: "2026-01-01", amount: "1", currency: "USD",
    }] },
  }, new Date().toISOString());

  const result = await db.prepare(
    "INSERT INTO synthetic_portfolios(subject, revision, record) VALUES (?, ?, ?) " +
    "ON CONFLICT(subject) DO UPDATE SET revision = excluded.revision, record = excluded.record " +
    "WHERE synthetic_portfolios.revision = ?",
  ).bind(principal.subject, record.state.revision, JSON.stringify(record), revision).run();

  if (result.meta.changes !== 1) {
    throw Object.assign(new Error("Revision conflict. Retry the synthetic check."), { status: 409 });
  }

  return readRecord(record, principal);
}

async function rpc(request, env, subject) {
  const db = env.DB;
  const useRelay = !!env.BLINK_RELAY_ORIGIN && !!env.BLINK_SITE_KEY;
  const availableTools = portfolioEnabled(env) ? (env.BLINK_LIVE_CHECK_ENABLED === "true" ? [...portfolioTools, liveCheckTool] : portfolioTools)
    : useRelay ? [...tools, ...relayTools] : tools;
  const length = Number(request.headers.get("Content-Length"));
  if (length > 196608) return json({ error: "Request too large" }, 413);
  let input;
  try {
    const decoder = new TextDecoder("utf-8", { fatal: true });
    const reader = request.body.getReader();
    let size = 0;
    let raw = "";
    for (;;) {
      const { done, value } = await reader.read();
      if (done) break;
      size += value.length;
      if (size > 196608) {
        await reader.cancel();
        return json({ error: "Request too large" }, 413);
      }
      raw += decoder.decode(value, { stream: true });
    }
    input = JSON.parse(raw + decoder.decode());
  } catch {
    return json({ jsonrpc: "2.0", id: null, error: { code: -32700, message: "Invalid JSON" } });
  }
  const id = input?.id ?? null;
  const reply = result => json({ jsonrpc: "2.0", id, result });
  const error = (code, message) => json({ jsonrpc: "2.0", id, error: { code, message } });
  if (input?.jsonrpc !== "2.0" || typeof input.method !== "string") return error(-32600, "Invalid request");
  if (input.method === "server/discover") {
    return reply({ supportedVersions: ["2026-07-28"], capabilities: { tools: {} } });
  }
  if (input.method === "tools/list") return reply({ tools: availableTools });
  if (input.method !== "tools/call") return error(-32601, "Method not found");
  const name = input.params?.name;
  const args = input.params?.arguments ?? {};
  const pairing = name === "approve_sync_test_device";
  const proposal = name === "propose_portfolio_update";
  const add = name === directAdditions.name;
  const planSave = name === "save_monthly_investment_plan";
  const planSubmission = planSave || name === "submit_monthly_investment_plan";
  const fundComparison = name === "compare_etf_holdings";
  const validArgs = args && typeof args === "object" && !Array.isArray(args) &&
    ((proposal || add) ? Object.keys(args).length === 3 && Number.isSafeInteger(args.expectedRevision) &&
      args.expectedRevision >= 0 && typeof args.operation === "string" &&
      args.payload && typeof args.payload === "object" && !Array.isArray(args.payload)
    : planSubmission ? Object.keys(args).every(key => ["currency", "monthlyBudget", "targets", "excluded"].includes(key))
    : fundComparison ? Object.keys(args).length === 2 && Object.hasOwn(args, "left") && Object.hasOwn(args, "right")
    : paginatedTools.has(name) ? paginated(args)
    : pairing ? Object.keys(args).length === 1 && typeof args.challenge === "string" &&
      /^[A-Za-z0-9_-]{43}$/.test(args.challenge) : Object.keys(args).length === 0);
  if (!availableTools.some(tool => tool.name === name) || !validArgs) {
    return error(-32602, "Unknown tool or unexpected arguments");
  }
  if (!subject) return error(-32001, "ChatGPT identity required");
  const principal = { subject, client: "chatgpt", scopes: ["portfolio:read", "portfolio:write"] };
  try {
    let state;
    if (name === liveCheckTool.name) {
      state = await verifySyntheticSync(env);
    } else if (portfolioEnabled(env) && fundComparison) {
      state = compareFunds(args);
    } else if (portfolioEnabled(env) && add) {
      state = { saved: true, ...await relayCall(env, subject, "/site/v2/save-additions", args) };
    } else if (portfolioEnabled(env) && (proposal || planSubmission)) {
      let update = args;
      if (planSubmission) {
        const payload = monthlyPlan(args);
        const snapshot = await relayCall(env, subject, "/site/v2/portfolio");
        update = { operation: "plan.replace", expectedRevision: snapshot.revision, payload };
      }
      state = await relayCall(env, subject, "/site/v2/propose", update);
      if (planSave) {
        const result = await relayCall(env, subject, "/site/v2/approve-proposal", { id: state.id });
        state = { saved: true, ...result, plan: update.payload };
      } else {
        state.reviewUrl = new URL("/review?id=" + state.id, request.url).href;
      }
    } else if (portfolioEnabled(env) && Object.hasOwn(portfolioReads, name)) {
      state = portfolioOutput(name, await relayCall(env, subject, "/site/v2/portfolio"), args);
    } else if (useRelay) {
      const routes = {
        approve_sync_test_device: ["/site/approve", args],
        revoke_sync_test_devices: ["/site/revoke", {}],
        get_sync_test_portfolio: ["/site/portfolio"],
        write_sync_test_record: ["/site/fixture", {}],
      };
      state = await relayCall(env, subject, ...routes[name]);
    } else {
      state = name === "get_sync_test_portfolio"
        ? readRecord(await read(db, subject), principal)
        : await writeFixture(db, principal);
    }
    return reply({ content: [{ type: "text", text: JSON.stringify(state) }] });
  } catch (cause) {
    return reply({ isError: true, content: [{ type: "text", text: errorMessage(cause) }] });
  }
}

function errorMessage(cause) {
  return [400, 409, 429].includes(cause.status) ? cause.message : "Synchronization unavailable";
}

async function pairingKey(secret) {
  return crypto.subtle.importKey("raw", new TextEncoder().encode(secret),
    { name: "HMAC", hash: "SHA-256" }, false, ["sign", "verify"]);
}

function pairingMessage(subject, challenge, expires) {
  return new TextEncoder().encode(JSON.stringify(["blink-pair-v1", subject, challenge, expires]));
}

async function pairingProof(secret, subject, challenge, expires) {
  const bytes = await crypto.subtle.sign("HMAC", await pairingKey(secret),
    pairingMessage(subject, challenge, expires));
  return Array.from(new Uint8Array(bytes), byte => byte.toString(16).padStart(2, "0")).join("");
}

async function validatePairingProof(request, secret, subject, challenge) {
  if (request.headers.get("Content-Type")?.split(";")[0] !== "application/x-www-form-urlencoded") return false;
  const reader = request.body?.getReader();
  if (!reader) return false;
  const decoder = new TextDecoder();
  let size = 0;
  let body = "";
  for (;;) {
    const { value, done } = await reader.read();
    if (done) break;
    size += value.length;
    if (size > 256) {
      await reader.cancel();
      return false;
    }
    body += decoder.decode(value, { stream: true });
  }
  const fields = new URLSearchParams(body + decoder.decode());
  const expires = fields.get("expires");
  const proof = fields.get("proof");
  const now = Math.floor(Date.now() / 1000);
  if (!expires || !/^\d{10}$/.test(expires) || Number(expires) <= now ||
      Number(expires) > now + 600 || !proof || !/^[a-f0-9]{64}$/.test(proof)) return false;
  const signature = Uint8Array.from(proof.match(/../g), byte => Number.parseInt(byte, 16));
  return crypto.subtle.verify("HMAC", await pairingKey(secret), signature,
    pairingMessage(subject, challenge, expires));
}

function pairingPage(challenge, expires, proof, production = false, conflict = false) {
  const accepted = challenge === null && !conflict;
  const target = production ? "/link" : "/pair-test";
  const title = conflict ? "This approval link has already been used"
    : production ? "Link this Blink GPT device?" : "Approve this synthetic device test?";
  const detail = conflict
    ? "Return to Blink GPT and select Start a new link to generate a fresh approval."
    : accepted
      ? production ? "Return to Blink GPT and select Finish linking." : "Return to Blink GPT to finish the test."
      : production ? "Only approve a link you started from your Blink GPT device." : "Only approve a test you started from your Blink GPT device.";
  return new Response(`<!doctype html><html lang="en"><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Blink GPT device approval</title>
<main><h1>${accepted ? (production ? "Device linked" : "Device test approved") : title}</h1>
<p>${detail}</p>
${accepted || conflict ? "" : `<form method="post" action="${target}?challenge=${challenge}"><input type="hidden" name="expires" value="${expires}"><input type="hidden" name="proof" value="${proof}"><button type="submit">${production ? "Link device" : "Approve synthetic test"}</button></form>`}
</main></html>`, { status: conflict ? 409 : 200, headers: { ...headers, "Content-Type": "text/html; charset=utf-8",
    "Referrer-Policy": "no-referrer",
    "Content-Security-Policy": "default-src 'none'; frame-ancestors 'none'; form-action 'self'" } });
}

function reviewPage(id, proposal, expires, proof) {
  const escape = value => value.replace(/[&<>]/g, character => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;" })[character]);
  const details = proposal ? escape(JSON.stringify(proposal.request.payload, null, 2)) : "";
  const title = !proposal || proposal.applied ? "Portfolio update approved" : "Review portfolio update";
  return new Response(`<!doctype html><html lang="en"><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>Blink GPT Review</title>
<main><h1>${title}</h1>
${proposal && !proposal.applied ? `<p>${escape(proposal.request.operation)} · Revision ${proposal.request.expectedRevision}</p>
<pre>${details}</pre><form method="post" action="/review?id=${id}">
<input type="hidden" name="expires" value="${expires}"><input type="hidden" name="proof" value="${proof}">
<button type="submit">Approve this update</button></form>` : ""}
</main></html>`, { headers: { ...headers, "Content-Type": "text/html; charset=utf-8",
    "Referrer-Policy": "no-referrer",
    "Content-Security-Policy": "default-src 'none'; frame-ancestors 'none'; form-action 'self'" } });
}

function page(state, production = false) {
  const chatgpt = state.transactions.some(row => row.reference === "synthetic-chatgpt");
  return new Response(`<!doctype html>
<html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Blink GPT 2.0</title>
<style>
:root{color-scheme:dark;font-family:system-ui,sans-serif;background:#101719;color:#e1ede9}
main{max-width:38rem;margin:10vh auto;padding:1.5rem}
h1{font-size:clamp(2.4rem,9vw,4rem);letter-spacing:-.06em;margin:0}
section{background:#182527;border:1px solid #33494a;border-radius:1.25rem;padding:1.5rem;margin-top:2rem}
p{line-height:1.55}
</style>
<main><h1>Blink GPT 2.0</h1>
<p>${production ? "Your private portfolio workspace" : "Private synchronization test using synthetic data."}</p>
<section><strong>Portfolio revision ${state.revision}</strong>
<p>${production ? `${state.holdings?.holdings.length ?? 0} holdings · ${state.transactions.length} transactions · ${state.analyses.length} saved analyses` : `${state.transactions.length} synthetic transactions. ChatGPT fixture ${chatgpt ? "received" : "pending"}.`}</p>
</section></main></html>`, {
    headers: { ...headers, "Content-Type": "text/html; charset=utf-8",
      "Content-Security-Policy": "default-src 'none'; style-src 'unsafe-inline'; frame-ancestors 'none'; form-action 'none'" },
  });
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const subject = request.headers.get("oai-authenticated-user-id");
    if (url.pathname === "/mcp" && request.method === "POST") {
      return rpc(request, env, subject);
    }
    if (!subject) return json({ error: "ChatGPT identity required" }, 401);
    const principal = { subject, client: "chatgpt", scopes: ["portfolio:read"] };
    try {
      const production = url.pathname === "/link" && portfolioEnabled(env);
      if (production || url.pathname === "/pair-test" && env.BLINK_RELAY_ORIGIN && env.BLINK_SITE_KEY) {
        const challenge = url.searchParams.get("challenge");
        if (!challenge || !/^[A-Za-z0-9_-]{43}$/.test(challenge)) return json({ error: "Invalid challenge" }, 400);
        if (request.method === "GET") {
          const expires = String(Math.floor(Date.now() / 1000) + 600);
          const proof = await pairingProof(env.BLINK_SITE_KEY, subject, production ? "link:" + challenge : challenge, expires);
          return pairingPage(challenge, expires, proof, production);
        }
        if (request.method === "POST") {
          if (!await validatePairingProof(request, env.BLINK_SITE_KEY, subject, production ? "link:" + challenge : challenge)) {
            return json({ error: "Approval expired or invalid. Reopen the approval link." }, 403);
          }
          try {
            await relayCall(env, subject, production ? "/site/v2/approve-device" : "/site/approve", { challenge });
          } catch (cause) {
            if (cause.status === 409) return pairingPage(null, null, null, production, true);
            throw cause;
          }
          return pairingPage(null, null, null, production);
        }
      }
      if (url.pathname === "/review" && portfolioEnabled(env)) {
        const id = url.searchParams.get("id");
        if (!id || !/^[0-9a-f-]{36}$/.test(id)) return json({ error: "Invalid proposal" }, 400);
        const action = "review:" + id;
        if (request.method === "GET") {
          const proposal = await relayCall(env, subject, "/site/v2/proposal", { id });
          const expires = String(Math.floor(Date.now() / 1000) + 600);
          const proof = await pairingProof(env.BLINK_SITE_KEY, subject, action, expires);
          return reviewPage(id, proposal, expires, proof);
        }
        if (request.method === "POST") {
          if (!await validatePairingProof(request, env.BLINK_SITE_KEY, subject, action)) {
            return json({ error: "Approval expired or invalid. Reopen the review page." }, 403);
          }
          await relayCall(env, subject, "/site/v2/approve-proposal", { id });
          return reviewPage(id);
        }
      }
      if (request.method === "GET" && url.pathname === "/" && portfolioEnabled(env)) {
        return page(await relayCall(env, subject, "/site/v2/portfolio"), true);
      }
      if (request.method === "GET" && ["/", "/api/v1/portfolio"].includes(url.pathname)) {
        const state = env.BLINK_RELAY_ORIGIN && env.BLINK_SITE_KEY
          ? await relayCall(env, subject, "/site/portfolio")
          : readRecord(await read(env.DB, subject), principal);
        return url.pathname === "/" ? page(state) : json(state);
      }
      return json({ error: "Not found" }, 404);
    } catch (cause) {
      return json({ error: errorMessage(cause) }, 503);
    }
  },
};

export { read, writeFixture };
