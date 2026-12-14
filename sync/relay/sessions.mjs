import { bodyJson } from "./portfolio.mjs";

const accessSeconds = 15 * 60;
const refreshSeconds = 30 * 24 * 60 * 60;
const tokenPattern = /^[A-Za-z0-9_-]{43}$/;
const encoder = new TextEncoder();

function encode(bytes) {
  return btoa(String.fromCharCode(...bytes)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

async function digest(text) {
  return encode(new Uint8Array(await crypto.subtle.digest("SHA-256", encoder.encode(text))));
}

function fail(status, message) {
  throw Object.assign(new Error(message), { status });
}

export async function approvePortfolioDevice(db, subject, request, now) {
  const { challenge } = await bodyJson(request, 256);
  if (typeof challenge !== "string" || !tokenPattern.test(challenge)) fail(400, "Invalid challenge");
  const result = await db.prepare(
    "INSERT OR IGNORE INTO portfolio_devices(challenge, subject, pairing_expires) VALUES (?, ?, ?)",
  ).bind(challenge, subject, now + 300).run();
  if (result.meta.changes !== 1) fail(409, "Challenge already used");
  return { approved: true };
}

export async function issuePortfolioCredentials(db, request, now, refreshing) {
  const contents = await bodyJson(request, 256);
  const proof = refreshing ? contents.refreshToken : contents.verifier;
  if (typeof proof !== "string" || !tokenPattern.test(proof)) fail(400, "Invalid credential");
  const token = encode(crypto.getRandomValues(new Uint8Array(32)));
  const refreshToken = encode(crypto.getRandomValues(new Uint8Array(32)));
  const expiresAt = now + accessSeconds;
  const refreshExpiresAt = now + refreshSeconds;
  const where = refreshing
    ? "refresh_hash = ? AND refresh_expires > ?"
    : "challenge = ? AND pairing_expires > ? AND access_hash IS NULL";
  const result = await db.prepare(
    "UPDATE portfolio_devices SET access_hash=?, access_expires=?, refresh_hash=?, refresh_expires=? " +
    "WHERE revoked = 0 AND " + where,
  ).bind(await digest(token), expiresAt, await digest(refreshToken), refreshExpiresAt, await digest(proof), now).run();
  if (result.meta.changes !== 1) fail(401, "Credential expired, revoked or already used");
  return { token, expiresAt, refreshToken, refreshExpiresAt };
}

export async function authenticatePortfolioDevice(db, request, now) {
  const token = request.headers.get("Authorization")?.match(/^Bearer ([A-Za-z0-9_-]{43})$/)?.[1];
  if (!token) fail(401, "Authentication required");
  const hash = await digest(token);
  const device = await db.prepare(
    "SELECT subject FROM portfolio_devices WHERE access_hash = ? AND access_expires > ? AND revoked = 0",
  ).bind(hash, now).first();
  if (!device) fail(401, "Authentication required");
  return { subject: device.subject, hash };
}

export async function revokePortfolioDevice(db, hash) {
  await db.prepare("UPDATE portfolio_devices SET revoked = 1 WHERE access_hash = ?").bind(hash).run();
  return { revoked: true };
}

export async function revokePortfolioDevices(db, subject) {
  await db.prepare("UPDATE portfolio_devices SET revoked = 1 WHERE subject = ?").bind(subject).run();
  return { revoked: true };
}
