# Dataset

Ground truth for the evaluation harness.

- `images/ticket-NN-PP.jpg` … photos of receipt `NN`, part `PP` (`00` = first or only part). A long receipt or a multi-page PDF has several parts. **Not committed**: receipts contain personal data (card digits, names, locations). Only a few redacted samples go to the repo.
- `labels/ticket-NN.json` … the hand-labelled truth for receipt `NN` (all its parts together). Same shape as the `receipt` object the API returns; see `labels/_example.json`.

Labelling rules (keep them consistent, the evals depend on it):

- `merchant.name`: the trade name printed most prominently at the top.
- `merchant.taxId`: the seller's NIF/CIF (9 characters) or, for foreign sellers, their intra-EU VAT number as printed (country prefix + number, e.g. `IE4276970QH`, `NL824237171B01`); uppercase, no spaces or dashes; `null` if not printed, but the key must be there.
- `issueDate`: `yyyy-MM-dd`.
- `total`: amount paid, VAT included.
- `vatLines`: one entry per VAT rate in the printed breakdown; `[]` if there is no breakdown, or if it only covers a minor part of the purchase (e.g. Glovo prints VAT only for its service fee). If only rate and VAT are printed, `base` = total − VAT.
- `paymentMethod`: `CARD`, `CASH` or `OTHER` if the receipt says so; `null` if it doesn't. Wallets (Google Pay, Apple Pay) and direct debit are `OTHER`.
- Receipts with `total` 0 are left out of the dataset (kept in `excluded/`, not committed).
- **Label what is printed, not what it should say.** If the receipt adds up wrong, that is information too.

## Known failures of `validate_labels.py`

These labels are correct (they match what is printed) but break a validation rule. Don't "fix" them.

| Ticket | Rule | Why |
| --- | --- | --- |
| 02 Costco | VAT ≈ base × rate | Prints 10 % VAT 18.82 on 188.63 (18.86). VAT is computed per line; the totals do add up. |
| 03 Popeyes | VAT ≈ base × rate | Prints only "10 % IVA 4,57" and the total; base = total − VAT = 45.32, and 45.32 × 10 % = 4.53. |
| 23 Booking (Belgium) | Spanish rate | Belgian 12 % VAT. |
| 36 Booking (France) | total = base + VAT | The 75.46 paid includes a 4.90 tourist tax outside the VAT breakdown (70.56). |
