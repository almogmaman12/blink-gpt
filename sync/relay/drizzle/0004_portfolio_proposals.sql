CREATE TABLE portfolio_proposals (
  id TEXT PRIMARY KEY,
  subject TEXT NOT NULL,
  request TEXT NOT NULL,
  expires INTEGER NOT NULL,
  applied INTEGER NOT NULL DEFAULT 0
);
