# Claims API

A Java 17 and Spring Boot prototype for retrying a claim after a client timeout.
Run `mvn verify` and then `mvn spring-boot:run` with Maven 3.9 and JDK 17.

## Try a retry

Run this command twice in Bash.

```bash
curl -i http://localhost:8080/claims \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: 515641dc-c73b-4fc7-a871-3dfc2d6059ce' \
  -d '{"policyId":"P1","amountPaise":500}'
```

The first request returns 201. The second returns 200 with the same claim ID.
Change 500 to 501 with the same key to see 409. Use a fresh UUID for each
new claim. Amounts must be positive whole paise. Invalid input returns 400.

## Limits

Atomic insertion protects concurrent retries in one JVM. The map grows with
each new key and resets on restart. Different keys can create identical claims.
Use synthetic data locally. Before deployment, add authentication and persist
claims with a unique constraint on account and key across service instances.
