# Prompt changelog

One line per version: what changes and why. One change per version, so each eval diff has one cause.

- **v1**: first extraction prompt (merchant, tax ID, date, currency, total, VAT lines).
- **v2**: adds `paymentMethod` with the words printed on Spanish receipts (TARJETA, EFECTIVO, ENTREGADO/CAMBIO...). Since 2026-11-29 it also carries the user message for one receipt split across several photos (`user-photos.md`); that message was briefly called "v3" and was renamed back on 2026-12-01 because it does not change how one photo is read.
- **v3**: `merchant.name` asks for the brand, not the legal name, branch or product, and for the platform's brand on platform orders. Why: in the 2026-11-30 local run, 16 of 36 field errors were the wrong name (docs/error-analysis.md).
- **v3 `correction.md`** (2026-12-04): retry message for the correction loop (previous JSON + validator issues). Only used on retries, so first attempts are still plain v3.
- **v3-tools**: v3 plus one paragraph asking the model to check the tax id and VAT breakdown with the tools before answering. Only for `receipts.mode=tools`.
- **v3 `category.md`, `verdict.md`** (2026-12-04): policy assessment after extraction (day 11). On 2026-12-05 `verdict.md` asks for the three keys with verdict first, and the schema marks them required: Haiku left `verdict` out in 21 of 36 replies, and qwen's verdict accuracy went from 38.9 % to 80.6 % with the same rules retrieved.
