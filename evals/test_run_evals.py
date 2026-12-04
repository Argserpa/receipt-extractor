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


def test_catalog_is_read_from_the_migration():
    from run_evals import load_catalog
    tax_ids, names = load_catalog()
    assert "A28812618" in tax_ids and "ikea" in names
    assert len(tax_ids) == 15


def test_in_catalog_by_tax_id_or_name():
    from run_evals import in_catalog
    catalog = ({"A28812618"}, {"ikea"})
    assert in_catalog({"merchant": {"name": "x", "taxId": "a-28812618"}}, catalog)
    assert in_catalog({"merchant": {"name": "IKEA", "taxId": None}}, catalog)
    assert not in_catalog({"merchant": {"name": "Bar", "taxId": None}}, catalog)


def test_tool_calls_and_catalog_split_only_when_tools_were_used():
    plain = summary([_line()], Path("results/x.jsonl"))
    assert "tool calls" not in plain

    a, b = _line(), _line(ok=True)
    a |= {"toolCalls": {"validateTaxId": 1, "checkVatBreakdown": 2}, "llmCalls": 3, "inCatalog": True}
    b |= {"toolCalls": {}, "llmCalls": 1, "inCatalog": False}
    out = summary([a, b], Path("results/x.jsonl"))
    assert "LLM calls          2.00 (mean) · 3 (max)" in out
    assert "tool calls         1.50 per receipt (checkVatBreakdown 1.00, validateTaxId 0.50) · 1/2 receipts used tools" in out
    assert "perfect, in catalog  100.0 % of 1" in out


def test_policy_block_scores_labelled_receipts_and_counts_ungrounded():
    a, b = _line(), _line()
    a |= {"policyFields": {"category": True, "policyVerdict": True, "policyRule": True},
          "policy": {"category": "MEALS"}, "ungroundedCitations": 0, "policyCostUsd": 0.001}
    b |= {"policyFields": {"category": True, "policyVerdict": False},
          "policy": {"category": "OTHER"}, "ungroundedCitations": 2, "policyCostUsd": 0.003}
    out = summary([a, b], Path("results/x.jsonl"))
    assert "policy             accuracy over 2 labelled receipts" in out
    assert f"{'policyVerdict':<18} {50.0:6.1f} %" in out
    assert f"{'policyRule':<18} {100.0:6.1f} %  (of 1)" in out
    assert "ungrounded cites   2 in 2 assessments" in out
    assert "policy cost        $0.00200 per receipt (mean), on top of extraction" in out


def test_no_policy_block_without_policy_labels():
    out = summary([_line()], Path("results/x.jsonl"))
    assert "ungrounded cites" not in out and "accuracy over" not in out


def test_output_path_carries_the_tag():
    from datetime import datetime
    from run_evals import output_path
    now = datetime(2026, 12, 4, 23, 30, 0)
    assert output_path(Path("r"), now, "haiku r0/x").name == "2026-12-04T23-30-00-haiku-r0-x.jsonl"
    assert output_path(Path("r"), now, None).name == "2026-12-04T23-30-00.jsonl"
