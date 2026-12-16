# Claims API · Java 17 / Spring Boot / SQLite

A client sends a claim and loses its connection before receiving a response.
Can it retry without creating a second claim? What if two reviewers then make
different decisions at the same time? This local prototype handles both cases.

## Run the demo

Use JDK 17, Maven 3.9 and Python 3.9+. From the repository root run

```sh
mvn verify
mvn spring-boot:run
```

In a second terminal run `python scripts/demo.py`. The script sends 24
submissions with one fresh key, then races 24 distinct decisions. It checks
that exactly one claim is created and a single decision survives. Either
outcome may win. Copy the printed claim ID, restart the application from
the same directory and try `curl http://127.0.0.1:8080/claims/ID`, replacing
ID with the printed UUID. The record should still be there.

## API walkthrough (Bash)

```bash
base=http://127.0.0.1:8080/claims
curl -i "$base" \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: 515641dc-c73b-4fc7-a871-3dfc2d6059ce' \
  -d '{"policyId":"P1","amountPaise":500}'

# Paste the id from the response
read -r id
curl -i -X PUT "$base/$id/decision" -H 'Content-Type: application/json' \
  -d '{"outcome":"APPROVED","reason":"Coverage verified"}'
curl -i "$base/$id"
```

| Request | Expected behavior |
| --- | --- |
| POST /claims | New UUID key returns 201 and Location. Same input and key returns 200 with current state. Changed input returns 409. |
| GET /claims/{id} | Returns the claim and UTC timestamps or 404 for an unknown UUID. |
| PUT /claims/{id}/decision | PENDING becomes APPROVED or REJECTED. Exact repeats return 200. Changing the outcome or reason returns 409. Unknown IDs return 404. |

Use positive integer paise (500 means ₹5), a nonblank policy ID up to 80
characters and a nonblank decision reason up to 500 characters. Invalid
requests return 400. Generate a new key per logical submission. Different
keys can create identical claims.

## Why the database owns concurrency

The unique request key and conditional insert prevent two requests from
both creating a row. Reviewers write only while the row is PENDING. The
decision, reason and timestamp change together in one SQL statement.
The API then reads the stored state to distinguish a retry from a conflict.
This works because submission fields are immutable, decisions are final
and the API does not delete records.

SQLite keeps setup small and serializes writes. A busy database may time
out after five seconds. Retry submissions with their original key.
The local claims.db file is ignored by Git. Tests use a separate in-memory
database. Use synthetic data only. The server binds to loopback and has
no authentication. Before shared deployment, add reviewer authorization,
scope keys by tenant and define a data retention policy.
