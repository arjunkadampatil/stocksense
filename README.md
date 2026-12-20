# StockSense

**Inventory and order management for small manufacturers and shops.** It tracks stock across several stores in an append-only ledger. Purchase and sales orders move stock automatically, and low-stock alerts fire before you run out.

[![CI](https://github.com/arjunkadampatil/stocksense/actions/workflows/ci.yml/badge.svg)](https://github.com/arjunkadampatil/stocksense/actions/workflows/ci.yml)
![Java 21](https://img.shields.io/badge/Java-21-orange)
![Spring Boot 3.5](https://img.shields.io/badge/Spring%20Boot-3.5-6DB33F)
![React 19](https://img.shields.io/badge/React-19-61DAFB)
![License: MIT](https://img.shields.io/badge/License-MIT-blue)

**Live demo:** https://stocksense-arjunkadam.vercel.app. Pick a role on the sign-in page; the password for all three is `Demo@1234`.
**API docs (Swagger):** https://stocksense-api-74wg.onrender.com/api/docs

> The API runs on Render's free tier, which sleeps when idle. The first request after a quiet spell takes up to a minute while it wakes; the sign-in page tells you when that is happening.

![Overview dashboard](docs/screenshots/overview.png)

## Why

I visited metal-fabrication workshops in Lucknow and Kanpur that keep their stock in Tally and spreadsheets. The same problems came up every time:

- nobody knows what is actually in the yard versus the main store;
- a sheet "goes missing" and no one can say when;
- an order gets promised to a customer with stock that another order already took.

StockSense is a backend built around those problems:

- every change to stock is a ledger entry that can't be edited;
- stock can never go negative, even with many people working at once;
- a sales order reserves its stock before it ships.

## Features

- **Products, categories, suppliers, stores (warehouses).** Products have a SKU, a unit (pcs, kg, m, sheet, length…), a cost and a reorder level. CSV import and export: import is all-or-nothing and reports errors per line.
- **Stock movements.** IN, OUT, TRANSFER and ADJUSTMENT go into an **immutable ledger**. A database trigger rejects `UPDATE`, `DELETE` and `TRUNCATE` on it. Each product's ledger shows the running balance.
- **No negative stock, safe under concurrency.** Stock-level rows are locked with `SELECT … FOR UPDATE` in a fixed key order, so concurrent movements can't oversell and can't deadlock. The concurrency test below proves it.
- **Purchase orders:** draft → ordered → received. Receiving books one IN movement per line.
- **Sales orders:** draft → reserved → shipped. Reserving holds stock; shipping books OUT movements and consumes the reservation; cancelling releases it.
- **Low-stock alerts.** A scheduled scan raises an in-app alert and notifies managers through a pluggable `EmailSender`. The default sender only logs, so no real email is sent. Alerts close themselves once the product is restocked.
- **Audit log** of sign-ins, product edits, order steps and stock adjustments.
- **Dashboard:** stock value, low-stock count, open orders, top movers, a 30-day in/out chart and value by category.
- **Security.** JWT access tokens (15 min) and rotating refresh tokens (7 days):
  - the refresh token lives only in an HttpOnly, SameSite=Strict cookie;
  - presenting an already-rotated refresh token revokes the whole token family;
  - roles are checked per method.
- **API conventions:** RFC 7807 `application/problem+json` errors with a machine-readable `code`; pagination, sorting and filtering; optimistic locking (`version`) on edits; OpenAPI docs.

### Roles

| | Admin | Manager | Staff |
|---|:-:|:-:|:-:|
| View everything (products, ledger, orders, alerts, dashboard) | ✓ | ✓ | ✓ |
| Record IN / OUT / TRANSFER | ✓ | ✓ | ✓ |
| Receive purchase orders, ship sales orders | ✓ | ✓ | ✓ |
| Record ADJUSTMENT | ✓ | ✓ | |
| Create and edit products, CSV import | ✓ | ✓ | |
| Create, place, reserve and cancel orders | ✓ | ✓ | |
| Run the alert scan now, stock reconciliation | ✓ | ✓ | |
| Archive and restore products, add stores | ✓ | | |
| Audit log, user list | ✓ | | |

## Screenshots

| | |
|---|---|
| ![Sign in with one-click demo roles](docs/screenshots/login.png) | ![Dark mode](docs/screenshots/overview-dark.png) |
| ![Product with stock by store and the movement ledger](docs/screenshots/product-detail.png) | ![Sales order with reserved stock](docs/screenshots/sales-order.png) |
| ![Recording a movement](docs/screenshots/record-movement.png) | ![Low-stock alerts](docs/screenshots/alerts.png) |

<p>
  <img src="docs/screenshots/mobile-overview.png" alt="Overview at 360 px" width="240">
  <img src="docs/screenshots/mobile-products-dark.png" alt="Products at 360 px, dark mode" width="240">
</p>

## Architecture

```
 Browser ──► Vercel (React SPA) ──/api/* rewrite──► Render (Spring Boot, Docker) ──► Neon (PostgreSQL)
                                                     │  Caffeine cache (dashboard, reference data)
                                                     │  @Scheduled low-stock scan → notifications table + EmailSender
```

Because Vercel proxies `/api`, the dashboard and the API share one origin. That keeps the refresh cookie `SameSite=Strict` and removes the need for CORS.

| Layer | Choices |
|---|---|
| API | Java 21, Spring Boot 3.5, Spring Data JPA (Hibernate 6.6), Flyway, Bean Validation, MapStruct, Spring Security OAuth2 resource server (HS256 JWT), springdoc-openapi, Caffeine, Actuator |
| Database | PostgreSQL 17. CHECK constraints keep stock ≥ reserved ≥ 0; a trigger keeps the ledger append-only; the alert table has a partial unique index |
| Web | React 19, TypeScript, Vite, Tailwind CSS 4, React Router, Recharts |
| Tests | JUnit 5, Mockito, Testcontainers (real Postgres), JaCoCo gate; Vitest + Testing Library; Playwright in Chrome |

```
api/   Spring Boot service (src/main/java/dev/arjunkadam/stocksense/{auth,catalog,stock,orders,alerts,audit,dashboard,seed})
web/   React dashboard
docs/  screenshots
```

### How stock stays correct

- `stock_movements` is the source of truth. `stock_levels(product, store)` holds on-hand and reserved quantities and is updated **in the same transaction** as the ledger row.
- Each movement first ensures the level rows exist (`INSERT … ON CONFLICT DO NOTHING`), then locks them with `SELECT … FOR UPDATE` in ascending (product, store) order. A transfer between two stores and its reverse therefore always lock in the same order and can't deadlock.
- An OUT checks *available* stock (on hand − reserved), so stock promised to a sales order can't be issued to someone else.
- `GET /api/stock/reconciliation` recomputes every level from the ledger and lists any disagreement. The demo seeder runs it after seeding and refuses to start if anything is off.

**Concurrency test** (`StockConcurrencyIT`, real Postgres via Testcontainers):

| Scenario | Result with locking | Same test with the lock removed |
|---|---|---|
| 40 parallel OUTs of 1 against 10 in stock | exactly 10 succeed, stock 0 | 19 succeed: oversold |
| Reservations and OUTs racing for 20 units | exactly 20 succeed | 30 succeed |
| Opposing multi-product transfers | no deadlock, totals conserved | stock lost |
| The same PO received twice at once | booked once | — |

## Numbers

All measured locally on the commit this README describes.

- **Tests:**
  - API: 63 tests, unit plus integration against real PostgreSQL. JaCoCo line coverage **95.9%**, branch **83.4%**; the build fails below 80% line or 70% branch.
  - Web: 17 Vitest unit tests.
  - End to end: 12 Playwright tests in Chrome, each run at desktop size and at **360 px**. They sign in as every role and open every page, create a movement, check that over-issuing is refused, and run a PO and an SO through their whole flow, failing on any console or page error.
- **Lighthouse** on the production build (Lighthouse 12):

  | Page | Mobile perf | Desktop perf | Accessibility | Best practices | SEO |
  |---|---|---|---|---|---|
  | Sign-in | 99 | 100 | 100 | 100 | 100 |
  | Overview (signed in) | 89–94, median 90 over 5 runs | 100 | 100 | 100 | 100 |

  Recharts is loaded after the KPI tiles so they paint first.
- **Cold start on the free tier.** The Docker image was run limited to 512 MB and 0.1 CPU, against a seeded database:
  - healthy in about **47 s** with a class-data-sharing (CDS) archive built into the image, versus 85 s without it;
  - about **194 MiB** resident.

  JVM flags: `-Xmx300m -XX:+UseSerialGC -XX:TieredStopAtLevel=1`, plus a CDS archive made by a training run at image build.
- **Demo seed:** 81 products, 3 stores, 774 ledger movements, 20 purchase orders and 128 sales orders covering 90 days, generated in about 1 s on first start.

## Run it locally

You need Java 21, Node 22 and Docker.

```bash
# 1. PostgreSQL
docker run -d --name stocksense-pg -p 5432:5432 \
  -e POSTGRES_USER=stocksense -e POSTGRES_PASSWORD=stocksense -e POSTGRES_DB=stocksense postgres:17-alpine

# 2. API on :8080. The dev profile uses a local JWT secret and plain-http cookies; it seeds demo data on first start.
cd api
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev

# 3. Dashboard on :5173, proxying /api to :8080
cd web
npm ci
npm run dev
```

Then:

- open http://localhost:5173 and pick a demo role;
- read the API docs at http://localhost:8080/api/docs.

### Tests

```bash
cd api && ./mvnw verify            # unit + Testcontainers integration tests + coverage gate (needs Docker)
cd web && npm run lint && npm run typecheck && npm test
cd web && npm run build && npx playwright test   # needs the API running with demo data; uses installed Chrome
```

### Try the API with curl

```bash
TOKEN=$(curl -s -X POST localhost:8080/api/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"manager@stocksense.demo","password":"Demo@1234"}' | jq -r .accessToken)

curl -s "localhost:8080/api/products?lowStock=true&sort=sku" -H "Authorization: Bearer $TOKEN" | jq '.content[] | {sku, available}'

# Asking for more than is available is refused with a problem+json body
curl -s -X POST localhost:8080/api/movements -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"type":"OUT","productId":1,"fromWarehouseId":1,"quantity":99999}' | jq
```

## Deploying

The API runs on Render (Docker, free plan, Singapore), the database on Neon (free) and the dashboard on Vercel. [`render.yaml`](render.yaml) describes the API service; [`web/vercel.json`](web/vercel.json) rewrites `/api/*` to it.

| Where | Variable | Value |
|---|---|---|
| Render | `DATABASE_URL` | Neon connection string, as Neon shows it (`postgresql://…?sslmode=require`) |
| Render | `JWT_SECRET` | generated by Render from `render.yaml` (32+ characters) |
| Render | `COOKIE_SECURE` | `true` (default) |
| Render | `DEMO_SEED` | `true` seeds the demo shop on the first start against an empty database |
| Vercel | — | none; root directory `web`, framework Vite |

Optional: `JWT_ACCESS_TTL` (15m), `JWT_REFRESH_TTL` (7d), `LOW_STOCK_CRON` (every 15 min), `DB_POOL_SIZE` (5). See [`.env.example`](.env.example).

## Known trade-offs

- **The demo is public and shared.** Anyone can change its data. Re-create the Neon database to reset it; the seeder runs again on an empty database.
- **Refresh rotation and several tabs.** Two tabs that refresh at the same moment can present the same refresh token. The second presentation looks like token theft, so both tabs get signed out. In a single tab, concurrent refreshes share one request.
- **Free-tier cold starts** are about a minute. The service is sized for 512 MB: serial GC, a capped heap and a CDS archive.
- **Email is a seam, not a feature.** Alerts are stored in-app and logged. A real `EmailSender` bean (SMTP or an email API) replaces the logging one without other changes.

## Team & Credits

- Solo project by **Arjun Kadam**.
- The problem comes from visits to metal-fabrication workshops in Lucknow and Kanpur. The demo shop, its suppliers, customers, people and numbers are all fictional; supplier emails use the reserved `.example` domain.

## License

[MIT](LICENSE)
