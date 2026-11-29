"""Send one receipt (one or more photos of it) to the extractor service and print what it returns.

Usage:
    uv run send_receipt.py ../dataset/images/ticket-001.jpg
    uv run send_receipt.py photo.png --url http://localhost:8081/api/receipts
    uv run send_receipt.py ../dataset/images/ticket-001.jpg --summary
    uv run send_receipt.py top.jpg middle.jpg bottom.jpg     # one long receipt, photos in top-to-bottom order
"""

import argparse
import json
import mimetypes
import sys
from pathlib import Path

import httpx

DEFAULT_URL = "http://localhost:8081/api/receipts"
TIMEOUT_SECONDS = 120


def send_receipt(images: list[Path], url: str) -> dict:
    """POST the photos of one receipt as repeated "image" multipart parts (order kept) and return the JSON response."""
    files = []
    for image in images:
        content_type, _ = mimetypes.guess_type(image.name)
        files.append(("image", (image.name, image.read_bytes(), content_type or "application/octet-stream")))
    response = httpx.post(url, files=files, timeout=TIMEOUT_SECONDS)
    response.raise_for_status()
    return response.json()


def format_summary(result: dict) -> str:
    """One line: merchant | total currency | latency | input+output tokens. Missing values show as '?'."""
    receipt = result.get("receipt") or {}
    merchant = (receipt.get("merchant") or {}).get("name") or "?"

    def or_unknown(value) -> str:
        return "?" if value is None else str(value)

    total = receipt.get("total")
    total_text = "?" if total is None else f"{total:.2f}"
    currency = or_unknown(receipt.get("currency"))
    latency = or_unknown(result.get("latencyMs"))
    tokens = f"{or_unknown(result.get('inputTokens'))}+{or_unknown(result.get('outputTokens'))}"
    return f"{merchant} | {total_text} {currency} | {latency} ms | {tokens} tokens"


def main() -> int:
    parser = argparse.ArgumentParser(description="Send a receipt photo to the extractor.")
    parser.add_argument(
        "images", type=Path, nargs="+", metavar="image",
        help="JPEG, PNG, GIF or WebP; several files = photos of the SAME receipt, top to bottom",
    )
    parser.add_argument("--url", default=DEFAULT_URL, help=f"extractor endpoint (default: {DEFAULT_URL})")
    parser.add_argument("--summary", action="store_true", help="print one summary line instead of the full JSON")
    args = parser.parse_args()

    missing = [image for image in args.images if not image.is_file()]
    if missing:
        for image in missing:
            print(f"File not found: {image}", file=sys.stderr)
        return 1

    try:
        result = send_receipt(args.images, args.url)
    except httpx.ConnectError:
        print(f"Cannot reach {args.url}. Is the service running (./gradlew bootRun)?", file=sys.stderr)
        return 1
    except httpx.HTTPStatusError as error:
        print(f"HTTP {error.response.status_code}: {error.response.text}", file=sys.stderr)
        return 1

    if args.summary:
        print(format_summary(result))
    else:
        print(json.dumps(result, indent=2, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    sys.exit(main())
