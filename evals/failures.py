"""List every wrong field of one or more runs, as a Markdown table ready for docs/error-analysis.md.

Usage:
    uv run failures.py results/A.jsonl                 # every failure
    uv run failures.py results/A.jsonl --limit 10      # the first 10
    uv run failures.py results/*.jsonl --field vatLines
"""

import argparse
import json
import sys
from pathlib import Path

from compare import FIELDS


def load_run(path: Path) -> list[dict]:
    with path.open(encoding="utf-8") as f:
        return [json.loads(line) for line in f if line.strip()]


def field_value(receipt: dict | None, field: str):
    """The raw value of a FIELDS entry ("merchant.name" reads receipt["merchant"]["name"])."""
    value = receipt
    for key in field.split("."):
        if not isinstance(value, dict):
            return None
        value = value.get(key)
    return value


def show(value) -> str:
    """Compact cell text. VAT lines as rate:base+vat, so a table row stays on one line."""
    if value is None:
        return "null"
    if isinstance(value, list):
        if not value:
            return "[]"
        return ", ".join(f"{v.get('ratePercent')}%:{v.get('base')}+{v.get('vatAmount')}" for v in value)
    return str(value).replace("|", "\\|")


def failures(lines: list[dict], only_field: str | None = None) -> list[dict]:
    rows = []
    for line in lines:
        for field in FIELDS:
            if line["fields"].get(field, False) or (only_field and field != only_field):
                continue
            rows.append({
                "id": line["id"],
                "field": field,
                "expected": field_value(line.get("expected"), field),
                "actual": field_value(line.get("actual"), field) if line["ok"] else f"ERROR {line['error']}",
                "model": line.get("model") or "?",
                "issueCount": line.get("issueCount"),
            })
    return rows


def main() -> int:
    parser = argparse.ArgumentParser(description="List the wrong fields of evaluation runs.")
    parser.add_argument("runs", type=Path, nargs="+")
    parser.add_argument("--field", choices=FIELDS, help="only this field")
    parser.add_argument("--limit", type=int, help="only the first N failures")
    args = parser.parse_args()

    rows = []
    for run in args.runs:
        rows += failures(load_run(run), args.field)
    rows = rows[: args.limit]

    print("| Ticket | Campo | Esperado | Obtenido | Modelo | Avisos | Causa |")
    print("| --- | --- | --- | --- | --- | --- | --- |")
    for r in rows:
        print(f"| {r['id']} | {r['field']} | {show(r['expected'])} | {show(r['actual'])} | {r['model']} | {show(r['issueCount'])} | |")
    print(f"\n{len(rows)} failures", file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
