"""Cost of one extraction from its token counts.

Prices: Anthropic first-party API, USD per million tokens, copied on 2026-12-01 from
https://platform.claude.com/docs/en/models/overview. Prices change: check them before trusting old runs.
"""

from decimal import Decimal

# USD per million tokens: (input, output).
# Haiku 5.5: rate for prompts up to 100K tokens (a receipt is a few thousand).
PRICES: dict[str, tuple[Decimal, Decimal]] = {
    "claude-haiku-5-5": (Decimal("0.10"), Decimal("0.50")),
    "claude-sonnet-5-5": (Decimal("2.00"), Decimal("10.00")),
}

MILLION = Decimal(1_000_000)


def is_local(model: str) -> bool:
    """Anything that is not a Claude model runs on our own hardware (llama-server)."""
    return not model.startswith("claude-")


def price_for(model: str) -> tuple[Decimal, Decimal] | None:
    """Exact match first, then by prefix: the API may answer with a dated id (claude-haiku-5-5-2026...)."""
    if model in PRICES:
        return PRICES[model]
    # Longest prefix wins, so a future "claude-sonnet-5-5-x" never matches a shorter "claude-sonnet-5" entry.
    for known in sorted(PRICES, key=len, reverse=True):
        if model.startswith(known):
            return PRICES[known]
    return None


def cost_usd(model: str | None, input_tokens: int | None, output_tokens: int | None) -> Decimal | None:
    """None if unknown (model without a price or unknown tokens). Local models cost 0."""
    if model is None:
        return None
    if is_local(model):
        return Decimal(0)
    price = price_for(model)
    if price is None or input_tokens is None or output_tokens is None:
        return None
    input_price, output_price = price
    return (input_tokens * input_price + output_tokens * output_price) / MILLION
