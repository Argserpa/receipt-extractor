# Dataset

Ground truth for the evaluation harness.

- `images/ticket-001.jpg` … one photo per receipt. **Not committed**: receipts contain personal data (card digits, names, locations). Only a few redacted samples go to the repo.
- `labels/ticket-001.json` … the hand-labelled truth for the image with the same name. Same shape as the `receipt` object the API returns; see `labels/_example.json`.

Labelling rules (keep them consistent, the evals depend on it):

- `merchant.name`: the trade name printed most prominently at the top.
- `merchant.taxId`: the seller's NIF/CIF, uppercase, no spaces or dashes; `null` if not printed.
- `issueDate`: `yyyy-MM-dd`.
- `total`: amount paid, VAT included.
- `vatLines`: one entry per VAT rate in the printed breakdown; `[]` if there is no breakdown.
