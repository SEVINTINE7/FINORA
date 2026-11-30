"""Offline, de-identified FINORA trial analysis."""
import csv
import json
import math
import re
import sys
from statistics import mean, median
from sus_scoring import score_sus

DIMENSIONS = ("relevance", "clarity", "helpfulness")
QUESTIONS = tuple(f"q{i}" for i in range(1, 11))
FIRST = tuple(f"first_{d}" for d in DIMENSIONS)
SECOND = tuple(f"second_{d}" for d in DIMENSIONS)
FIELDS = ("participant_code", "order", *FIRST, *SECOND,
          "health_agreement", *QUESTIONS)


def rating(value):
    if value == "":
        return None
    if value not in ("1", "2", "3", "4", "5"):
        raise ValueError("Invalid rating")
    return int(value)


def stats(values):
    return {
        "n": len(values),
        "mean": mean(values) if values else None,
        "median": median(values) if values else None,
        "min": min(values) if values else None,
        "max": max(values) if values else None,
    }


def sign_test(differences):
    positive = sum(x > 0 for x in differences)
    negative = sum(x < 0 for x in differences)
    n = positive + negative
    p = None if not n else min(
        1.0, 2 * sum(math.comb(n, k)
                     for k in range(min(positive, negative) + 1)) / 2**n)
    return {"ai_higher": positive, "rule_higher": negative,
            "ties": len(differences) - n, "p_two_sided": p}


def analyze(rows):
    seen, sus, agreement, differences = set(), [], [], []
    ai = {d: [] for d in DIMENSIONS}
    rule = {d: [] for d in DIMENSIONS}
    for row in rows:
        if set(row) != set(FIELDS):
            raise ValueError("Unexpected columns")
        code = row["participant_code"]
        if not re.fullmatch(r"[0-9a-fA-F]{16}", code) or code in seen:
            raise ValueError("Invalid or duplicate participant code")
        seen.add(code)
        score = score_sus([rating(row[q]) for q in QUESTIONS])
        if score is not None:
            sus.append(float(score))
        health = rating(row["health_agreement"])
        if health is not None:
            agreement.append(health)
        a = [rating(row[k]) for k in FIRST]
        b = [rating(row[k]) for k in SECOND]
        order = row["order"]
        if order not in ("", "AI_RULE", "RULE_AI"):
            raise ValueError("Invalid assignment")
        if not order:
            if any(v is not None for v in a + b):
                raise ValueError("Missing assignment")
            continue
        if None in a + b:
            continue
        av, rv = (a, b) if order == "AI_RULE" else (b, a)
        differences.append(sum(av) - sum(rv))
        for i, d in enumerate(DIMENSIONS):
            ai[d].append(av[i])
            rule[d].append(rv[i])

    return {
        "participants": len(seen),
        "sus": stats(sus),
        "sus_excluded": len(seen) - len(sus),
        "health_agreement": stats(agreement),
        "complete_pairs": len(differences),
        "pair_excluded": len(seen) - len(differences),
        "ai": {d: stats(ai[d]) for d in DIMENSIONS},
        "rule": {d: stats(rule[d]) for d in DIMENSIONS},
        "paired_sign_test": sign_test(differences),
    }


if __name__ == "__main__":
    with open(sys.argv[1], encoding="utf-8-sig", newline="") as stream:
        reader = csv.DictReader(stream)
        if tuple(reader.fieldnames or ()) != FIELDS:
            raise ValueError("Unexpected CSV header")
        print(json.dumps(analyze(reader), indent=2))