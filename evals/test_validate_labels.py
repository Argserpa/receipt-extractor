"""Tests for validate_labels.py (day 2).

Run from the evals folder:
    uv run pytest test_validate_labels.py -v
"""

import json
from datetime import date
from decimal import Decimal
from pathlib import Path

from validate_labels import load_label, validate_file

TODAY = date(2026, 11, 29)


def valid_label() -> dict:
    """A label that passes every check. Each test changes one thing."""
    return {
        "merchant": {"name": "Supermercado Ejemplo", "taxId": "B12345674"},
        "issueDate": "2026-11-27",
        "currency": "EUR",
        "total": 23.45,
        "vatLines": [
            {"ratePercent": 10, "base": 14.50, "vatAmount": 1.45},
            {"ratePercent": 21, "base": 6.20, "vatAmount": 1.30},
        ],
        "paymentMethod": "CARD",
    }


def write_label(tmp_path: Path, data: dict | str, with_image: bool = True) -> tuple[Path, Path]:
    """Write labels/ticket-001.json (and an empty images/ticket-001.jpg). Returns (label_path, images_dir)."""
    labels_dir = tmp_path / "labels"
    images_dir = tmp_path / "images"
    labels_dir.mkdir(parents=True)
    images_dir.mkdir(parents=True)
    label_path = labels_dir / "ticket-001.json"
    text = data if isinstance(data, str) else json.dumps(data)
    label_path.write_text(text, encoding="utf-8")
    if with_image:
        (images_dir / "ticket-001.jpg").write_bytes(b"")
    return label_path, images_dir


def problems_for(tmp_path: Path, data: dict | str, with_image: bool = True) -> list[str]:
    label_path, images_dir = write_label(tmp_path, data, with_image)
    return validate_file(label_path, images_dir, today=TODAY)


# --- the happy path -------------------------------------------------------------------------------


def test_valid_label_has_no_problems(tmp_path):
    assert problems_for(tmp_path, valid_label()) == []


def test_amounts_are_loaded_as_exact_decimals(tmp_path):
    label_path, _ = write_label(tmp_path, valid_label())
    label = load_label(label_path)
    assert label.total == Decimal("23.45")
    assert label.vatLines[1].base == Decimal("6.20")


def test_image_can_be_png(tmp_path):
    label_path, images_dir = write_label(tmp_path, valid_label(), with_image=False)
    (images_dir / "ticket-001.png").write_bytes(b"")
    assert validate_file(label_path, images_dir, today=TODAY) == []


# --- schema (pydantic) ------------------------------------------------------------------------------


def test_unknown_field_is_rejected(tmp_path):
    data = valid_label() | {"tip": 1.00}
    problems = problems_for(tmp_path, data)
    assert len(problems) == 1
    assert "tip" in problems[0]


def test_currency_must_be_three_uppercase_letters(tmp_path):
    problems = problems_for(tmp_path, valid_label() | {"currency": "eur"})
    assert len(problems) == 1
    assert "currency" in problems[0]


def test_payment_method_must_be_card_cash_other_or_null(tmp_path):
    assert problems_for(tmp_path / "a", valid_label() | {"paymentMethod": None}) == []
    problems = problems_for(tmp_path / "b", valid_label() | {"paymentMethod": "BIZUM"})
    assert len(problems) == 1
    assert "paymentMethod" in problems[0]


def test_tax_id_must_be_normalised(tmp_path):
    data = valid_label()
    data["merchant"]["taxId"] = "b-12345674"
    problems = problems_for(tmp_path, data)
    assert len(problems) == 1
    assert "taxId" in problems[0]


def test_tax_id_can_be_null_but_not_missing(tmp_path):
    with_null = valid_label()
    with_null["merchant"]["taxId"] = None
    assert problems_for(tmp_path / "a", with_null) == []

    missing = valid_label()
    del missing["merchant"]["taxId"]
    problems = problems_for(tmp_path / "b", missing)
    assert len(problems) == 1
    assert "taxId" in problems[0]


def test_total_must_be_positive(tmp_path):
    data = valid_label() | {"total": 0, "vatLines": []}
    problems = problems_for(tmp_path, data)
    assert len(problems) == 1
    assert "total" in problems[0]


def test_broken_json_is_reported_not_raised(tmp_path):
    problems = problems_for(tmp_path, '{"merchant": ')
    assert len(problems) == 1


# --- arithmetic and business rules -----------------------------------------------------------------


def test_total_must_match_base_plus_vat(tmp_path):
    problems = problems_for(tmp_path, valid_label() | {"total": 23.40})
    assert len(problems) == 1
    assert "total" in problems[0]


def test_total_allows_two_cents_of_rounding(tmp_path):
    assert problems_for(tmp_path / "a", valid_label() | {"total": 23.47}) == []
    assert len(problems_for(tmp_path / "b", valid_label() | {"total": 23.48})) == 1


def test_receipt_without_breakdown_skips_the_total_check(tmp_path):
    assert problems_for(tmp_path, valid_label() | {"total": 9.99, "vatLines": []}) == []


def test_vat_rate_must_be_a_spanish_rate(tmp_path):
    data = valid_label() | {"total": 10.70, "vatLines": [{"ratePercent": 7, "base": 10.00, "vatAmount": 0.70}]}
    problems = problems_for(tmp_path, data)
    assert len(problems) == 1
    assert "vatLines[0]" in problems[0]


def test_vat_amount_must_match_base_times_rate(tmp_path):
    data = valid_label()
    data["vatLines"][1] = {"ratePercent": 21, "base": 5.70, "vatAmount": 1.80}  # 5.70 x 21 % = 1.20
    problems = problems_for(tmp_path, data)
    assert len(problems) == 1
    assert "vatLines[1]" in problems[0]


def test_each_rate_appears_once(tmp_path):
    data = valid_label() | {
        "total": 18.15,
        "vatLines": [
            {"ratePercent": 21, "base": 10.00, "vatAmount": 2.10},
            {"ratePercent": 21, "base": 5.00, "vatAmount": 1.05},
        ],
    }
    problems = problems_for(tmp_path, data)
    assert len(problems) == 1
    assert "vatLines" in problems[0]


def test_issue_date_cannot_be_in_the_future(tmp_path):
    assert problems_for(tmp_path / "a", valid_label() | {"issueDate": "2026-11-29"}) == []
    problems = problems_for(tmp_path / "b", valid_label() | {"issueDate": "2026-11-30"})
    assert len(problems) == 1
    assert "issueDate" in problems[0]


def test_label_needs_an_image_with_the_same_name(tmp_path):
    problems = problems_for(tmp_path, valid_label(), with_image=False)
    assert len(problems) == 1
    assert "image" in problems[0]


def test_big_bases_allow_per_item_rounding_drift(tmp_path):
    # Costco prints 188.63 x 10 % as 18.82; 0.05 % of 188.63 is 0.094, so 4 cents pass and 10 don't.
    costco = valid_label() | {"total": 207.45, "vatLines": [{"ratePercent": 10, "base": 188.63, "vatAmount": 18.82}]}
    assert problems_for(tmp_path / "a", costco) == []
    too_far = valid_label() | {"total": 207.39, "vatLines": [{"ratePercent": 10, "base": 188.63, "vatAmount": 18.76}]}
    problems = problems_for(tmp_path / "b", too_far)
    assert len(problems) == 1
    assert "vatLines[0]" in problems[0]


# --- day 11: policy fields --------------------------------------------------------------------

def _policy_label(**fields):
    from validate_labels import Label
    base = {"merchant": {"name": "Bar", "taxId": None}, "issueDate": "2026-11-29", "currency": "EUR",
            "total": "10.00", "vatLines": [], "paymentMethod": None}
    return Label.model_validate(base | fields)


def test_policy_fields_are_optional():
    from validate_labels import check_policy_fields
    assert check_policy_fields(_policy_label()) == []


def test_policy_fields_go_together():
    from validate_labels import check_policy_fields
    problems = check_policy_fields(_policy_label(category="MEALS"))
    assert problems == ["category, policyVerdict and policyRuleIds go together: set all three or none"]


def test_cited_rules_must_exist():
    from validate_labels import check_policy_fields
    label = _policy_label(category="MEALS", policyVerdict="NEEDS_REVIEW", policyRuleIds=["R03", "R99"])
    assert check_policy_fields(label, known_rules={"R03", "R04"}) == ["policyRuleIds: R99 is not a rule of the expense policy"]


def test_rules_are_read_from_the_policy():
    from validate_labels import policy_rule_ids
    assert policy_rule_ids() == {f"R{i:02d}" for i in range(1, 21)}


def test_unknown_category_is_rejected():
    import pytest
    from pydantic import ValidationError
    with pytest.raises(ValidationError):
        _policy_label(category="FOOD", policyVerdict="APPROVED", policyRuleIds=[])
