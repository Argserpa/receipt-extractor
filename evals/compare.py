"""Compare an extracted receipt with its hand-made label, field by field. Pure functions: no network, no files."""

import re
import unicodedata
from dataclasses import dataclass
from decimal import Decimal, InvalidOperation
from typing import Any

FIELDS = ("merchant.name", "merchant.taxId", "issueDate", "total", "vatLines", "paymentMethod")

LEGAL_SUFFIXES = {"sa", "sl", "slu", "sau"}
CENT = Decimal("0.01")


@dataclass(frozen=True)
class FieldResult:
    field: str
    correct: bool
    expected: Any  # the value as it came, for the report
    actual: Any


def normalize_name(name: str | None) -> str | None:
    """'MERCADONA, S.A.' -> 'mercadona': lowercase, no accents or punctuation, no trailing legal suffix."""
    if name is None:
        return None
    text = unicodedata.normalize("NFKD", name.casefold())
    text = "".join(c for c in text if not unicodedata.combining(c))
    text = text.replace(".", "")
    tokens = re.sub(r"[^0-9a-z]+", " ", text).split()
    if len(tokens) > 1 and tokens[-1] in LEGAL_SUFFIXES:
        tokens = tokens[:-1]
    return " ".join(tokens)


def normalize_tax_id(tax_id: str | None) -> str | None:
    """Uppercase, only [A-Z0-9]."""
    if tax_id is None:
        return None
    return re.sub(r"[^A-Z0-9]", "", tax_id.upper())


def _to_decimal(value: Any) -> Decimal | None:
    if value is None:
        return None
    try:
        return Decimal(str(value))
    except InvalidOperation:
        return None


def amounts_match(a, b, tolerance: Decimal = CENT) -> bool:
    """float, int, str or Decimal; equal within the tolerance. None only matches None."""
    if a is None or b is None:
        return a is None and b is None
    x, y = _to_decimal(a), _to_decimal(b)
    if x is None or y is None:
        return False
    return abs(x - y) <= tolerance


def _lines_by_rate(lines: list[dict]) -> dict[Decimal, dict] | None:
    """Rate -> line (21 and 21.0 are the same key). None if a rate repeats or is unreadable."""
    by_rate = {}
    for line in lines:
        rate = _to_decimal(line.get("ratePercent"))
        if rate is None or rate in by_rate:
            return None
        by_rate[rate] = line
    return by_rate


def compare_vat_lines(expected: list[dict], actual: list[dict]) -> bool:
    """Same rates on both sides, with base and VAT within tolerance. Order doesn't matter."""
    expected_by_rate = _lines_by_rate(expected or [])
    actual_by_rate = _lines_by_rate(actual or [])
    if expected_by_rate is None or actual_by_rate is None or expected_by_rate.keys() != actual_by_rate.keys():
        return False
    return all(
        amounts_match(line.get("base"), actual_by_rate[rate].get("base"))
        and amounts_match(line.get("vatAmount"), actual_by_rate[rate].get("vatAmount"))
        for rate, line in expected_by_rate.items()
    )


def compare_receipts(expected: dict, actual: dict | None) -> list[FieldResult]:
    """One FieldResult per field in FIELDS, in that order. actual=None (failed extraction) means all wrong."""
    expected_merchant = expected.get("merchant") or {}

    if actual is None:
        expected_values = {
            "merchant.name": expected_merchant.get("name"),
            "merchant.taxId": expected_merchant.get("taxId"),
            **{field: expected.get(field) for field in FIELDS if "." not in field},
        }
        return [FieldResult(field, False, expected_values[field], None) for field in FIELDS]

    actual_merchant = actual.get("merchant")
    has_merchant = isinstance(actual_merchant, dict)
    actual_merchant = actual_merchant if has_merchant else {}

    def merchant_field(key: str, normalize) -> FieldResult:
        want, got = expected_merchant.get(key), actual_merchant.get(key)
        return FieldResult(f"merchant.{key}", has_merchant and normalize(want) == normalize(got), want, got)

    def plain(field: str, matches) -> FieldResult:
        want, got = expected.get(field), actual.get(field)
        return FieldResult(field, matches(want, got), want, got)

    return [
        merchant_field("name", normalize_name),
        merchant_field("taxId", normalize_tax_id),
        plain("issueDate", lambda a, b: a == b),
        plain("total", amounts_match),
        plain("vatLines", compare_vat_lines),
        plain("paymentMethod", lambda a, b: a == b),
    ]


def field_accuracy(results: list[list[FieldResult]]) -> dict[str, float]:
    """For each field, the share of receipts where it is right."""
    totals: dict[str, list[int]] = {}
    for receipt in results:
        for r in receipt:
            right, seen = totals.setdefault(r.field, [0, 0])
            totals[r.field] = [right + r.correct, seen + 1]
    return {field: right / seen for field, (right, seen) in totals.items()}


def perfect_rate(results: list[list[FieldResult]]) -> float:
    """Share of receipts with every field right."""
    if not results:
        return 0.0
    return sum(all(r.correct for r in receipt) for receipt in results) / len(results)


# --- day 11: policy assessment -----------------------------------------------------------------

POLICY_FIELDS = ("category", "policyVerdict", "policyRule")


def compare_policy(expected: dict, actual_policy: dict | None) -> list[FieldResult]:
    """Category and verdict must be equal; policyRule is right if any expected rule was cited.

    Labels without policy fields give []. A label with policyRuleIds [] (no rule covers the expense) has
    no policyRule result: there is nothing to cite, and citing a general rule there is not an error.
    actual_policy=None makes every field that counts wrong; run_evals.py only calls it for assessed receipts.
    """
    if expected.get("category") is None:
        return []
    actual = actual_policy or {}
    want_rules = expected.get("policyRuleIds") or []
    cited = actual.get("citedRuleIds") or []
    results = [
        FieldResult("category", actual.get("category") == expected["category"], expected["category"], actual.get("category")),
        FieldResult("policyVerdict", actual.get("verdict") == expected.get("policyVerdict"),
                    expected.get("policyVerdict"), actual.get("verdict")),
    ]
    if want_rules:
        results.append(FieldResult("policyRule", any(rule in cited for rule in want_rules), want_rules, cited))
    return results
