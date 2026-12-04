-- Model calls per extraction: 1 plus the correction retries. Rows saved before the loop made a single call.
ALTER TABLE extractions ADD COLUMN attempts INT NOT NULL DEFAULT 1;
