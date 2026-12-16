CREATE TABLE IF NOT EXISTS claims (
    id TEXT PRIMARY KEY NOT NULL,
    request_key TEXT NOT NULL UNIQUE,
    policy_id TEXT NOT NULL CHECK(length(policy_id) BETWEEN 1 AND 80),
    amount_paise INTEGER NOT NULL CHECK(amount_paise > 0),
    submitted_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    status TEXT NOT NULL DEFAULT 'PENDING',
    reason TEXT,
    decided_at TEXT,
    CHECK (
        (status = 'PENDING' AND reason IS NULL AND decided_at IS NULL)
        OR (status IN ('APPROVED', 'REJECTED') AND decided_at IS NOT NULL
            AND reason IS NOT NULL AND length(trim(reason)) BETWEEN 1 AND 500)
    )
);
