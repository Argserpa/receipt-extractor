-- Day 11: category, verdict, cited and retrieved rules, and the tokens of the two policy calls. Null when not assessed.
ALTER TABLE extractions ADD COLUMN policy_json TEXT;
