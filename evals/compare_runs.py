"""Compare evaluation runs: one row per run, or what changed ticket by ticket between two runs.

Usage:
    uv run compare_runs.py summary results/A.jsonl results/B.jsonl [...]
    uv run compare_runs.py diff results/OLD.jsonl results/NEW.jsonl
"""

import argparse
import json
import sys
from dataclasses import dataclass
from pathlib import Path

from compare import FIELDS, FieldResult, field_accuracy, perfect_rate

SHORT_NAMES = {
    "merchant.name": "name",
    "merchant.taxId": "taxId",
    "issueDate": "date",
    "total": "total",
    "vatLines": "vat",
    "paymentMethod": "payment",
}


def load_run(path: Path) -> list[dict]:
    with path.open(encoding="utf-8") as f:
        return [json.loads(line) for line in f if line.strip()]


def to_results(lines: list[dict]) -> list[list[FieldResult]]:
    """The JSONL keeps only right/wrong per field: enough for field_accuracy and perfect_rate."""
    return [[FieldResult(field, bool(line["fields"].get(field)), None, None) for field in FIELDS] for line in lines]


def describe(lines: list[dict], key: str) -> str:
    """The distinct values of one metadata key (model, promptVersion, tag), "?" when missing."""
    values = sorted({str(line.get(key)) for line in lines if line.get(key) is not None})
    return ", ".join(values) or "?"


def _pct(value: float) -> str:
    return f"{value * 100:.1f} %"


# --- summary -----------------------------------------------------------------------------------

def summary_table(runs: dict[Path, list[dict]]) -> str:
    header = f"{'run':<28}{'tag':<14}{'model':<20}{'prompt':<8}{'n':>4}{'perfect':>9}"
    header += "".join(f"{SHORT_NAMES[f]:>9}" for f in FIELDS)
    out = [header]
    for path, lines in runs.items():
        results = to_results(lines)
        accuracy = field_accuracy(results)
        row = f"{path.name:<28}{describe(lines, 'tag'):<14}{describe(lines, 'model'):<20}"
        row += f"{describe(lines, 'promptVersion'):<8}{len(lines):>4}{_pct(perfect_rate(results)):>9}"
        row += "".join(f"{_pct(accuracy.get(f, 0.0)):>9}" for f in FIELDS)
        out.append(row)
    return "\n".join(out)


# --- diff --------------------------------------------------------------------------------------

@dataclass(frozen=True)
class RunDiff:
    fixed: list[tuple[str, str]]   # (ticket, field) wrong in OLD, right in NEW
    broken: list[tuple[str, str]]  # (ticket, field) right in OLD, wrong in NEW
    perfect_old: float             # over the common tickets only
    perfect_new: float
    common: int
    only_old: list[str]
    only_new: list[str]


def diff_runs(old: list[dict], new: list[dict]) -> RunDiff:
    """Only tickets present in both runs count, so a shorter run (--limit, Ctrl+C) is still comparable."""
    old_by_id = {line["id"]: line for line in old}
    new_by_id = {line["id"]: line for line in new}
    common = sorted(old_by_id.keys() & new_by_id.keys())

    fixed, broken = [], []
    for ticket in common:
        for field in FIELDS:
            was = bool(old_by_id[ticket]["fields"].get(field))
            now = bool(new_by_id[ticket]["fields"].get(field))
            if not was and now:
                fixed.append((ticket, field))
            elif was and not now:
                broken.append((ticket, field))

    return RunDiff(
        fixed=fixed,
        broken=broken,
        perfect_old=perfect_rate(to_results([old_by_id[t] for t in common])),
        perfect_new=perfect_rate(to_results([new_by_id[t] for t in common])),
        common=len(common),
        only_old=sorted(old_by_id.keys() - new_by_id.keys()),
        only_new=sorted(new_by_id.keys() - old_by_id.keys()),
    )


def format_diff(old_path: Path, old: list[dict], new_path: Path, new: list[dict]) -> str:
    d = diff_runs(old, new)

    def changes(items: list[tuple[str, str]]) -> str:
        return " · ".join(f"{ticket} {field}" for ticket, field in items) or "-"

    delta = (d.perfect_new - d.perfect_old) * 100
    out = [
        f"OLD {old_path}  ({describe(old, 'promptVersion')}, {describe(old, 'model')})",
        f"NEW {new_path}  ({describe(new, 'promptVersion')}, {describe(new, 'model')})",
        "",
        f"fixed  ({len(d.fixed)})  {changes(d.fixed)}",
        f"broken ({len(d.broken)})  {changes(d.broken)}",
        f"perfect receipts  {_pct(d.perfect_old)} → {_pct(d.perfect_new)}  ({delta:+.1f})  over {d.common} common receipts",
    ]
    if d.only_old:
        out.append(f"only in OLD: {', '.join(d.only_old)}")
    if d.only_new:
        out.append(f"only in NEW: {', '.join(d.only_new)}")
    return "\n".join(out)


# --- CLI ---------------------------------------------------------------------------------------

def cmd_summary(args) -> int:
    print(summary_table({path: load_run(path) for path in args.runs}))
    return 0


def cmd_diff(args) -> int:
    print(format_diff(args.old, load_run(args.old), args.new, load_run(args.new)))
    return 0


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Compare evaluation runs.")
    sub = parser.add_subparsers(dest="command", required=True)

    summary = sub.add_parser("summary", help="one row per run: perfect receipts and accuracy per field")
    summary.add_argument("runs", type=Path, nargs="+")
    summary.set_defaults(func=cmd_summary)

    diff = sub.add_parser("diff", help="what NEW fixed and broke compared with OLD, ticket by ticket")
    diff.add_argument("old", type=Path)
    diff.add_argument("new", type=Path)
    diff.set_defaults(func=cmd_diff)

    args = parser.parse_args(argv)
    return args.func(args)


if __name__ == "__main__":
    sys.exit(main())
