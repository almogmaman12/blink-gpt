CREATE TABLE devices (
  challenge TEXT PRIMARY KEY,
  subject TEXT NOT NULL,
  pairing_expires INTEGER NOT NULL,
  token_hash TEXT UNIQUE,
  token_expires INTEGER,
  revoked INTEGER NOT NULL DEFAULT 0
);
