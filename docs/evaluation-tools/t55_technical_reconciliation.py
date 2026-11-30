from pathlib import Path
import csv
import re
from t55_study_analysis import sign_test

docs = Path("docs")
checks = (docs / "md04-targeted-closure.md").read_text(encoding="utf-8")
rows = [line for line in checks.splitlines()
        if line.startswith("|") and "| PASS" in line]
assert len(rows) == 14

with (docs / "t55-performance/handset-mariadb-warm.csv").open(
        encoding="utf-8-sig", newline="") as f:
    warm = list(csv.DictReader(f))

assert len(warm) == 114
assert all(r["Outcome"] == "QUALIFIED" for r in warm)

measured = [r for r in warm if r["Cohort"] not in
            ("trace-check", "warmup")]
assert len(measured) == 90
assert all(float(r["ActionToDisplayMs"]) < 2000 for r in measured)

with (docs / "t55-performance/handset-mariadb-cold.csv").open(
        encoding="utf-8-sig", newline="") as f:
    cold = list(csv.DictReader(f))

assert len(cold) == 5
assert all(float(r["usable_home_ms"]) < 2000 for r in cold)

live = []
for name in ("t54-live-20261130-both.txt",
             "t54-live-remaining-20261130.txt"):
    content = (docs / name).read_bytes().decode("utf-8").replace("\x00", "")
    for line in content.splitlines():
        if line.startswith("T54_LIVE "):
            live.append(dict(re.findall(r"(\w+)=([\w.-]+)", line)))

assert len(live) == 8
fallback = [r for r in live if r["delivered"] == "RULE"]
assert len(fallback) == 4
assert all(r["fallback"] == "PASS" for r in fallback)

groq = {r["fixture"]: int(r["numerical"] == "PASS")
        for r in live if r["provider"] == "GROQ"
        and r["numerical"] in ("PASS", "FAIL")}

assert set(groq) == {
    "worker", "small-saver", "unemployed",
    "break-even", "cent-rounding"
}
assert sum(groq.values()) == 4

dry = (docs / "t54-provider-evaluation.md").read_text(encoding="utf-8")
assert "10 accepted simulated replies" in dry

# Canonical RULE baseline: all five exact-reference fixtures passed
# the retained dry verifier. Compare numerical pass, not preference.
comparison = sign_test([value - 1 for value in groq.values()])

assert comparison["ai_higher"] == 0
assert comparison["rule_higher"] == 1
assert comparison["ties"] == 4
assert comparison["p_two_sided"] == 1.0

report = """# T55 Independent Technical Evaluation

## Scope

Preliminary technical evaluation without human participants.
Uses retained real technical evidence and synthetic scoring tests.
No participant observations or academic survey results are claimed.

## Usability and accessibility

- Retained dependent-screen checks: 14/14 PASS.
- English/Sinhala TalkBack and larger-text checks documented.
- Navigation, refresh, rating feedback and focus recovery verified
  within the retained device/emulator scope.
- Physical rotation remains covered only by the approved emulator
  recreation alternative.
- SUS scoring: 3/3 automated tests passed.
- Study analysis: 6/6 automated tests passed.
- Actual participant SUS score: not measured.

## Performance

- 90/90 measured warm presentations below 2000 ms.
- 5/5 cold usable Home presentations below 2000 ms.
- 114/114 total warm-cohort rows qualified.
- Historical Records cohort retained separately.

## Objective advice comparison

Five matched synthetic financial fixtures:
- Canonical RULE numerical reference: 5/5.
- Actual Groq numerical reply acceptance: 4/5.
- Paired numerical outcomes: four ties, one RULE advantage.
- Exact two-sided sign test: p = 1.0.
- All observed failed or rejected deliveries: RULE fallback 4/4.

This small technical comparison does not establish superiority,
participant preference, relevance or helpfulness. Gemini had
no assessable live reply. No new provider requests were made.

## Disposition

Preliminary independent technical evaluation complete.
Genuine participant SUS and paired advice ratings remain
unmeasured and require separately documented academic acceptance.
Final integration and human review remain pending.
"""

(docs / "t55-independent-evaluation.md").write_text(
    report, encoding="utf-8")

print(report)
print("T55_TECHNICAL_EVALUATION=PASS")
