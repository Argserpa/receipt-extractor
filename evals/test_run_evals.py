from pathlib import Path

from compare import FIELDS
from run_evals import summary


def _line(ok=True, issues=0, attempts=1):
    return {
        "ok": ok, "model": "m", "promptVersion": "v3", "latencyMs": 1000 if ok else None,
        "inputTokens": None, "outputTokens": None, "costUsd": None,
        "issueCount": issues if ok else None, "attempts": attempts if ok else None,
        "fields": {f: ok for f in FIELDS},
    }


def test_valid_counts_receipts_without_issues_over_all_lines():
    lines = [_line(issues=0), _line(issues=2), _line(ok=False)]
    out = summary(lines, Path("results/x.jsonl"))
    assert "valid receipts       33.3 %" in out


def test_mean_and_max_attempts_over_answered_receipts():
    lines = [_line(attempts=1), _line(attempts=3), _line(ok=False)]
    out = summary(lines, Path("results/x.jsonl"))
    assert "attempts           2.00 (mean) · 3 (max)" in out


def test_runs_without_attempts_do_not_print_the_line():
    lines = [_line(attempts=None)]
    lines[0]["attempts"] = None
    assert "attempts" not in summary(lines, Path("results/x.jsonl"))
