# receipt-evals

Python scripts and the evaluation harness for the receipt extractor.

```bash
uv sync
uv run send_receipt.py ../dataset/images/ticket-001.jpg
```

## Evaluation

```bash
uv run run_evals.py --tag qwen-local               # whole dataset
uv run run_evals.py --split dev --tag v3-dev       # iterate on dev (ticket-00..23), check test (24..36) only at the end
uv run compare_runs.py summary results/*.jsonl     # one row per run
uv run compare_runs.py diff results/OLD.jsonl results/NEW.jsonl   # fixed / broken, ticket by ticket
uv run failures.py results/RUN.jsonl --limit 10    # wrong fields as a Markdown table (docs/error-analysis.md)
```

Splits are in `../dataset/splits.json`. Cost per receipt comes from `pricing.py`.
