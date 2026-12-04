-- Day 9: how each extraction was made. mode "loop" = code validates and retries; "tools" = the model calls tools.
ALTER TABLE extractions ADD COLUMN mode TEXT NOT NULL DEFAULT 'loop';
ALTER TABLE extractions ADD COLUMN llm_calls INT NOT NULL DEFAULT 1;          -- calls to the model, tool rounds included
ALTER TABLE extractions ADD COLUMN tool_calls_json TEXT NOT NULL DEFAULT '{}'; -- {"validateTaxId": 1, ...}
