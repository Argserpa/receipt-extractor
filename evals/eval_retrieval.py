"""Measure policy retrieval: for each query in retrieval_queries.json, is the right rule in the top k?

Usage:
    uv run eval_retrieval.py                       # against the local service
    uv run eval_retrieval.py --tag nomic-prefixes  # free text printed in the report

Metrics: hit@1 (the first rule is an expected one), hit@3 (one of the first three is) and MRR
(mean of 1 / position of the first expected rule; 0 when none is returned).
"""

import argparse
import json
import sys
from dataclasses import dataclass
from pathlib import Path

import httpx

HERE = Path(__file__).resolve().parent
DEFAULT_URL = "http://localhost:8081/api/policy/search"


@dataclass(frozen=True)
class QueryResult:
    query: str
    expected: list[str]
    returned: list[str]

    @property
    def rank(self) -> int | None:
        """1-based position of the first expected rule, None if it was not returned."""
        return next((i for i, rule in enumerate(self.returned, start=1) if rule in self.expected), None)

    @property
    def language(self) -> str:
        return "es" if looks_spanish(self.query) else "en"


SPANISH_HINTS = ("ñ", "á", "é", "í", "ó", "ú", " con ", " de ", " en ", " del ", " la ", " el ", " mi ", " una ", " un ")


def looks_spanish(query: str) -> bool:
    text = f" {query.lower()} "
    return any(hint in text for hint in SPANISH_HINTS)


def hit_at(results: list[QueryResult], k: int) -> float:
    return sum(1 for r in results if r.rank is not None and r.rank <= k) / len(results) if results else 0.0


def mrr(results: list[QueryResult]) -> float:
    return sum(1 / r.rank for r in results if r.rank is not None) / len(results) if results else 0.0


def search(client: httpx.Client, url: str, query: str, k: int) -> list[str]:
    response = client.get(url, params={"q": query, "k": k})
    response.raise_for_status()
    return [hit["ruleId"] for hit in response.json()]


def report(results: list[QueryResult], tag: str | None) -> str:
    out = [f"retrieval · {len(results)} queries" + (f" · {tag}" if tag else ""), ""]
    out.append(f"{'':<10}{'n':>4}{'hit@1':>9}{'hit@3':>9}{'MRR':>7}")
    groups = [("all", results)] + [(lang, [r for r in results if r.language == lang]) for lang in ("es", "en")]
    for name, group in groups:
        if group:
            out.append(f"{name:<10}{len(group):>4}{hit_at(group, 1) * 100:8.1f}%{hit_at(group, 3) * 100:8.1f}%"
                       f"{mrr(group):7.2f}")
    misses = [r for r in results if r.rank != 1]
    if misses:
        out += ["", "not first:"]
        out += [f"  [{r.language}] {r.query!r}: expected {'/'.join(r.expected)}, got {', '.join(r.returned) or '-'}"
                for r in misses]
    return "\n".join(out)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--queries", type=Path, default=HERE / "retrieval_queries.json")
    parser.add_argument("--url", default=DEFAULT_URL, help=f"search endpoint (default: {DEFAULT_URL})")
    parser.add_argument("--k", type=int, default=3)
    parser.add_argument("--tag", help="free text printed in the report (e.g. nomic-prefixes)")
    args = parser.parse_args()

    queries = json.loads(args.queries.read_text(encoding="utf-8"))
    with httpx.Client(timeout=60) as client:
        results = [QueryResult(q["query"], q["expected"], search(client, args.url, q["query"], args.k)) for q in queries]
    print(report(results, args.tag))
    return 0


if __name__ == "__main__":
    sys.exit(main())
