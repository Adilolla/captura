# Captura

A business owner can scan a card, correct the extracted details and publish a small website with an inquiry form. Captura keeps edits in a draft until the owner explicitly publishes a snapshot.

![Captura landing page in Chrome](docs/home.png)

## How a scan becomes a site

1. Angular sends notes and private uploads to a Spring Boot API. The API stores project state in H2 by default and keeps files on local disk.
2. A Python worker runs PaddleOCR. The API extracts candidate fields, flags disagreements and lets the owner check the source. Manual entry works offline. Optional Qwen extraction requires a separate service.
3. The owner confirms the facts and edits a template. The renderer uses structured data so model output cannot supply executable page code.
4. Publishing creates a local snapshot. Try sending a fictional inquiry through the published form, then check the owner's inbox. Edit the draft and reload the public page to verify that it stays unchanged until republished.

For a quick demo skip the worker, run `mvn spring-boot:run` in `backend` and follow step 3 below. Try “Cedar Bikes, bicycle repair, tune-ups and wheel building, hello@example.com”. Use synthetic inputs only.

This public edition uses simplified demo layouts and synthetic examples. The private design library and internal planning documents are excluded.

## Run locally

Requirements: Java 17+ and Maven; a Node version supported by Angular 22;
Python 3.11 for OCR. The web app and API work without the optional OCR worker:
the owner can supply and confirm details manually.

Run these in three terminals from the repository root:

```bash
# 1. Optional private CPU OCR worker (first inference downloads model weights).
cd worker
python3.11 -m venv .venv
.venv/bin/pip install -r requirements.txt
.venv/bin/uvicorn app:app --host 127.0.0.1 --port 8091
```

```bash
# 2. API; omit CAPTURA_OCR_ENABLED to use the manual fallback.
cd backend
CAPTURA_OCR_ENABLED=true mvn spring-boot:run
```

```bash
# 3. Angular development server.
cd frontend
npm ci
npm start
```

Open <http://127.0.0.1:4200>. The dev server proxies `/api` and `/s` to the
API. Captura has two stages:

1. **Scan your business.** Add notes or multiple JPG/PNG/WebP images, or take a
   photo on a supported mobile device. Review the extracted details, their
   sources, suggested names, and any conflicts before confirming them.
2. **Design and publish.** Choose a layout and color, edit the text, add or
   choose a logo and photos, and switch between desktop and mobile previews.
   The preview updates as you edit; changes are saved before publishing. Create
   an account and explicitly publish when ready. Public sites use `/s/{slug}`,
   and inquiries appear in the owner's inbox.

Publishing is local to this running installation; it does not deploy to the
internet. A published snapshot remains unchanged until the owner publishes
subsequent preview edits.

The development database and private files live under `backend/data/` by
default. An anonymous draft uses a random access capability held in the browser
session; after it is claimed, access requires the owner's account session.
Save a draft by claiming it through the publish/account flow. The `My projects`
entry provides access after signing in.

## Single-origin build

For a self-contained application process, build the Angular frontend first,
then bundle it into the Spring Boot jar:

```bash
cd frontend
npm ci
npm run build
cd ../backend
mvn -Pbundled-web package
java -jar target/captura-api-0.1.0.jar
```

The frontend, API, and published `/s/{slug}` pages are then served from the
same origin on port 8080. The OCR worker is still optional and must be running
separately with `CAPTURA_OCR_ENABLED=true` to scan images automatically.

`docker compose up --build` is also configured for a single-host setup with a
private OCR container and persistent named volumes. It binds the web port to
localhost by default. Model weights are downloaded on the first OCR request.
To serve outside the machine, deploy behind a correctly configured TLS reverse
proxy and domain after completing the launch work below. The Docker configuration
has not been exercised in this workspace because Docker is not installed.

## Models and configuration

The OCR worker uses the official PP-OCRv6 small detector and recognizer on CPU.
It keeps no model-generated code and returns text as untrusted input. The
application uses conservative rules to extract candidates and presents source
evidence and conflicts for owner confirmation. User-selected photos are used in
the site; cards and logos are never automatically published as photographs. A
selected logo can appear beside the business name.

All environment variables are documented in [.env.example](.env.example).
Spring reads environment variables directly; the example file is not loaded
automatically. With `CAPTURA_QWEN_ENABLED=true`, `CAPTURA_QWEN_URL` can point
to an explicitly configured **private**, OpenAI-compatible `/v1` gateway, with
the optional `CAPTURA_QWEN_KEY` and `CAPTURA_QWEN_MODEL`. It is used only as a
fallback when OCR is unavailable or empty; its output is validated and still
requires confirmation. No Qwen service or model weights are bundled, and
compatibility has not been benchmarked. Never point private uploads at a public
demo endpoint. `CAPTURA_IMAGE_GENERATION_ENABLED` is reserved and currently has
no image-generation implementation.

The local Apple Silicon test uses Paddle's native CPU engine. [Paddle's HPI
installation guide](https://www.paddleocr.ai/latest/en/version3.x/inference_deployment/local_inference/high_performance_inference.html) currently lists Linux x86-64 for its supported CPU
plugin; on a supported environment, install the official HPI dependencies and
set `CAPTURA_OCR_HPI=true` for the worker. HPI selects the backend; verify
whether ONNX Runtime is actually in use before reporting ONNX measurements.
Model weights downloaded by the worker are not yet pinned to immutable revisions.

## Verification

```bash
cd backend && mvn test
cd ../frontend && npm ci && npm test  # build and Chrome smoke test, requires python3 and Chrome
cd ..
worker/.venv/bin/python fixtures/generate.py
worker/.venv/bin/python fixtures/smoke_ocr.py   # requires both running services and OCR enabled
worker/.venv/bin/python fixtures/evaluate.py    # requires the worker; writes an ignored local report
```

The backend integration tests exercise source conflicts, private access, safe
uploads, confirmation, account ownership, snapshot publishing, escaped output,
inquiry capture, and unpublishing without model access. The synthetic OCR
dataset is a starting point, not a substitute for consented real-world cards,
accessibility review, or a quality benchmark.

On December 23, 2026 the OCR worker found all three expected fields (name, email and phone) on each of 30 generated cards. Median request time was 1.231 s and mean character error rate was 0.0002. This includes the first request with cached model files. It excludes the website preview, network upload from a user device and manual review.

## Before a public launch

This is a local MVP, not a production deployment. The local filesystem, H2
database, single-process job runner, and in-memory rate limiter need managed
storage, MySQL, a leased durable queue, and shared rate limits. Add TLS and
reverse-proxy configuration, backups, monitoring, secret management, email
verification and account recovery, data retention/deletion controls, security
and privacy review, accessibility testing, and model revision/license checks.
The current deterministic copy and templates are intentionally limited; broader
multimodal understanding, image generation, richer visual QA, and validated
real-world evaluation remain future work.
