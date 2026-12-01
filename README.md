# Receipt Extractor

Extracts structured data (merchant, tax ID, date, total and VAT breakdown) from photos of Spanish receipts with an LLM, checks the result with deterministic rules and measures accuracy with a Python evaluation harness.

> Work in progress: a two-week learning project on Kotlin, Python and LLM engineering.

## Stack

- Kotlin, Java 21, Spring Boot 4.2, Spring AI 2.1
- Local vision model (Qwen3.6-35B-A3B on llama.cpp, OpenAI-compatible API) by default; Claude Haiku 5.5 / Sonnet 5.5 through the Anthropic API with the `anthropic` profile
- PostgreSQL + pgvector (planned)
- Python 3.13 + uv for scripts and evals

## Run it

The app listens on port 8081 (llama-server uses 8080 on the same machine).

With the local LLM (default):

```bash
export LLAMA_BASE_URL=http://<LAN_IP>:8080/v1   # defaults to http://localhost:8080/v1
export LLAMA_API_KEY=<LLAMA_API_KEY from ~/projects/LLMs/Llama/.env>
./gradlew bootRun
```

With Anthropic:

```bash
export ANTHROPIC_API_KEY=<your key>
./gradlew bootRunAnthropic   # same as: ./gradlew bootRun --args='--spring.profiles.active=anthropic'
```

Send a receipt:

```bash
cd evals
uv run send_receipt.py ../dataset/images/ticket-001.jpg
# or
curl -F "image=@dataset/images/ticket-001.jpg" http://localhost:8081/api/receipts
```

A long receipt that doesn't fit in one photo can be sent as several photos of the **same** receipt, in order from top to bottom. The model returns a single receipt and counts lines that appear in two overlapping photos only once:

```bash
cd evals
uv run send_receipt.py top.jpg middle.jpg bottom.jpg
# or
curl -F "image=@top.jpg" -F "image=@middle.jpg" -F "image=@bottom.jpg" http://localhost:8081/api/receipts
```

Every file in one call is treated as part of one receipt, so send different receipts in separate calls.

Switch prompt with `RECEIPTS_PROMPT` (default `v3`; versions live in `src/main/resources/prompts/`, history in its `CHANGELOG.md`).

Switch model with `RECEIPTS_MODEL` (e.g. `RECEIPTS_MODEL=claude-sonnet-5-5` with the `anthropic` profile; the default there is `claude-haiku-5-5`).

## API

`POST /api/receipts`: `multipart/form-data` with one or more `image` fields (JPEG, PNG, GIF or WebP), all photos of the same receipt, top to bottom.

- Up to 5 images per request, 10MB per image, 50MB per request.
- `400` if there are no images, more than 5, or an empty one; `415` if an image is in an unsupported format.

```json
{
  "receipt": {
    "merchant": { "name": "Supermercado Ejemplo", "taxId": "B12345674" },
    "issueDate": "2026-11-27",
    "currency": "EUR",
    "total": 23.45,
    "vatLines": [
      { "ratePercent": 10, "base": 14.50, "vatAmount": 1.45 },
      { "ratePercent": 21, "base": 6.20, "vatAmount": 1.30 }
    ]
  },
  "model": "claude-haiku-5-5",
  "promptVersion": "v2",
  "latencyMs": 2140,
  "inputTokens": 1650,
  "outputTokens": 210
}
```

## Results

Baseline, prompt `v2`, 36 hand-labelled receipts (2026-11-30). Field accuracy over all receipts; a receipt is *perfect* when all six fields are right.

| Model | Perfect receipts | Name | Tax ID | Date | Total | VAT lines | Payment | p50 / p95 | Cost per receipt |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| qwen3.6-35b (local) | 50.0 % | 55.6 % | 86.1 % | 91.7 % | 100 % | 88.9 % | 77.8 % | 7.9 s / 17.0 s | $0 |
| Claude Haiku 5.5 | pending | | | | | | | | |
| Claude Sonnet 5.5 | pending | | | | | | | | |

The local model reads amounts well (total 100 %) but picks the wrong text for the merchant name: legal name, branch or product instead of the brand (16 of 36 field errors). Five more errors come from a single unreadable, vertically printed tax ID on one telecom bill template, which no prompt can fix but the check-digit validator catches. Details in [docs/error-analysis.md](docs/error-analysis.md).

Run it: `cd evals && uv run run_evals.py --tag <name>` with the service running. Cost uses `evals/pricing.py` (Anthropic list prices, 2026-12-01); images are most of the ~3,900 input tokens per receipt, so a lower image resolution is the obvious next lever for cost.

## Roadmap

- [ ] Structured extraction from a receipt photo
- [ ] Hand-labelled dataset of 30 receipts
- [ ] Deterministic validation: VAT arithmetic, NIF/CIF check digit, dates
- [ ] Persistence with PostgreSQL and Flyway
- [ ] Evaluation harness: per-field accuracy, latency, cost
- [ ] Model comparison: Haiku vs Sonnet
- [ ] Self-correcting agent loop
- [ ] Tool use
- [ ] Retrieval over an expense policy with pgvector
- [ ] Local model comparison with Ollama
- [ ] CI with an evaluation quality gate
