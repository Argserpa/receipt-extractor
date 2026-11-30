"""Tests for compare.py (day 5).

Run from the evals folder:
    uv run pytest test_compare.py -v
"""

from decimal import Decimal

import pytest

from compare import (
    FIELDS,
    FieldResult,
    amounts_match,
    compare_receipts,
    compare_vat_lines,
    field_accuracy,
    normalize_name,
    normalize_tax_id,
    perfect_rate,
)


def truth() -> dict:
    return {
        "merchant": {"name": "Mercadona", "taxId": "A46103834"},
        "issueDate": "2026-11-27",
        "currency": "EUR",
        "total": 23.45,
        "vatLines": [
            {"ratePercent": 10, "base": 14.50, "vatAmount": 1.45},
            {"ratePercent": 21, "base": 6.20, "vatAmount": 1.30},
        ],
        "paymentMethod": "CARD",
    }


def by_field(results: list[FieldResult]) -> dict[str, bool]:
    return {r.field: r.correct for r in results}


# --- normalize_name ----------------------------------------------------------------------------------


@pytest.mark.parametrize(
    ("raw", "expected"),
    [
        ("MERCADONA, S.A.", "mercadona"),
        ("Mercadona", "mercadona"),
        ("  El Corte  Inglés S.A. ", "el corte ingles"),
        ("Ferretería López S.L.U.", "ferreteria lopez"),
        ("Café-Bar Pepe", "cafe bar pepe"),
        ("Parking SL Centro", "parking sl centro"),  # only a trailing legal suffix is removed
        ("Anthropic, PBC", "anthropic pbc"),
    ],
)
def test_normalize_name(raw, expected):
    assert normalize_name(raw) == expected


def test_normalize_name_keeps_none():
    assert normalize_name(None) is None


# --- normalize_tax_id ----------------------------------------------------------------------------------


@pytest.mark.parametrize(
    ("raw", "expected"),
    [("A46103834", "A46103834"), ("a-46103834", "A46103834"), (" A 4610.3834 ", "A46103834"), (None, None)],
)
def test_normalize_tax_id(raw, expected):
    assert normalize_tax_id(raw) == expected


# --- amounts_match -------------------------------------------------------------------------------------


def test_amounts_accept_floats_strings_and_decimals():
    assert amounts_match(21.78, "21.78")
    assert amounts_match(Decimal("21.78"), 21.78)
    assert amounts_match(18, "18.00")


def test_amounts_tolerance_is_one_cent():
    assert amounts_match(21.78, 21.79)
    assert not amounts_match(21.78, 21.80)


def test_amounts_with_none():
    assert amounts_match(None, None)
    assert not amounts_match(None, 21.78)
    assert not amounts_match(21.78, None)


# --- compare_vat_lines ---------------------------------------------------------------------------------


def test_vat_lines_order_does_not_matter():
    expected = truth()["vatLines"]
    assert compare_vat_lines(expected, list(reversed(expected)))


def test_vat_lines_rate_21_equals_21_0():
    expected = [{"ratePercent": 21, "base": 6.20, "vatAmount": 1.30}]
    actual = [{"ratePercent": 21.0, "base": "6.2", "vatAmount": 1.3}]
    assert compare_vat_lines(expected, actual)


def test_vat_lines_missing_or_extra_line_fails():
    expected = truth()["vatLines"]
    assert not compare_vat_lines(expected, expected[:1])
    assert not compare_vat_lines(expected[:1], expected)


def test_vat_lines_amount_off_by_two_cents_fails():
    expected = [{"ratePercent": 21, "base": 6.20, "vatAmount": 1.30}]
    actual = [{"ratePercent": 21, "base": 6.22, "vatAmount": 1.30}]
    assert not compare_vat_lines(expected, actual)


def test_vat_lines_both_empty_match():
    assert compare_vat_lines([], [])


# --- compare_receipts ----------------------------------------------------------------------------------


def test_perfect_extraction_returns_one_correct_result_per_field_in_order():
    results = compare_receipts(truth(), truth())
    assert [r.field for r in results] == list(FIELDS)
    assert all(r.correct for r in results)


def test_fields_are_the_six_we_measure():
    assert FIELDS == ("merchant.name", "merchant.taxId", "issueDate", "total", "vatLines", "paymentMethod")


def test_result_keeps_expected_and_actual_values_for_the_report():
    actual = truth() | {"total": 23.40}
    total = next(r for r in compare_receipts(truth(), actual) if r.field == "total")
    assert total == FieldResult(field="total", correct=False, expected=23.45, actual=23.40)


def test_failed_extraction_marks_every_field_wrong():
    results = compare_receipts(truth(), None)
    assert len(results) == len(FIELDS)
    assert not any(r.correct for r in results)


def test_normalisation_is_applied_to_name_and_tax_id():
    actual = truth()
    actual["merchant"] = {"name": "MERCADONA, S.A.", "taxId": "a-46103834"}
    checks = by_field(compare_receipts(truth(), actual))
    assert checks["merchant.name"]
    assert checks["merchant.taxId"]


def test_each_wrong_field_is_reported_on_its_own():
    actual = truth() | {"issueDate": "2026-11-28", "paymentMethod": None}
    checks = by_field(compare_receipts(truth(), actual))
    assert checks == {
        "merchant.name": True,
        "merchant.taxId": True,
        "issueDate": False,
        "total": True,
        "vatLines": True,
        "paymentMethod": False,
    }


def test_missing_merchant_in_the_extraction_does_not_crash():
    actual = truth()
    actual["merchant"] = None
    checks = by_field(compare_receipts(truth(), actual))
    assert not checks["merchant.name"]
    assert not checks["merchant.taxId"]


def test_null_matches_null():
    expected = truth() | {"paymentMethod": None, "issueDate": None}
    expected["merchant"]["taxId"] = None
    checks = by_field(compare_receipts(expected, expected))
    assert all(checks.values())


# --- aggregates ----------------------------------------------------------------------------------------


def results_for(*corrects: dict[str, bool]) -> list[list[FieldResult]]:
    return [[FieldResult(field, ok, None, None) for field, ok in c.items()] for c in corrects]


def test_field_accuracy_is_the_share_of_receipts_with_that_field_right():
    runs = results_for(
        {"total": True, "issueDate": True},
        {"total": True, "issueDate": False},
        {"total": False, "issueDate": False},
        {"total": True, "issueDate": False},
    )
    assert field_accuracy(runs) == {"total": 0.75, "issueDate": 0.25}


def test_perfect_rate_counts_receipts_with_every_field_right():
    runs = results_for(
        {"total": True, "issueDate": True},
        {"total": True, "issueDate": False},
        {"total": True, "issueDate": True},
        {"total": False, "issueDate": True},
    )
    assert perfect_rate(runs) == 0.5


def test_aggregates_of_nothing_are_zero():
    assert field_accuracy([]) == {}
    assert perfect_rate([]) == 0.0
