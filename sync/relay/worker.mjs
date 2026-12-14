import { approveProposal, bodyJson, listProposals, loadProposal, portfolioSnapshot, savePortfolioAdditions, proposePortfolio } from "./portfolio.mjs";
import { approvePortfolioDevice, authenticatePortfolioDevice, issuePortfolioCredentials,
  revokePortfolioDevice, revokePortfolioDevices } from "./sessions.mjs";
import { readRecord } from "../core.mjs";
import { read, writeFixture } from "../sites/index.mjs";

const keyPattern = /^[A-Za-z0-9_-]{43}$/;
const routes = { chatgpt: "/site", android: "/device" };
const pairingSeconds = 300;
const sessionSeconds = 900;
const encoder = new TextEncoder();

function json(body, status = 200) {
  return Response.json(body, {
    status, headers: { "Cache-Control": "no-store", "X-Content-Type-Options": "nosniff" },
  });
}

async function sha256(value) {
  const hash = await crypto.subtle.digest("SHA-256", encoder.encode(value));
  return btoa(String.fromCharCode(...new Uint8Array(hash)))
    .replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

async function sameSecret(actual, expected) {
  if (!expected || !actual || actual.length > 256) return false;
  const [left, right] = await Promise.all([sha256(actual), sha256(expected)]);
  let differences = 0;
  for (let i = 0; i < left.length; i++) differences |= left.charCodeAt(i) ^ right.charCodeAt(i);
  return differences === 0;
}

async function parsePairing(request, field) {
  if (request.headers.get("Content-Type")?.split(";")[0] !== "application/json") return null;
  const reader = request.body?.getReader();
  if (!reader) return null;
  const decoder = new TextDecoder("utf-8", { fatal: true });
  let body = "";
  let size = 0;
  try {
    for (;;) {
      const { value, done } = await reader.read();
      if (done) break;
      size += value.length;
      if (size > 256) {
        await reader.cancel();
        return null;
      }
      body += decoder.decode(value, { stream: true });
    }
    const data = JSON.parse(body + decoder.decode());
    return data && Object.keys(data).length === 1 && typeof data[field] === "string" &&
      keyPattern.test(data[field]) ? data[field] : null;
  } catch {
    return null;
  }
}

function bind(db, statement, ...args) {
  return db.prepare(statement).bind(...args);
}

function bearer(request) {
  return request.headers.get("Authorization")?.match(/^Bearer ([A-Za-z0-9_-]{43})$/)?.[1];
}

async function siteRequest(request, env, path, now) {
  const subject = request.headers.get("X-Blink-Site-Subject");
  if (!subject || subject.length > 200 ||
      !await sameSecret(request.headers.get("X-Blink-Site-Key"), env.BLINK_SITE_KEY)) {
    return json({ error: "Unauthorized" }, 401);
  }
  if (path.startsWith("/site/v2/")) {
    if (env.BLINK_PORTFOLIO_ENABLED !== "true") return json({ error: "Not found" }, 404);
    if (path === "/site/v2/clear-synthetic-check" && request.method === "POST") {
      if (!/^blink-check:[0-9a-f-]{36}$/.test(subject)) return json({ error: "Access denied" }, 403);
      await env.DB.batch([
        bind(env.DB, "DELETE FROM portfolio_devices WHERE subject = ?", subject),
        bind(env.DB, "DELETE FROM portfolio_proposals WHERE subject = ?", subject),
        bind(env.DB, "DELETE FROM portfolios WHERE subject = ?", subject),
      ]);
      return json({ cleared: true });
    }
    const principal = { subject, client: "chatgpt", scopes: ["portfolio:read"] };
    if (path === "/site/v2/portfolio" && request.method === "GET") return json(await portfolioSnapshot(env.DB, principal));
    if (path === "/site/v2/approve-device" && request.method === "POST") {
      return json(await approvePortfolioDevice(env.DB, subject, request, now));
    }
    if (path === "/site/v2/revoke-devices" && request.method === "POST") {
      return json(await revokePortfolioDevices(env.DB, subject));
    }
    if (path === "/site/v2/save-additions" && request.method === "POST") {
      return json(await savePortfolioAdditions(env.DB, principal, await bodyJson(request)));
    }
    if (path === "/site/v2/propose" && request.method === "POST") {
      return json(await proposePortfolio(env.DB, principal, await bodyJson(request), now));
    }
    if (path === "/site/v2/proposal" && request.method === "POST") {
      return json(await loadProposal(env.DB, subject, (await bodyJson(request, 256)).id, now));
    }
    if (path === "/site/v2/approve-proposal" && request.method === "POST") {
      return json(await approveProposal(env.DB, principal, (await bodyJson(request, 256)).id, now));
    }
    return json({ error: "Not found" }, 404);
  }
  if (path === "/site/approve" && request.method === "POST") {
    const challenge = await parsePairing(request, "challenge");
    if (!challenge) return json({ error: "Invalid challenge" }, 400);
    const result = await bind(env.DB,
      "INSERT OR IGNORE INTO devices(challenge, subject, pairing_expires) VALUES (?, ?, ?)",
      challenge, subject, now + pairingSeconds).run();
    return result.meta.changes === 1 ? json({ approved: true }) : json({ error: "Challenge already used" }, 409);
  }
  if (path === "/site/revoke" && request.method === "POST") {
    await bind(env.DB, "UPDATE devices SET revoked = 1 WHERE subject = ? AND revoked = 0", subject).run();
    return json({ revoked: true });
  }
  return fixtureRequest(request, path, env.DB, subject, "chatgpt");
}

async function fixtureRequest(request, path, db, subject, client) {
  const principal = { subject, client, scopes: ["portfolio:read", "portfolio:write"] };
  if (path === routes[client] + "/portfolio" && request.method === "GET") {
    return json(readRecord(await read(db, subject), principal));
  }
  if (path === routes[client] + "/fixture" && request.method === "POST") {
    return json(await writeFixture(db, principal));
  }
  return json({ error: "Not found" }, 404);
}

export default {
  async fetch(request, env) {
    const path = new URL(request.url).pathname;
    const now = Math.floor(Date.now() / 1000);
    try {
      if (path.startsWith("/site/")) return await siteRequest(request, env, path, now);
      if (path.startsWith("/device/v2/")) {
        if (env.BLINK_PORTFOLIO_ENABLED !== "true") return json({ error: "Not found" }, 404);
        if (path === "/device/v2/exchange" && request.method === "POST") {
          return json(await issuePortfolioCredentials(env.DB, request, now, false));
        }
        if (path === "/device/v2/refresh" && request.method === "POST") {
          return json(await issuePortfolioCredentials(env.DB, request, now, true));
        }
        const { subject, hash } = await authenticatePortfolioDevice(env.DB, request, now);
        const principal = { subject, client: "android", scopes: ["portfolio:read"] };
        if (path === "/device/v2/portfolio" && request.method === "GET") {
          return json(await portfolioSnapshot(env.DB, principal));
        }
        if (path === "/device/v2/propose" && request.method === "POST") {
          return json(await proposePortfolio(env.DB, principal, await bodyJson(request), now));
        }
        if (path === "/device/v2/proposals" && request.method === "GET") {
          return json({ proposals: await listProposals(env.DB, subject, now) });
        }
        if (path === "/device/v2/proposal" && request.method === "POST") {
          return json(await loadProposal(env.DB, subject, (await bodyJson(request, 256)).id, now));
        }
        if (path === "/device/v2/approve-proposal" && request.method === "POST") {
          return json(await approveProposal(env.DB, principal, (await bodyJson(request, 256)).id, now));
        }
        if (path === "/device/v2/revoke" && request.method === "POST") {
          return json(await revokePortfolioDevice(env.DB, hash));
        }
        return json({ error: "Not found" }, 404);
      }
      if (path === "/device/exchange" && request.method === "POST") {
        const verifier = await parsePairing(request, "verifier");
        if (!verifier) return json({ error: "Invalid verifier" }, 400);
        const token = await sha256(crypto.getRandomValues(new Uint8Array(32)).join(","));
        const result = await bind(env.DB,
          "UPDATE devices SET token_hash = ?, token_expires = ? " +
          "WHERE challenge = ? AND token_hash IS NULL AND revoked = 0 AND pairing_expires > ?",
          await sha256(token), now + sessionSeconds, await sha256(verifier), now).run();
        return result.meta.changes === 1
          ? json({ token, expiresAt: now + sessionSeconds })
          : json({ error: "Pairing not approved, expired or already used" }, 401);
      }

      const token = bearer(request);
      if (!token) return json({ error: "Unauthorized" }, 401);
      const hash = await sha256(token);
      const device = await bind(env.DB,
        "SELECT subject FROM devices WHERE token_hash = ? AND revoked = 0 AND token_expires > ?",
        hash, now).first();
      if (!device) return json({ error: "Unauthorized" }, 401);
      if (path === "/device/revoke" && request.method === "POST") {
        await bind(env.DB, "UPDATE devices SET revoked = 1 WHERE token_hash = ?", hash).run();
        return json({ revoked: true });
      }
      return await fixtureRequest(request, path, env.DB, device.subject, "android");
    } catch (error) {
      if (error.status >= 400 && error.status < 500) return json({ error: error.message }, error.status);
      return json({ error: "Synchronization unavailable" }, 503);
    }
  },
};
