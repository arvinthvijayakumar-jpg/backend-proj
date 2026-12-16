CREATE TABLE claims (
    id uuid PRIMARY KEY,
    owner_id text NOT NULL,
    request_key uuid NOT NULL,
    policy_id varchar(80) NOT NULL,
    amount_paise bigint NOT NULL CHECK (amount_paise > 0),
    submitted_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    status text NOT NULL DEFAULT 'PENDING',
    reason varchar(500),
    decided_at timestamptz,
    UNIQUE (owner_id, request_key),
    CHECK ((status = 'PENDING' AND decided_at IS NULL AND reason IS NULL)
        OR (status IN ('APPROVED','REJECTED') AND decided_at IS NOT NULL
            AND reason IS NOT NULL AND length(trim(reason)) > 0))
);

CREATE TABLE claim_events (
    seq bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    claim_id uuid NOT NULL REFERENCES claims(id),
    action text NOT NULL,
    actor text NOT NULL,
    occurred_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    published_at timestamptz,
    UNIQUE (claim_id, action)
);
CREATE INDEX unpublished ON claim_events(seq) WHERE published_at IS NULL;
CREATE TABLE processed_events (
    event_id bigint PRIMARY KEY,
    action text NOT NULL,
    processed_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
