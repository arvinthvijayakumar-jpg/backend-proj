# Claims API

A Spring Boot service for submitting and reviewing insurance claims. A client
can safely repeat a request after a timeout. Two reviewers can race to decide
the same claim, but only one decision becomes final. Auditors can compare
live claim totals with events processed asynchronously through Kafka.

## Run locally

Use Docker Compose v2 and Python 3.9+ from the project root. On Windows use
`py` in place of `python3` if needed.

```sh
python3 scripts/setup.py
docker compose up -d --build
docker compose logs -f api
```

Wait for "Started ClaimsApplication", then press Ctrl+C to leave the log
viewer. Run `python3 scripts/demo.py` on an otherwise idle stack. It obtains
three tokens, checks denied access, races 24 submissions and 24 decisions,
then checks the claim history and the two corresponding Kafka events.
The outcome can vary. The demo leaves one synthetic claim in PostgreSQL.

The setup script creates random credentials in an ignored .env file. Run it
only once. Keep that file private and retain it with the database volume.
Use `docker compose down` to stop services and keep data. The Compose stack
exposes only the API on 127.0.0.1:8080. It creates a new PostgreSQL database.
Earlier SQLite files are untouched and their rows are not imported.

## Explore with Swagger UI

Open [Swagger UI](http://127.0.0.1:8080/swagger-ui/index.html) or the
[OpenAPI document](http://127.0.0.1:8080/v3/api-docs). Use POST /token with
a username below and its password value from .env. Paste the returned
access_token into **Authorize** without the Bearer prefix. Log out in the
dialog before switching roles. Tokens expire after 15 minutes.

| Username | Password variable | Allowed operations |
| --- | --- | --- |
| submitter | SUBMIT_PASSWORD | POST /claims and GET /claims/{id} for own claims |
| reviewer | REVIEW_PASSWORD | GET /claims/{id} and PUT /claims/{id}/decision |
| auditor | AUDIT_PASSWORD | GET /claims/{id}, GET /claims/{id}/history and GET /reports/summary |

1. Submit with a fresh UUID in the Idempotency-Key header and body
   `{"policyId":"DEMO","amountPaise":25000}` (₹250). Save the response ID.
2. Repeat with the same key and payload. Expect 200 and the same ID after
   the original 201. Changing the amount under that key returns 409.
3. As reviewer, submit `{"outcome":"APPROVED","reason":"Coverage verified"}`
   to the decision endpoint. A repeat is safe. A different reason or a
   change to REJECTED returns 409.
4. As auditor, inspect the two history entries and the summary. The summary
   groups counts and total paise by current status. Processed event counts
   can lag. Unpublished counts events awaiting broker acknowledgement.

A missing or invalid token returns 401. Insufficient permission returns 403.
A missing claim or another submitter's claim returns 404. Invalid request
bodies return 400. Amounts must be positive whole paise.

## Design and trade-offs

- Java 17, Spring JDBC and Flyway manage PostgreSQL 16. A unique constraint
  scopes retry keys to the submitter. Different keys can create equivalent
  claims. A conditional update changes only PENDING rows.
- The state change and audit entry share one database transaction. Only
  successful changes create events. The audit records actor, action and time.
  Database administrators can modify these rows.
- The event table doubles as a transactional outbox. A scheduled publisher
  sends event ID, claim ID and action to claims.lifecycle.v1 using the claim
  ID as key. It marks publication after acknowledgement. Failed sends remain
  eligible for retry. A crash can cause duplicate delivery. The reporting
  consumer uses event ID as its primary key to avoid counting a replay twice.
- To exercise recovery, stop Kafka with `docker compose stop kafka` after
  startup. Submit a claim in Swagger and check the unpublished count. Run
  `docker compose start kafka` and watch the count drain after reconnection.
- This is a single-broker local demo for synthetic data. It uses local
  accounts, HS256 tokens and plaintext container networking. Shared deployment
  needs managed identities, TLS, secret rotation, replicated infrastructure
  and operational monitoring.

## Verification

GitHub Actions runs `mvn verify` with an isolated PostgreSQL service, then
builds the Docker image and runs the full demo against a fresh Compose stack.
For standalone tests set SPRING_DATASOURCE_URL to a disposable PostgreSQL
database, SPRING_DATASOURCE_USERNAME to its owner and DB_PASSWORD to its
password. Tests run migrations and write rows. Kafka is disabled in MockMvc
tests and exercised separately in the Compose demo.
