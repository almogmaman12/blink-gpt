import assert from "node:assert/strict";
import { createHash, randomBytes } from "node:crypto";
import { mkdtempSync, readdirSync, readFileSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { DatabaseSync } from "node:sqlite";
import site from "../sites/index.mjs";
import relay from "./worker.mjs";

const directory = mkdtempSync(join(tmpdir(), "blink-integration-"));
const filename = join(directory, "sync.sqlite");
let db = new DatabaseSync(filename);
const env = {
  BLINK_SITE_KEY: randomBytes(32).toString("base64url"),
  BLINK_RELAY_ORIGIN: "https://relay.example",
  BLINK_PORTFOLIO_ENABLED: "true",
  BLINK_LIVE_CHECK_ENABLED: "true",
  DB: { batch: async statements => Promise.all(statements.map(statement => statement.run())), prepare(sql) {
    return { bind(...args) {
      return {
        first: async () => db.prepare(sql).get(...args),
        all: async () => ({ results: db.prepare(sql).all(...args) }),
        run: async () => ({ meta: db.prepare(sql).run(...args) }),
      };
    } };
  } },
};
const originalFetch = globalThis.fetch;
globalThis.fetch = (url, options) => relay.fetch(new Request(url, options), env);
const origin = "https://blink.example";

async function siteCall(path, subject, options = {}) {
  const headers = new Headers(options.headers);
  if (subject) headers.set("oai-authenticated-user-id", subject);
  return site.fetch(new Request(origin + path, { ...options, headers }), env);
}
async function tool(name, args = {}, subject = "owner") {
  const response = await siteCall("/mcp", subject, {
    method: "POST", body: JSON.stringify({
      id: 1, jsonrpc: "2.0", method: "tools/call", params: { name, arguments: args },
    }),
  });
  const result = await response.json();
  if (result.error || result.result.isError) return result;
  return JSON.parse(result.result.content[0].text);
}
async function device(path, body, token) {
  const response = await relay.fetch(new Request("https://relay.example/device/v2" + path, {
    method: body === undefined ? "GET" : "POST",
    headers: { "Content-Type": "application/json", ...(token ? { Authorization: "Bearer " + token } : {}) },
    body: body === undefined ? undefined : JSON.stringify(body),
  }), env);
  return { status: response.status, body: await response.json() };
}
async function approval(path, subject) {
  const response = await siteCall(path, subject);
  assert.equal(response.status, 200);
  const markup = await response.text();
  return new URLSearchParams({
    expires: markup.match(/name="expires" value="([^"]+)"/)[1],
    proof: markup.match(/name="proof" value="([^"]+)"/)[1],
  });
}

try {
  const migrations = new URL("./drizzle/", import.meta.url);
  for (const migration of readdirSync(migrations).sort()) {
    db.exec(readFileSync(new URL(migration, migrations), "utf8"));
  }
  assert.equal((await tool("get_portfolio_overview", {}, "")).error.code, -32001);
  assert.equal((await device("/portfolio")).status, 401);
  const verifier = randomBytes(32).toString("base64url");
  const challenge = createHash("sha256").update(verifier).digest("base64url");
  const linkUrl = "/link?challenge=" + challenge;
  const form = await approval(linkUrl, "owner");
  assert.equal((await siteCall(linkUrl, "other", { method: "POST", body: form })).status, 403);
  assert.equal((await siteCall(linkUrl, "owner", { method: "POST", body: form })).status, 200);
  const duplicateApproval = await siteCall(linkUrl, "owner", { method: "POST", body: form });
  assert.equal(duplicateApproval.status, 409);
  assert.match(await duplicateApproval.text(), /Start a new link/);
  const linked = await device("/exchange", { verifier });
  assert.equal(linked.status, 200);
  assert.equal((await device("/exchange", { verifier })).status, 401);

  const plan = await tool("propose_portfolio_update", {
    expectedRevision: 0, operation: "plan.replace",
    payload: { currency: "USD", monthlyBudget: "100", targets: [{ symbol: "VTI", basisPoints: 10000 }] },
  });
  assert.equal((await device("/portfolio", undefined, linked.body.token)).body.plan, null);
  const pending = await device("/proposals", undefined, linked.body.token);
  assert.equal(pending.body.proposals[0].id, plan.id);
  assert.equal((await device("/proposal", { id: plan.id }, linked.body.token)).body.request.operation, "plan.replace");
  assert.equal((await device("/approve-proposal", { id: plan.id })).status, 401);
  const planUrl = new URL(plan.reviewUrl).search;
  const planProof = await approval("/review" + planUrl, "owner");
  assert.equal((await siteCall("/review" + planUrl, "owner", { method: "POST", body: planProof })).status, 200);
  assert.equal((await device("/portfolio", undefined, linked.body.token)).body.plan.monthlyBudget, "100");
  assert.equal((await tool("get_investment_plan", {}, "other")).plan, null);

  const imported = await device("/propose", {
    expectedRevision: 1, operation: "transactions.import",
    payload: { transactions: [{ reference: "integration-fixture", date: "2026-01-01",
      type: "deposit", currency: "USD", amount: "1" }] },
  }, linked.body.token);
  assert.equal(imported.status, 200);
  const importUrl = "/review?id=" + imported.body.id;
  assert.equal((await tool("get_portfolio_transactions")).items.length, 0);
  const importProof = await approval(importUrl, "owner");
  assert.equal((await device("/approve-proposal", { id: imported.body.id }, linked.body.token)).status, 200);
  for (let attempt = 0; attempt < 2; attempt++) {
    assert.equal((await siteCall(importUrl, "owner", { method: "POST", body: importProof })).status, 200);
  }
  assert.equal((await tool("get_portfolio_transactions")).items[0].reference, "integration-fixture");
  assert.equal((await tool("get_portfolio_overview")).revision, 2);

  db.close();
  db = new DatabaseSync(filename);
  assert.equal((await tool("get_portfolio_overview")).revision, 2);
  db.exec("UPDATE portfolio_devices SET access_expires = 0");
  assert.equal((await device("/portfolio", undefined, linked.body.token)).status, 401);
  const refresh = await device("/refresh", { refreshToken: linked.body.refreshToken });
  assert.equal(refresh.status, 200);
  assert.equal((await device("/refresh", { refreshToken: linked.body.refreshToken })).status, 401);
  assert.equal((await device("/portfolio", undefined, refresh.body.token)).body.revision, 2);
  assert.equal((await device("/revoke", {}, refresh.body.token)).status, 200);
  assert.equal((await device("/refresh", { refreshToken: refresh.body.refreshToken })).status, 401);
  assert.equal((await tool("get_portfolio_cash_activity")).groups[0].amount, "1");
  const holdingsUpdate = await tool("propose_portfolio_update", {
    expectedRevision: 2, operation: "holdings.replace", payload: {
      asOf: "2026-01-01", source: "Synthetic snapshot", holdings: [
        { symbol: "VTI", currency: "USD", quantity: "1", value: "0.1" },
        { symbol: "VXUS", currency: "USD", quantity: null, value: "0.2" },
      ],
    },
  });
  const holdingsUrl = "/review?id=" + holdingsUpdate.id;
  assert.equal((await siteCall(holdingsUrl, "owner", {
    method: "POST", body: await approval(holdingsUrl, "owner"),
  })).status, 200);
  assert.equal((await tool("get_portfolio_history")).snapshots[0].totals.USD, "0.3");
  const concentration = await tool("get_portfolio_concentration");
  assert.equal(concentration.currencies[0].disclosedValue, "0.3");
  assert.deepEqual(concentration.currencies[0].positions.map(row => [row.symbol, row.basisPoints]),
    [["VXUS", 6667], ["VTI", 3333]]);
  assert.equal((await tool("get_portfolio_data_quality")).holdingsWithoutCost, 2);
  assert.equal((await tool("get_portfolio_data_quality")).holdingsWithoutQuantity, 1);

  const workspace = await tool("propose_portfolio_update", {
    expectedRevision: 3, operation: "workspace.replace", payload: {
      profile: { baseCurrency: "ILS" }, watchlist: ["VTI", "VTI"],
      calendar: [{ date: "2026-01-02", title: "Synthetic review", source: "Test" }],
    },
  });
  const workspaceUrl = "/review?id=" + workspace.id;
  assert.equal((await siteCall(workspaceUrl, "owner", {
    method: "POST", body: await approval(workspaceUrl, "owner"),
  })).status, 200);
  assert.deepEqual((await tool("get_investor_workspace")).workspace.watchlist, ["VTI"]);
  assert.equal((await tool("get_investor_workspace", {}, "other")).workspace, null);
  const funds = await tool("compare_etf_holdings", {
    left: { symbol: "TESTA", asOf: "2026-01-01", source: "Synthetic A",
      positions: [{ securityId: "TEST1", basisPoints: 4000 }, { securityId: "TEST2", basisPoints: 6000 }] },
    right: { symbol: "TESTB", asOf: "2026-01-01", source: "Synthetic B",
      positions: [{ securityId: "TEST1", basisPoints: 3000 }, { securityId: "TEST3", basisPoints: 5000 }] },
  });
  assert.equal(funds.disclosedOverlapBasisPoints, 3000);
  assert.equal(funds.completeCoverage, false);
  assert.equal((await tool("get_portfolio_performance")).investmentReturn, null);
  const monthly = await tool("submit_monthly_investment_plan", {
    currency: "USD", monthlyBudget: 100, targets: [
      { symbol: "vti", percent: 60 }, { symbol: "VXUS", percent: 40 },
    ], excluded: ["NVDA"],
  });
  assert.equal(monthly.expectedRevision, 4);
  assert.equal(monthly.operation, "plan.replace");
  const monthlyPreview = await siteCall("/review?id=" + monthly.id, "owner");
  assert.match(await monthlyPreview.text(), /6000/);
  assert.equal((await tool("get_investment_plan")).plan.monthlyBudget, "100");
  const saved = await tool("save_monthly_investment_plan", {
    currency: "USD", monthlyBudget: 120, targets: [{ symbol: "VXUS", percent: 100 }],
  });
  assert.equal(saved.saved, true);
  assert.equal(saved.revision, 5);
  assert.equal((await tool("get_investment_plan")).plan.monthlyBudget, "120.00");
  assert.equal((await tool("get_investment_plan", {}, "other")).plan, null);
  assert.equal((await tool("verify_synthetic_sync")).verified, true);
  for (const table of ["portfolios", "portfolio_proposals", "portfolio_devices"]) {
    assert.equal(db.prepare("SELECT count(*) AS rows FROM " + table + " WHERE subject LIKE 'blink-check:%'").get().rows, 0);
  }
  assert.equal((await tool("get_portfolio_overview")).revision, 5);
  const partial = await tool("propose_portfolio_update", {
    expectedRevision: 5, operation: "holdings.merge", payload: {
      asOf: "2026-01-02", source: "Synthetic single holding", holdings: [{symbol:"VTI", currency:"USD", value:"1.2"}],
    },
  });
  const partialUrl = "/review?id=" + partial.id;
  assert.equal((await siteCall(partialUrl, "owner", {
    method: "POST", body: await approval(partialUrl, "owner"),
  })).status, 200);
  const reconciled = (await tool("get_portfolio_holdings")).holdings;
  assert.equal(reconciled.partial, true);
  assert.equal(reconciled.holdings.length, 2);
  assert.equal(reconciled.holdings.find(row=>row.symbol==="VTI").quantity, "1");
  assert.equal(reconciled.holdings.find(row=>row.symbol==="VXUS").valueAsOf, "2026-01-01");
  assert.equal((await tool("get_portfolio_history")).snapshots.length, 1);
  assert.equal((await tool("get_investment_plan")).plan.monthlyBudget, "120.00");
  console.log("Sites + relay integration passed: approvals, both directions, tenant isolation, restart, refresh and revocation");
} finally {
  globalThis.fetch = originalFetch;
  db.close();
  rmSync(directory, { recursive: true, force: true });
}
