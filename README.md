# Don't Get Fooled — Backend

API for **Don't Get Fooled**, a platform where insiders explain how ordinary people in India get misled by scammers, companies and systems.

Kotlin · Spring Boot 3.5 · PostgreSQL · Flyway · Claude API (optional)

## Website

Server-rendered pages (Thymeleaf), so Google can index every post:

| Page | Path |
| --- | --- |
| Home with the "Is this message a scam?" checker + latest posts | `/` |
| Post page with WhatsApp share button and votes | `/posts/{id}` |
| Category pages | `/category/{slug}` (e.g. `online-scams`, `housing`, `money`) |
| Write a post | `/write` |
| About and content rules | `/about` |
| Sitemap / robots | `/sitemap.xml`, `/robots.txt` |

## API

| Feature | Endpoint |
| --- | --- |
| Submit a post (AI-checked before going live) | `POST /api/posts` |
| List published posts, filter by category | `GET /api/posts?category=ONLINE_SCAMS&page=0&size=20` |
| Read one post | `GET /api/posts/{id}` |
| "This helped me" / "I've seen this too" | `POST /api/posts/{id}/votes` `{"type":"HELPED" \| "SEEN_TOO"}` |
| **"Is this a scam?" checker** (rate-limited per IP) | `POST /api/scam-check` `{"message":"..."}` |
| Moderator queue / approve / reject | `GET /api/admin/posts/review-queue`, `POST /api/admin/posts/{id}/approve`, `POST /api/admin/posts/{id}/reject` (header `X-Admin-Key`) |
| Health check | `GET /actuator/health` |

### How a post is reviewed

1. The AI reviews the post: checks claims against the FACT / EXPERIENCE / OPINION label, flags named accusations, and writes a summary and WhatsApp-card points.
2. Fixed platform rules can only make the decision **stricter**:
   - `FACT` with no source link → `NEEDS_CHANGES`
   - `GOVERNMENT` category → always `PENDING_REVIEW` (a moderator approves it)
3. Result: `PUBLISHED`, `NEEDS_CHANGES` (writer gets notes), or `PENDING_REVIEW`.

If the AI call fails, posts go to human review and the scam checker falls back to keyword rules. Nothing is published unchecked.

## Run locally

```bash
cp .env.example .env            # set ADMIN_KEY at least
docker compose up -d            # local Postgres
set -a; source .env; set +a
./gradlew bootRun
```

Try the scam checker:

```bash
curl -s localhost:8080/api/scam-check -H 'Content-Type: application/json' \
  -d '{"message":"Your KYC is expired, account will be blocked today. Click the link to update"}'
```

Submit a post:

```bash
curl -s localhost:8080/api/posts -H 'Content-Type: application/json' -d '{
  "title": "How fake KYC update calls empty your account",
  "category": "ONLINE_SCAMS",
  "claimLabel": "EXPERIENCE",
  "language": "en",
  "theTrick": "A caller says your KYC has expired and sends a link to update it.",
  "whyItWorks": "Fear of a blocked account makes people act fast.",
  "protectionSteps": ["Never update KYC through links", "Call your bank'"'"'s official number"],
  "writerBadge": "Bank employee, 8 yrs"
}'
```

### Use Claude for the AI checks

```bash
export AI_PROVIDER=anthropic
export ANTHROPIC_API_KEY=sk-ant-...
```

`ANTHROPIC_MODEL` defaults to `claude-haiku-5-5` (cheap and fast). Without a key, `AI_PROVIDER=rule-based` works with no external calls.

## Tests

```bash
./gradlew test
```

Integration tests start a real Postgres with Testcontainers, so Docker must be running. CI runs them on every push (`.github/workflows/ci.yml`).

## Free database for production

Any hosted Postgres works: set `DATABASE_URL` (JDBC form), `DATABASE_USER`, `DATABASE_PASSWORD`. Good free options:

- **Neon**: serverless Postgres, scales to zero when idle, no credit card. Best fit to start.
- **Supabase**: Postgres plus auth and storage; free projects pause after a week without activity.

Pick a region close to India (e.g. Singapore or Mumbai if offered). The connection pool is capped at 5 to stay within free-tier connection limits.

## Deploy

Step-by-step free setup with Neon + Render: **[DEPLOY.md](DEPLOY.md)**. `render.yaml` is a ready Render Blueprint; the `Dockerfile` works on any container host.

## Not built yet (next steps)

- Writer accounts with phone OTP login
- Hindi / Punjabi translation of posts
- Share-card PNG rendering (WhatsApp share text link works already)
- "I've seen this too" trend grouping
- Postgres full-text search (currently simple keyword match)
- Rate limiting on votes; Redis-backed limits for multiple instances
