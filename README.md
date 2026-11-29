# Receipt Extractor

Extracts structured data (merchant, tax ID, date, total and VAT breakdown) from photos of Spanish receipts with an LLM, checks the result with deterministic rules and measures accuracy with a Python evaluation harness.

> Work in progress: a two-week learning project on Kotlin, Python and LLM engineering.

## Stack

- Kotlin, Java 21, Spring Boot 4.2, Spring AI 2.1
- Local vision model (Qwen3.6-35B-A3B on llama.cpp, OpenAI-compatible API) by default; Claude Haiku 4.5 / Sonnet 5 through the Anthropic API with the `anthropic` profile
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
./gradlew bootRun --args='--spring.profiles.active=anthropic'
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

Switch model with `RECEIPTS_MODEL` (e.g. `RECEIPTS_MODEL=claude-sonnet-5` with the `anthropic` profile).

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
  "model": "claude-haiku-4-5",
  "promptVersion": "v1",
  "latencyMs": 2140,
  "inputTokens": 1650,
  "outputTokens": 210
}
```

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
