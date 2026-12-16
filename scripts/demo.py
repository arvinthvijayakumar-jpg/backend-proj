"""Run with Python 3.9+ against a local Compose stack."""
from concurrent.futures import ThreadPoolExecutor
from json import dumps, load
from pathlib import Path
from time import sleep
from urllib.error import HTTPError
from urllib.request import Request, urlopen
from uuid import uuid4

BASE = "http://127.0.0.1:8080"
KEY = str(uuid4())
env = dict(line.split("=", 1) for line in Path(".env").read_text().splitlines() if "=" in line)


def call(method, path, token=None, body=None):
    headers = {"Content-Type": "application/json", "Idempotency-Key": KEY}
    if token:
        headers["Authorization"] = "Bearer " + token
    data = dumps(body).encode() if body else None
    request = Request(BASE + path, data, headers, method=method)
    try:
        with urlopen(request, timeout=15) as response:
            return response.status, load(response)
    except HTTPError as error:
        if error.code not in (401, 403, 409):
            raise
        return error.code, None


def login(name, key):
    return call("POST", "/token", body={"username": name, "password": env[key]})[1]["access_token"]


submitter = login("submitter", "SUBMIT_PASSWORD")
reviewer = login("reviewer", "REVIEW_PASSWORD")
auditor = login("auditor", "AUDIT_PASSWORD")
report = "/reports/summary"
assert call("GET", report)[0] == 401
assert call("GET", report, submitter)[0] == 403
assert "/claims" in call("GET", "/v3/api-docs")[1]["paths"]


def counts():
    return {r["action"]: r["events"] for r in call("GET", report, auditor)[1]["processed"]}


before = counts()


def submit(_):
    return call("POST", "/claims", submitter, {"policyId": "DEMO", "amountPaise": 25000})


with ThreadPoolExecutor(max_workers=8) as pool:
    results = list(pool.map(submit, range(24)))
    assert sorted(code for code, _ in results) == [200] * 23 + [201], results
    ids = {claim["id"] for _, claim in results}
    assert len(ids) == 1
    path = "/claims/" + ids.pop()
    print("24 submissions created one claim", path)
    assert call("POST", "/claims", submitter, {"policyId": "DEMO", "amountPaise": 1})[0] == 409

    def review(i):
        outcome = "APPROVED" if i % 2 else "REJECTED"
        return call("PUT", path + "/decision", reviewer, {"outcome": outcome, "reason": f"Review {i}"})

    decisions = list(pool.map(review, range(24)))
    assert sorted(code for code, _ in decisions) == [200] + [409] * 23, decisions
    winner, = [claim for code, claim in decisions if code == 200]
    assert call("GET", path, submitter) == (200, winner)
    assert submit(None) == (200, winner)

expected = before.copy()
for action in ("SUBMITTED", winner["status"]):
    expected[action] = expected.get(action, 0) + 1
for _ in range(60):
    history = call("GET", path + "/history", auditor)[1]
    if counts() == expected and all(e["published_at"] for e in history):
        break
    sleep(1)
else:
    raise RuntimeError("Event counts did not converge. Check Kafka and concurrent traffic.")
assert [e["action"] for e in history] == ["SUBMITTED", winner["status"]]
assert [e["actor"] for e in history] == ["submitter", "reviewer"]
print(dumps(call("GET", report, auditor)[1], indent=2))
