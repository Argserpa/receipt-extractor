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

The expense policy is embedded with Ollama (indexed at startup, so Ollama must be running):

```bash
docker run -d --name ollama -p 127.0.0.1:11434:11434 -v ollama:/root/.ollama ollama/ollama
docker exec ollama ollama pull bge-m3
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

Other switches: `RECEIPTS_MAX_RETRIES` (correction retries, default 2, `0` turns the loop off), `RECEIPTS_MODE` (`loop` or `tools`), `RECEIPTS_POLICY_ASSESS` (policy verdict after extraction, default `true`).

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

36 hand-labelled receipts, prompt `v3`, 2026-12-04. Field accuracy over all receipts; a receipt is *perfect* when all six fields are right.

| Model | Perfect receipts | Name | Tax ID | Date | Total | VAT lines | Payment | p50 / p95 | Cost per receipt |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| qwen3.6-35b (local) | 66.7 % | 94.4 % | 86.1 % | 100 % | 100 % | 88.9 % | 83.3 % | 8.1 s / 16.7 s | $0 |
| Claude Haiku 5.5 | 63.9 % | 88.9 % | 97.2 % | 100 % | 100 % | 94.4 % | 83.3 % | 2.2 s / 3.6 s | $0.00094 |
| Claude Sonnet 5.5 | 75.0 % | 88.9 % | 94.4 % | 100 % | 100 % | 94.4 % | 97.2 % | 2.1 s / 4.9 s | $0.0171 |

The local row joins two runs, dev and test split. With one receipt worth 2.8 points, qwen and Haiku are a tie; they fail on different fields. qwen gets the brand name right more often. Haiku reads the vertically printed tax ID on the telecom bills (tickets 13–17) that qwen cannot. Sonnet's lead over Haiku is almost entirely paymentMethod on those same five bills, so it is one template rather than a broad gain, at 18× Haiku's price. Haiku is the best quality per euro when latency matters; the local model is the choice when cost must be zero.

### Prompt v2 → v3 (local model)

The baseline error analysis ([docs/error-analysis.md](docs/error-analysis.md), 2026-11-30) found the merchant name was the main failure: legal name, branch or product instead of the brand. Prompt `v3` adds a brand rule ([prompts/CHANGELOG.md](src/main/resources/prompts/CHANGELOG.md)). At temperature 0 the local model is deterministic (two `v2` runs, identical receipt by receipt), so the difference below is the prompt alone.

| Split | `v2` perfect | `v3` perfect | Fields fixed / broken |
| --- | --- | --- | --- |
| dev (24) | 50.0 % | 62.5 % | 11 / 2 |
| test (12) | 58.3 % | 75.0 % | 6 / 0 |

The two fields broken on dev are labels that use the legal name ("Anthropic, PBC") where `v3` correctly returns the brand; the labels are under review.

Run it: `cd evals && uv run run_evals.py --tag <name>` with the service running. Cost uses `evals/pricing.py` (Anthropic list prices, 2026-12-01); images are most of the ~3,900 input tokens per receipt, so a lower image resolution is the obvious next lever for cost.

### Policy retrieval

The expense policy (`src/main/resources/policy/expense-policy.md`, 20 rules) is split into one document per rule, embedded with Ollama and stored in pgvector (`GET /api/policy/search?q=...&k=3`). 18 test queries, 14 in Spanish and 4 in English, against a policy written in English (`evals/eval_retrieval.py`):

| Embeddings | hit@1 | hit@3 | MRR | hit@3, Spanish | hit@3, English |
| --- | --- | --- | --- | --- | --- |
| nomic-embed-text | 33.3 % | 61.1 % | 0.45 | 50.0 % | 100 % |
| nomic-embed-text + `search_document:` / `search_query:` prefixes | 44.4 % | 50.0 % | 0.47 | 35.7 % | 100 % |
| **bge-m3** (multilingual) | **61.1 %** | **94.4 %** | **0.76** | **92.9 %** | 100 % |

Switching to multilingual embeddings raised hit@3 on Spanish queries from 50 % to 93 %. nomic-embed-text is trained mostly on English: its prefixes make English queries perfect (hit@1 100 %) and Spanish ones worse. The remaining misses with bge-m3 rank the right rule second or third behind a neighbour (parking vs. parking fine, office supplies vs. computers).

### Self-correction loop

When the validator finds issues, the model gets the photos again with its previous JSON and the issue list, up to two retries (`receipts.max-retries`). *Valid* = the validator finds nothing (VAT adds up, tax id check digit, date); *perfect* = all six fields match the label. Prompt `v3`, 36 receipts, 2026-12-04.

| Model | Retries | Valid receipts | Perfect receipts | Mean attempts | p50 / p95 | Cost per receipt |
| --- | --- | --- | --- | --- | --- | --- |
| qwen3.6-35b (local) | 0 | 72.2 % | 61.1 % | 1.00 | 7.9 s / 16.7 s | $0 |
| qwen3.6-35b (local) | 2 | 77.8 % | 69.4 % | 1.50 | 12.6 s / 31.9 s | $0 |
| Claude Haiku 5.5 | 0 | 86.1 % | 69.4 % | 1.00 | 2.2 s / 4.4 s | $0.00095 |
| Claude Haiku 5.5 | 2 | 86.1 % | 72.2 % | 1.28 | 2.2 s / 9.9 s | $0.00123 |

Retries help the local model a little and Haiku not at all. qwen fixed three fields: two tax ids printed vertically on telecom bills and one VAT line. Its other two "fixes" happened on receipts that were never retried: the local model is not fully deterministic, even at temperature 0. Haiku retried only five receipts, and all five are ones no retry can fix: their labels break a validation rule too (Belgian VAT, a tourist tax outside the breakdown) or Glovo prints VAT only for its fee. The price is latency: p95 doubles for both, because a bad receipt takes three calls.

*Valid* is not *correct*. After its retry, ticket 13 is valid, with the right tax id, but its payment method is still wrong: no check covers that field, so the validator can't see it. No retry changed a right number to make the sum add up (no field was broken by a retry in either model).

### Fixed loop vs. tool calling

Mode `tools` (`receipts.mode`, prompt `v3-tools`) gives the model `validateTaxId`, `checkVatBreakdown` and `findMerchant` in a single request, and the code validates once, only to measure. `findMerchant` looks up a catalog of 15 suppliers, 8 of them in the dataset.

| Model | Mode | Valid | Perfect | Mean LLM calls | Tool calls per receipt | p50 / p95 | Cost per receipt |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Claude Haiku 5.5 | loop (2 retries) | 86.1 % | 72.2 % | 1.28 | 0 | 2.2 s / 9.9 s | $0.00123 |
| Claude Haiku 5.5 | tools | 88.9 % | 61.1 % | 1.83 | 1.47 | 4.0 s / 7.3 s | $0.00195 |
| qwen3.6-35b (local) | tools | 75.0 % | 58.3 % | 1.00 | 0 | 8.0 s / 16.8 s | $0 |

Haiku calls the tools as a routine, not when a receipt is hard: both checks, once each and in parallel, on 23 of 36 receipts, and none only where there is no tax id or VAT breakdown to check. It never called `findMerchant`, so the catalog leaked nothing (perfect: 59 % with a catalogued merchant, 64 % without). The four receipts still invalid after the tools are the same ones retries can't fix. The drop in perfect receipts is within Haiku's run-to-run noise: three runs of the same configuration gave 64 %, 69 % and 75 %. The local model received the tool definitions and never called one.

For checks that must always run, the fixed loop is the better design: the code runs them for free and calls the model again only for the 14 % of receipts with issues, while tools cost a second model round on almost every receipt (+58 % cost, p50 from 2.2 s to 4.0 s) for no gain in accuracy. Tools pay off when a check is optional or expensive and the model can judge when it is needed, like a supplier lookup, but here the model never judged it was.

### Policy assessment

After extraction the service classifies the expense (one call, no image), retrieves the 5 closest rules of that category plus the general ones, and asks for a verdict that cites only those rule ids. A cited id that was not retrieved is reported as an `UngroundedCitation` issue. The labels' assumptions are in [dataset/README.md](dataset/README.md); the cited rule is scored on the 21 receipts whose label expects one.

| Model | Category | Verdict | Rule cited | Ungrounded citations | Extra cost per receipt |
| --- | --- | --- | --- | --- | --- |
| qwen3.6-35b (local) | 97.2 % | 80.6 % | 90.5 % | 0 | $0 |
| Claude Haiku 5.5 | 91.7 % | 50.0 % | 76.2 % | 0 | $0.00051 |

Neither model cited a rule it wasn't given. Haiku's verdict errors have one main cause: 13 of its 18 misses are expenses that no rule covers (groceries, phone bills, cinema), and Haiku approves or rejects them by citing R01, the rule about what a receipt must show, instead of sending them to review as the prompt asks. Asking for the verdict first in the JSON mattered: with the keys in alphabetical order, qwen got 38.9 % of verdicts right and Haiku sometimes left the verdict out.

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
