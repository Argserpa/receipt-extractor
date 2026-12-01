"""Tests for pricing.py (day 6)."""

from decimal import Decimal

from pricing import cost_usd


def test_haiku_cost():
    # 1M in at $0.10 + 1M out at $0.50
    assert cost_usd("claude-haiku-5-5", 1_000_000, 1_000_000) == Decimal("0.60")


def test_sonnet_cost_for_one_receipt():
    # 3000 * 2 / 1M + 200 * 10 / 1M = 0.006 + 0.002
    assert cost_usd("claude-sonnet-5-5", 3000, 200) == Decimal("0.008")


def test_dated_model_id_matches_by_prefix():
    assert cost_usd("claude-haiku-5-5-20261015", 1_000_000, 0) == Decimal("0.10")


def test_local_model_is_free_even_without_tokens():
    assert cost_usd("qwen3.6-35b", None, None) == Decimal(0)


def test_unknown_claude_model_has_no_price():
    assert cost_usd("claude-opus-5-5", 1000, 100) is None


def test_unknown_tokens_or_model():
    assert cost_usd("claude-haiku-5-5", None, 100) is None
    assert cost_usd(None, 1000, 100) is None
