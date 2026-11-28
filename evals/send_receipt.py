"""Send one receipt image to the extractor service and print what it returns.

Usage:
    uv run send_receipt.py ../dataset/images/ticket-001.jpg
    uv run send_receipt.py photo.png --url http://localhost:8081/api/receipts
"""

import argparse
import json
import mimetypes
import sys
from pathlib import Path

import httpx

DEFAULT_URL = "http://localhost:8081/api/receipts"
TIMEOUT_SECONDS = 120


def send_receipt(image: Path, url: str) -> dict:
    """POST the image as multipart/form-data and return the JSON response."""
    content_type, _ = mimetypes.guess_type(image.name)
    with image.open("rb") as file:
        files = {"image": (image.name, file, content_type or "application/octet-stream")}
        response = httpx.post(url, files=files, timeout=TIMEOUT_SECONDS)
    response.raise_for_status()
    return response.json()


def main() -> int:
    parser = argparse.ArgumentParser(description="Send a receipt photo to the extractor.")
    parser.add_argument("image", type=Path, help="path to a JPEG, PNG, GIF or WebP file")
    parser.add_argument("--url", default=DEFAULT_URL, help=f"extractor endpoint (default: {DEFAULT_URL})")
    args = parser.parse_args()

    if not args.image.is_file():
        print(f"File not found: {args.image}", file=sys.stderr)
        return 1

    try:
        result = send_receipt(args.image, args.url)
    except httpx.ConnectError:
        print(f"Cannot reach {args.url}. Is the service running (./gradlew bootRun)?", file=sys.stderr)
        return 1
    except httpx.HTTPStatusError as error:
        print(f"HTTP {error.response.status_code}: {error.response.text}", file=sys.stderr)
        return 1

    print(json.dumps(result, indent=2, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    sys.exit(main())
