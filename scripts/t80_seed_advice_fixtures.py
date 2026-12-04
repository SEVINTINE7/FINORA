"""T80 emulator check: seed three disposable synthetic USER accounts through a local dev API.

  coach  - four months of records; Shopping above its usual in the target month -> CUT_WANTS focus, SET_BUDGET button
  goal   - a goal far behind its pace -> GOAL_PLAN focus, GOAL_TRANSFER button
  low    - three records in the target month -> low data (BUILD_RECORDING_HABIT, no button)

The target month is the month before today (Asia/Colombo); history is the three months before it. Every amount is
invented. Emails are random @example.invalid addresses; passwords are random and written only to the credentials
file given as the first argument (one "email\\npassword" pair per account, in the order above). Nothing secret is
printed. Usage: python -I scripts/t80_seed_advice_fixtures.py <credentials-file> [api-base]
"""
import datetime as dt
import json
import secrets
import sys
import urllib.error
import urllib.request
from zoneinfo import ZoneInfo

BASE = (sys.argv[2] if len(sys.argv) > 2 else "http://127.0.0.1:8080").rstrip("/")


def call(method, path, body=None, token=None):
    data = None if body is None else json.dumps(body).encode()
    request = urllib.request.Request(BASE + path, data=data, method=method)
    request.add_header("Content-Type", "application/json")
    if token:
        request.add_header("Authorization", "Bearer " + token)
    try:
        with urllib.request.urlopen(request, timeout=60) as response:
            raw = response.read()
            return json.loads(raw) if raw else None
    except urllib.error.HTTPError as failure:
        raise SystemExit(f"{method} {path} -> {failure.code} {failure.read()[:300]!r}")


def month_add(month, n):
    y, m = divmod(month.year * 12 + month.month - 1 + n, 12)
    return dt.date(y, m + 1, 1)


def user(kind):
    email = f"finora-t80-{kind}-{secrets.token_hex(4)}@example.invalid"
    password = "T80" + secrets.token_urlsafe(18) + "9a"
    call("POST", "/api/v1/auth/register", {"email": email, "password": password, "fullName": "T80 synthetic " + kind,
                                          "language": "EN", "over18": True, "consentVersion": "1.0"})
    token = call("POST", "/api/v1/auth/login", {"email": email, "password": password})["accessToken"]
    account = call("POST", "/api/v1/accounts", {"name": "Wallet", "type": "CASH", "openingBalance": "0.00"}, token)["id"]
    categories = {c["name"]: c["id"] for c in call("GET", "/api/v1/categories", token=token)}
    return email, password, token, account, categories


def record(session, month, day, category, amount, kind="EXPENSE"):
    _, _, token, account, categories = session
    call("POST", "/api/v1/transactions", {"accountId": account, "categoryId": categories[category], "type": kind,
                                         "amount": f"{amount:.2f}", "txnDate": month.replace(day=day).isoformat()},
         token)


def reserve(session, month, amount):
    last = month_add(month, 1) - dt.timedelta(days=1)
    call("PUT", f"/api/v1/score-inputs/{month:%Y-%m}",
         {"emergencyReserve": f"{amount:.2f}", "reserveAsOf": last.isoformat()}, session[2])


def main():
    today = dt.datetime.now(ZoneInfo("Asia/Colombo")).date()
    target = month_add(today.replace(day=1), -1)
    history = [month_add(target, -3), month_add(target, -2), month_add(target, -1)]

    coach = user("coach")
    for i, month in enumerate(history + [target]):
        record(coach, month, 2, "Rent", 30000)
        for day in (5, 12, 18, 26):
            record(coach, month, day, "Food", 3000)
        for day in (8, 20):
            record(coach, month, day, "Transport", 2500)
        for day in (3, 9):
            record(coach, month, day, "Food delivery", 800)
        record(coach, month, 14, "Entertainment", 2000)
        shopping = (4500, 5000, 5500, 8000)[i]
        record(coach, month, 6, "Shopping", shopping // 2)
        record(coach, month, 16, "Shopping", shopping - shopping // 2)
        record(coach, month, 25, "Salary", 120000, "INCOME")
    reserve(coach, target, 400000)

    goal = user("goal")
    for month in history + [target]:
        record(goal, month, 2, "Rent", 25000)
        for day in (5, 12, 18, 26):
            record(goal, month, day, "Food", 3000)
        for day in (8, 20):
            record(goal, month, day, "Transport", 2000)
        record(goal, month, 14, "Entertainment", 1500)
        record(goal, month, 22, "Mobile/Internet", 1500)
        record(goal, month, 25, "Salary", 80000, "INCOME")
    reserve(goal, target, 300000)
    laptop = call("POST", "/api/v1/goals", {"name": "Laptop for study", "targetAmount": "300000.00",
                                           "targetDate": month_add(target, 8).isoformat()}, goal[2])["id"]
    for month in history[1:]:
        call("POST", f"/api/v1/goals/{laptop}/contributions",
             {"amount": "2000.00", "date": month.replace(day=26).isoformat()}, goal[2])

    low = user("low")
    for day, category, amount in ((4, "Food", 1500), (9, "Transport", 800), (15, "Shopping", 2500)):
        record(low, target, day, category, amount)

    with open(sys.argv[1], "w", encoding="utf-8", newline="\n") as out:
        for session in (coach, goal, low):
            out.write(session[0] + "\n" + session[1] + "\n")

    # Read back what each account's advice is (no secrets printed).
    for name, session, goal_id in (("coach", coach, None), ("goal", goal, laptop), ("low", low, None)):
        query = f"/api/v1/advice?month={target:%Y-%m}&mode=V1" + (f"&goalId={goal_id}" if goal_id else "")
        advice = call("GET", query, token=session[2])
        print(name, json.dumps({k: advice.get(k) for k in ("month", "kind", "dataThrough", "focus", "source")}),
              [i["actionId"] for i in advice["items"]])
    current = call("GET", f"/api/v1/advice?month={today:%Y-%m}&mode=V1", token=coach[2])
    print("coach current", json.dumps({k: current.get(k) for k in ("month", "kind", "checkInFrom", "items")}))


if __name__ == "__main__":
    main()
