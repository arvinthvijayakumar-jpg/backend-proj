"""Create local secrets once. Never overwrite an existing database password."""
import os
import secrets

with os.fdopen(os.open(".env", os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600), "w") as env:
    for key in ("DB_PASSWORD", "JWT_SECRET", "SUBMIT_PASSWORD", "REVIEW_PASSWORD", "AUDIT_PASSWORD"):
        print(key, secrets.token_hex(32), sep="=", file=env)
