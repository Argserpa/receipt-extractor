"""Tests for compare_runs.py (day 7)."""

import json

import pytest

from compare import FIELDS
from compare_runs import diff_runs, format_diff, main, summary_table


def line(ticket: str, wrong: tuple[str, ...] = (), prompt: str = "v2") -> dict:
    return {
        "id": ticket, "ok": True, "tag": "t", "model": "qwen3.6-35b", "promptVersion": prompt,
        "fields": {field: field not in wrong for field in FIELDS},
    }


def test_fixed_and_broken_fields():
    old = [line("ticket-01", wrong=("total",)), line("ticket-02")]
    new = [line("ticket-01"), line("ticket-02", wrong=("issueDate",))]
    d = diff_runs(old, new)
    assert d.fixed == [("ticket-01", "total")]
    assert d.broken == [("ticket-02", "issueDate")]
    assert d.perfect_old == 0.5
    assert d.perfect_new == 0.5


def test_only_common_tickets_count():
    old = [line("ticket-01", wrong=("total",)), line("ticket-30")]
    new = [line("ticket-01")]
    d = diff_runs(old, new)
    assert d.common == 1
    assert d.only_old == ["ticket-30"]
    assert d.only_new == []
    assert (d.perfect_old, d.perfect_new) == (0.0, 1.0)  # ticket-30 does not count


def test_format_diff_shows_versions_and_delta(tmp_path):
    old = [line("ticket-01", wrong=("vatLines",)), line("ticket-02"), line("ticket-03")]
    new = [line("ticket-01", prompt="v3"), line("ticket-02", prompt="v3"), line("ticket-03", prompt="v3")]
    text = format_diff(tmp_path / "A.jsonl", old, tmp_path / "B.jsonl", new)
    assert "(v2, qwen3.6-35b)" in text
    assert "(v3, qwen3.6-35b)" in text
    assert "fixed  (1)  ticket-01 vatLines" in text
    assert "broken (0)  -" in text
    assert "66.7 % → 100.0 %  (+33.3)" in text


def test_summary_has_one_row_per_run(tmp_path):
    runs = {tmp_path / "A.jsonl": [line("ticket-01"), line("ticket-02", wrong=("total",))]}
    rows = summary_table(runs).splitlines()
    assert len(rows) == 2
    assert "A.jsonl" in rows[1]
    assert "50.0 %" in rows[1]


def test_cli_diff(tmp_path, capsys):
    a, b = tmp_path / "a.jsonl", tmp_path / "b.jsonl"
    a.write_text(json.dumps(line("ticket-01", wrong=("total",))) + "\n")
    b.write_text(json.dumps(line("ticket-01")) + "\n")
    assert main(["diff", str(a), str(b)]) == 0
    assert "fixed  (1)  ticket-01 total" in capsys.readouterr().out


def test_cli_requires_a_command():
    with pytest.raises(SystemExit):
        main([])
