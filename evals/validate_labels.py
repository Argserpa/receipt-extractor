"""Check that the hand-made labels in dataset/labels are well formed and add up.

Usage:
    uv run validate_labels.py
    uv run validate_labels.py --labels ../dataset/labels --images ../dataset/images
"""

import argparse
import re
import sys
from datetime import date
from decimal import Decimal
from pathlib import Path
from typing import Literal

from pydantic import BaseModel, ConfigDict, Field, ValidationError

TOLERANCE = Decimal("0.02")
# Per-line VAT tolerance is max(0.02, 0.05 % of the base): per-item VAT rounding drifts on big bases.
VAT_RELATIVE_TOLERANCE = Decimal("0.0005")
SPANISH_RATES = {Decimal(0), Decimal(4), Decimal(10), Decimal(21)}
POLICY_FILE = Path(__file__).resolve().parent / "../src/main/resources/policy/expense-policy.md"
EXPENSE_CATEGORIES = ("MEALS", "FUEL", "PARKING_TOLLS", "TRANSPORT", "ACCOMMODATION", "OFFICE_SUPPLIES", "HEALTH", "OTHER")
IMAGE_EXTENSIONS = (".jpg", ".jpeg", ".png", ".webp", ".gif")
CENT = Decimal("0.01")

# Spanish NIF/CIF (9 characters) or an intra-EU VAT number: country prefix + 2 to 13 characters.
TAX_ID_PATTERN = r"^([A-Z0-9]{9}|[A-Z]{2}[A-Z0-9]{2,13})$"


class Merchant(BaseModel):
    model_config = ConfigDict(extra="forbid")

    name: str = Field(min_length=1)
    taxId: str | None = Field(pattern=TAX_ID_PATTERN)


class VatLine(BaseModel):
    model_config = ConfigDict(extra="forbid")

    ratePercent: Decimal = Field(ge=0)
    base: Decimal
    vatAmount: Decimal


class Label(BaseModel):
    model_config = ConfigDict(extra="forbid")

    merchant: Merchant
    issueDate: date | None
    currency: str = Field(pattern=r"^[A-Z]{3}$")
    total: Decimal = Field(gt=0)
    vatLines: list[VatLine]
    paymentMethod: Literal["CARD", "CASH", "OTHER"] | None
    # Day 11, optional so older labels stay valid. [] = no rule covers this expense.
    category: Literal[EXPENSE_CATEGORIES] | None = None  # type: ignore[valid-type]
    policyVerdict: Literal["APPROVED", "NEEDS_REVIEW", "REJECTED"] | None = None
    policyRuleIds: list[str] | None = None


def policy_rule_ids(policy_file: Path = POLICY_FILE) -> set[str]:
    """The ids of the "## Rxx · Title" headings in the expense policy."""
    if not policy_file.exists():
        return set()
    return set(re.findall(r"^## (R\d+) · ", policy_file.read_text(encoding="utf-8"), flags=re.MULTILINE))


def load_label(path: Path) -> Label:
    """Read the JSON and validate it with pydantic. Raises ValidationError if it doesn't fit the schema."""
    return Label.model_validate_json(path.read_text(encoding="utf-8"))


def check_label(label: Label, today: date) -> list[str]:
    """Rules pydantic can't express. One message per problem; [] if everything adds up."""
    problems = []

    for i, line in enumerate(label.vatLines):
        if line.ratePercent not in SPANISH_RATES:
            problems.append(f"vatLines[{i}]: rate {line.ratePercent} is not 0, 4, 10 or 21")
        expected = (line.base * line.ratePercent / 100).quantize(CENT)
        if abs(line.vatAmount - expected) > max(TOLERANCE, abs(line.base) * VAT_RELATIVE_TOLERANCE):
            problems.append(
                f"vatLines[{i}]: {line.ratePercent} % line: base {line.base} x {line.ratePercent} % = {expected}, "
                f"but VAT is {line.vatAmount}"
            )

    rates = [line.ratePercent for line in label.vatLines]
    repeated = sorted({rate for rate in rates if rates.count(rate) > 1})
    if repeated:
        problems.append(f"vatLines: rate(s) {', '.join(map(str, repeated))} appear more than once")

    if label.vatLines:
        lines_total = sum(line.base + line.vatAmount for line in label.vatLines)
        if abs(label.total - lines_total) > TOLERANCE:
            problems.append(f"total {label.total} != base + VAT of the lines {lines_total}")

    if label.issueDate is not None and label.issueDate > today:
        problems.append(f"issueDate {label.issueDate} is after today ({today})")

    problems += check_policy_fields(label)
    return problems


def check_policy_fields(label: Label, known_rules: set[str] | None = None) -> list[str]:
    """The three policy fields go together, and every cited rule must exist in the policy."""
    policy = (label.category, label.policyVerdict, label.policyRuleIds)
    if all(value is None for value in policy):
        return []
    if any(value is None for value in policy):
        return ["category, policyVerdict and policyRuleIds go together: set all three or none"]
    known = known_rules if known_rules is not None else policy_rule_ids()
    return [f"policyRuleIds: {rule} is not a rule of the expense policy" for rule in label.policyRuleIds if rule not in known]


def find_images(label_path: Path, images_dir: Path) -> list[Path]:
    """All photos of the receipt: `ticket-07.jpg`, or its parts `ticket-07-00.jpg`, `ticket-07-01.jpg`… in order."""
    stem = label_path.stem
    candidates = [p for p in images_dir.glob(f"{stem}*") if p.suffix.lower() in IMAGE_EXTENSIONS]
    single = [p for p in candidates if p.stem == stem]
    if single:
        return single[:1]
    parts = [p for p in candidates if p.stem.startswith(f"{stem}-") and p.stem[len(stem) + 1 :].isdigit()]
    return sorted(parts)


def find_image(label_path: Path, images_dir: Path) -> Path | None:
    """The image with the same name (.jpg, .jpeg, .png, .webp or .gif), or the first part of a multi-photo receipt."""
    images = find_images(label_path, images_dir)
    return images[0] if images else None


def _format_validation_error(error: ValidationError) -> list[str]:
    messages = []
    for e in error.errors():
        where = ".".join(str(part) for part in e["loc"]) or "label"
        messages.append(f"{where}: {e['msg']}")
    return messages


def validate_file(label_path: Path, images_dir: Path, today: date | None = None) -> list[str]:
    """Everything together: image + schema + check_label. Never raises; errors go into the list."""
    today = today or date.today()
    problems = []

    if find_image(label_path, images_dir) is None:
        problems.append(f"no image named {label_path.stem}.* or {label_path.stem}-NN.* in {images_dir}")

    try:
        label = load_label(label_path)
    except ValidationError as e:
        return problems + _format_validation_error(e)
    except (OSError, UnicodeDecodeError) as e:
        return problems + [f"label: cannot read file ({e})"]

    return problems + check_label(label, today)


def main() -> int:
    here = Path(__file__).resolve().parent
    parser = argparse.ArgumentParser(description="Validate the hand-made receipt labels.")
    parser.add_argument("--labels", type=Path, default=here / "../dataset/labels")
    parser.add_argument("--images", type=Path, default=here / "../dataset/images")
    args = parser.parse_args()

    label_paths = sorted(p for p in args.labels.glob("*.json") if not p.name.startswith("_"))
    if not label_paths:
        print(f"No labels found in {args.labels}", file=sys.stderr)
        return 1

    ok = 0
    for path in label_paths:
        problems = validate_file(path, args.images)
        if problems:
            print(f"FAIL {path.stem}")
            for problem in problems:
                print(f"     - {problem}")
        else:
            ok += 1
            print(f"OK   {path.stem}")

    print(f"{ok}/{len(label_paths)} labels OK")
    return 0 if ok == len(label_paths) else 1


if __name__ == "__main__":
    sys.exit(main())
