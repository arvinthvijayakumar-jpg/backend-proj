"""Run against the local Spring service using Python 3.9+."""
from concurrent.futures import ThreadPoolExecutor
from json import dumps, load
from urllib.error import HTTPError
from urllib.request import Request, urlopen
from uuid import uuid4

BASE = "http://127.0.0.1:8080/claims"
KEY = str(uuid4())


def call(method, path="", body=None):
    headers = {"Content-Type": "application/json", "Idempotency-Key": KEY}
    data = dumps(body).encode() if body else None
    request = Request(BASE + path, data, headers, method=method)
    try:
        with urlopen(request, timeout=15) as response:
            return response.status, load(response)
    except HTTPError as error:
        if error.code != 409:
            raise
        return error.code, None


def submit(_):
    return call("POST", body={"policyId": "DEMO", "amountPaise": 25000})


with ThreadPoolExecutor(max_workers=8) as pool:
    results = list(pool.map(submit, range(24)))
    assert sorted(code for code, _ in results) == [200] * 23 + [201], results
    ids = {claim["id"] for _, claim in results}
    assert len(ids) == 1
    path = "/" + ids.pop()
    print("24 submissions created one claim", path)
    assert call("POST", body={"policyId": "DEMO", "amountPaise": 1})[0] == 409

    def review(i):
        outcome = "APPROVED" if i % 2 else "REJECTED"
        return call("PUT", path + "/decision", {"outcome": outcome, "reason": f"Review {i}"})

    decisions = list(pool.map(review, range(24)))
    assert sorted(code for code, _ in decisions) == [200] + [409] * 23, decisions
    winner, = [claim for code, claim in decisions if code == 200]
    assert call("GET", path) == (200, winner)
    assert submit(None) == (200, winner)
    print("One final decision survived 23 competing updates and a retry")
    print(dumps(winner, indent=2))
