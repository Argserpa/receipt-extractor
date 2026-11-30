-- One row per extraction: enough to audit it and compare runs (model, prompt, result, issues, cost).
CREATE TABLE extractions (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_at     TIMESTAMPTZ NOT NULL,
    image_sha256   CHAR(64)    NOT NULL, -- SHA-256 of the photo(s), in order; spots repeated receipts
    model          TEXT,
    prompt_version TEXT        NOT NULL,
    receipt_json   TEXT        NOT NULL, -- TEXT, not JSONB: Spring Data JDBC would need a PGobject converter
    issues_json    TEXT        NOT NULL,
    issue_count    INT         NOT NULL,
    latency_ms     BIGINT      NOT NULL,
    input_tokens   INT,
    output_tokens  INT
);

-- Not UNIQUE: the evals send the same image to several models and prompts.
CREATE INDEX extractions_image_sha256_idx ON extractions (image_sha256);
