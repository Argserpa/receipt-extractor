"""Send every labelled receipt to the API, compare with its label and print accuracy, latency and tokens.

Usage:
    uv run run_evals.py                      # whole dataset against the local service
    uv run run_evals.py --limit 5            # quick check
    uv run run_evals.py --tag qwen-local     # free text stored in every line
    uv run run_evals.py --split dev          # only the receipts listed under "dev" in ../dataset/splits.json
"""

import argparse
import json
import re
import statistics
import sys
from datetime import datetime
from decimal import Decimal
from pathlib import Path

import httpx

from compare import FIELDS, POLICY_FIELDS, FieldResult, compare_policy, compare_receipts, field_accuracy, perfect_rate
from pricing import cost_usd
from send_receipt import DEFAULT_URL, send_receipt
from validate_labels import find_images

HERE = Path(__file__).resolve().parent


def evaluate_one(label_path: Path, images_dir: Path, url: str, tag: str | None, split: str = "all") -> dict:
    """One JSONL line. Never raises for HTTP or connection errors: they become ok=false, every field wrong."""
    expected = json.loads(label_path.read_text(encoding="utf-8"))
    images = find_images(label_path, images_dir)
    line = {"id": label_path.stem, "ok": False, "error": None, "tag": tag, "split": split}

    response = None
    if not images:
        line["error"] = f"no image for {label_path.stem} in {images_dir}"
    else:
        try:
            response = send_receipt(images, url)
        except httpx.HTTPStatusError as e:
            line["error"] = f"HTTP {e.response.status_code}: {e.response.text[:500]}"
        except httpx.HTTPError as e:
            line["error"] = f"{type(e).__name__}: {e}"

    response = response or {}
    actual = response.get("receipt")
    line["ok"] = actual is not None
    if line["ok"] is False and line["error"] is None:
        line["error"] = "response without receipt"

    results = compare_receipts(expected, actual)
    issues = response.get("issues") or []
    receipt_issues = [i for i in issues if i.get("type") != "UngroundedCitation"]
    policy = response.get("policy")
    line |= {
        "model": response.get("model"),
        "promptVersion": response.get("promptVersion"),
        "extractionId": response.get("extractionId"),
        "latencyMs": response.get("latencyMs"),
        "inputTokens": response.get("inputTokens"),
        "outputTokens": response.get("outputTokens"),
        # Issues of the receipt itself; ungrounded citations are a policy metric, counted apart.
        "issueCount": len(receipt_issues) if line["ok"] else None,
        "ungroundedCitations": len(issues) - len(receipt_issues) if line["ok"] else None,
        "attempts": response.get("attempts"),
        "mode": response.get("mode"),
        "llmCalls": response.get("llmCalls"),
        "toolCalls": response.get("toolCalls") or {},
        "inCatalog": in_catalog(expected),
        "costUsd": _as_float(cost_usd(response.get("model"), response.get("inputTokens"), response.get("outputTokens"))),
        "fields": {r.field: r.correct for r in results},
        "policy": policy,
        # Scored only when the service assessed it: with receipts.policy.assess off there is nothing to score.
        "policyFields": {r.field: r.correct for r in compare_policy(expected, policy)} if policy else {},
        "policyCostUsd": _as_float(cost_usd(response.get("model"), (policy or {}).get("inputTokens"),
                                            (policy or {}).get("outputTokens"))) if policy else None,
        "expected": expected,
        "actual": actual,
    }
    return line


CATALOG_SQL = HERE / "../src/main/resources/db/migration/V3__merchants.sql"


def load_catalog(sql_path: Path = CATALOG_SQL) -> tuple[set[str], set[str]]:
    """Tax ids and lowercase names of the merchants table, read from its migration (one source of truth)."""
    if not sql_path.exists():
        return set(), set()
    rows = re.findall(r"\('([^']+)',\s*'([^']+)',\s*'[A-Z_]+'\)", sql_path.read_text(encoding="utf-8"))
    return {tax_id for tax_id, _ in rows}, {name.lower() for _, name in rows}


_CATALOG = load_catalog()


def in_catalog(expected: dict, catalog: tuple[set[str], set[str]] = _CATALOG) -> bool:
    """The label's merchant is in the findMerchant catalog: for these receipts the tool can give the answer away."""
    tax_ids, names = catalog
    merchant = expected.get("merchant") or {}
    tax_id = (merchant.get("taxId") or "").upper().replace(" ", "").replace("-", "")
    return tax_id in tax_ids or (merchant.get("name") or "").lower() in names


def output_path(results_dir: Path, now: datetime, tag: str | None) -> Path:
    """results/<timestamp>[-<tag>].jsonl. The tag keeps runs started in the same second apart."""
    safe_tag = re.sub(r"[^A-Za-z0-9._-]+", "-", tag).strip("-") if tag else ""
    return results_dir / (f"{now:%Y-%m-%dT%H-%M-%S}" + (f"-{safe_tag}" if safe_tag else "") + ".jsonl")


def select_split(label_paths: list[Path], splits_file: Path, split: str) -> list[Path]:
    """Keep the labels of one split ("dev" or "test"); "all" keeps everything."""
    if split == "all":
        return label_paths
    splits = json.loads(splits_file.read_text(encoding="utf-8"))
    wanted = set(splits[split])
    return [p for p in label_paths if p.stem in wanted]


def _seconds(ms: float) -> str:
    return f"{ms / 1000:.1f} s"


def summary(lines: list[dict], output: Path) -> str:
    """The report printed at the end. Latency and tokens only count receipts that answered."""
    answered = [line for line in lines if line["ok"]]
    errors = len(lines) - len(answered)
    models = sorted({str(line["model"]) for line in answered}) or ["?"]
    prompts = sorted({str(line["promptVersion"]) for line in answered}) or ["?"]

    results = [[FieldResult(field, line["fields"][field], None, None) for field in FIELDS] for line in lines]
    accuracy = field_accuracy(results)

    try:
        shown = output.relative_to(HERE)
    except ValueError:
        shown = output
    out = [
        f"{shown} · model {', '.join(models)} · prompt {', '.join(prompts)} · "
        f"{len(lines)} receipts · {errors} errors",
        "",
        f"{'field':<18} accuracy",
    ]
    out += [f"{field:<18} {accuracy.get(field, 0.0) * 100:6.1f} %" for field in FIELDS]
    out += ["", f"{'perfect receipts':<18} {perfect_rate(results) * 100:6.1f} %"]
    # Valid = the validator found nothing (the arithmetic adds up), which is not the same as matching the label.
    valid = sum(1 for line in answered if line.get("issueCount") == 0)
    out.append(f"{'valid receipts':<18} {valid / len(lines) * 100 if lines else 0.0:6.1f} %")
    attempts = [line["attempts"] for line in answered if line.get("attempts") is not None]
    if attempts:
        out.append(f"{'attempts':<18} {statistics.mean(attempts):.2f} (mean) · {max(attempts)} (max)")
    llm_calls = [line["llmCalls"] for line in answered if line.get("llmCalls") is not None]
    if llm_calls:
        out.append(f"{'LLM calls':<18} {statistics.mean(llm_calls):.2f} (mean) · {max(llm_calls)} (max)")
    if any(line.get("toolCalls") for line in answered):
        per_tool: dict[str, int] = {}
        for line in answered:
            for tool, n in line["toolCalls"].items():
                per_tool[tool] = per_tool.get(tool, 0) + n
        used = sum(1 for line in answered if line["toolCalls"])
        detail = ", ".join(f"{tool} {n / len(answered):.2f}" for tool, n in sorted(per_tool.items()))
        out.append(f"{'tool calls':<18} {sum(per_tool.values()) / len(answered):.2f} per receipt ({detail}) · "
                   f"{used}/{len(answered)} receipts used tools")
        out += _catalog_split(lines)

    latencies = [line["latencyMs"] for line in answered if line["latencyMs"] is not None]
    if len(latencies) >= 2:
        q = statistics.quantiles(latencies, n=100, method="inclusive")
        out.append(f"{'latency p50 / p95':<18} {_seconds(q[49])} / {_seconds(q[94])}")
    elif latencies:
        out.append(f"{'latency p50 / p95':<18} {_seconds(latencies[0])} / {_seconds(latencies[0])}")

    tokens_in = [line["inputTokens"] for line in answered if line["inputTokens"] is not None]
    tokens_out = [line["outputTokens"] for line in answered if line["outputTokens"] is not None]
    if tokens_in and tokens_out:
        out.append(f"{'tokens in / out':<18} {statistics.mean(tokens_in):.0f} / {statistics.mean(tokens_out):.0f} (mean)")

    costs = [line.get("costUsd") for line in answered]
    known = [c for c in costs if c is not None]
    if known:
        unknown = len(costs) - len(known)
        note = f"  ({unknown} receipts without price)" if unknown else ""
        out.append(f"{'cost per receipt':<18} ${statistics.mean(known):.5f} (mean) · ${sum(known):.4f} total{note}")
    out += _policy_block(lines)
    return "\n".join(out)


def _policy_block(lines: list[dict]) -> list[str]:
    """Category, verdict and cited rule, over the receipts whose label has them; plus ungrounded citations."""
    scored = [line for line in lines if line.get("policyFields")]
    if not scored:
        return []
    results = [[FieldResult(f, ok, None, None) for f, ok in line["policyFields"].items()] for line in scored]
    accuracy = field_accuracy(results)
    out = ["", f"{'policy':<18} accuracy over {len(scored)} labelled receipts"]
    for field in POLICY_FIELDS:
        n = sum(1 for line in scored if field in line["policyFields"])
        if n:
            out.append(f"{field:<18} {accuracy[field] * 100:6.1f} %" + (f"  (of {n})" if n != len(scored) else ""))
    assessed = [line for line in lines if line.get("policy")]
    ungrounded = sum(line.get("ungroundedCitations") or 0 for line in lines)
    out.append(f"{'assessed':<18} {len(assessed)} of {len(lines)} receipts")
    out.append(f"{'ungrounded cites':<18} {ungrounded} in {len(assessed)} assessments")
    costs = [line["policyCostUsd"] for line in assessed if line.get("policyCostUsd") is not None]
    if costs:
        out.append(f"{'policy cost':<18} ${statistics.mean(costs):.5f} per receipt (mean), on top of extraction")
    return out


def _catalog_split(lines: list[dict]) -> list[str]:
    """Perfect rate for receipts whose merchant is / is not in the findMerchant catalog."""
    out = []
    for label, inside in (("in catalog", True), ("not in catalog", False)):
        group = [line for line in lines if line.get("inCatalog") is inside]
        if group:
            results = [[FieldResult(f, line["fields"][f], None, None) for f in FIELDS] for line in group]
            out.append(f"{'perfect, ' + label:<18} {perfect_rate(results) * 100:6.1f} % of {len(group)}")
    return out


def _as_float(value: Decimal | None) -> float | None:
    """JSON has no Decimal; a float is precise enough for a report."""
    return None if value is None else float(value)


def main() -> int:
    parser = argparse.ArgumentParser(description="Run the evaluation over the labelled dataset.")
    parser.add_argument("--labels", type=Path, default=HERE / "../dataset/labels")
    parser.add_argument("--images", type=Path, default=HERE / "../dataset/images")
    parser.add_argument("--url", default=DEFAULT_URL, help=f"extractor endpoint (default: {DEFAULT_URL})")
    parser.add_argument("--limit", type=int, help="only the first N receipts")
    parser.add_argument("--tag", help="free text stored in every line (e.g. qwen-local)")
    parser.add_argument("--split", choices=("dev", "test", "all"), default="all",
                        help="iterate on dev, check test only at the end (default: all)")
    parser.add_argument("--splits-file", type=Path, default=HERE / "../dataset/splits.json")
    args = parser.parse_args()

    label_paths = sorted(p for p in args.labels.glob("*.json") if not p.name.startswith("_"))
    label_paths = select_split(label_paths, args.splits_file, args.split)[: args.limit]
    if not label_paths:
        print(f"No labels found in {args.labels}", file=sys.stderr)
        return 1

    results_dir = HERE / "results"
    results_dir.mkdir(exist_ok=True)
    output = output_path(results_dir, datetime.now(), args.tag)

    lines = []
    try:
        with output.open("x", encoding="utf-8") as f:  # "x": two runs never write into the same file
            for i, path in enumerate(label_paths, 1):
                line = evaluate_one(path, args.images, args.url, args.tag, args.split)
                f.write(json.dumps(line, ensure_ascii=False) + "\n")
                f.flush()  # Ctrl+C keeps what was already measured
                lines.append(line)
                right = sum(line["fields"].values())
                status = f"{right}/{len(FIELDS)} fields" if line["ok"] else f"ERROR {line['error']}"
                print(f"[{i}/{len(label_paths)}] {line['id']}  {status}", file=sys.stderr)
    except KeyboardInterrupt:
        print("\nInterrupted: summary of the receipts done so far.", file=sys.stderr)

    if not lines:
        return 1
    print()
    print(summary(lines, output))
    return 0


if __name__ == "__main__":
    sys.exit(main())
