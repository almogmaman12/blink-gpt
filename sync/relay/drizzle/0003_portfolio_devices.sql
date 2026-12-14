CREATE TABLE portfolio_devices (
  challenge TEXT PRIMARY KEY,
  subject TEXT NOT NULL,
  pairing_expires INTEGER NOT NULL,
  access_hash TEXT UNIQUE,
  access_expires INTEGER,
  refresh_hash TEXT UNIQUE,
  refresh_expires INTEGER,
  revoked INTEGER NOT NULL DEFAULT 0
);
