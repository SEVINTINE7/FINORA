import unittest
from t55_study_analysis import FIELDS, analyze, sign_test


def fixture(code, order="AI_RULE"):
    row = dict.fromkeys(FIELDS, "")
    row.update(participant_code=code, order=order)
    for key in FIELDS:
        if key.startswith("first_"):
            row[key] = "5"
        elif key.startswith("second_"):
            row[key] = "2"
        elif key.startswith("q"):
            row[key] = "5" if int(key[1:]) % 2 else "1"
    row["health_agreement"] = "4"
    return row


class StudyTests(unittest.TestCase):
    def test_order(self):
        a = fixture("0000000000000001")
        b = fixture("0000000000000002", "RULE_AI")
        r = analyze([a, b])
        self.assertEqual(r["sus"]["mean"], 100)
        self.assertEqual(r["paired_sign_test"]["ai_higher"], 1)
        self.assertEqual(r["paired_sign_test"]["rule_higher"], 1)

    def test_exact_sign(self):
        self.assertEqual(sign_test([1]*5)["p_two_sided"], 0.0625)
        self.assertIsNone(sign_test([0, 0])["p_two_sided"])

    def test_incomplete(self):
        a = fixture("0000000000000001")
        a["first_clarity"] = ""
        a["q1"] = ""
        r = analyze([a])
        self.assertEqual(r["complete_pairs"], 0)
        self.assertEqual(r["sus_excluded"], 1)

    def test_duplicate(self):
        a = fixture("0000000000000001")
        with self.assertRaises(ValueError):
            analyze([a, a])

    def test_empty(self):
        self.assertEqual(analyze([])["complete_pairs"], 0)

    def test_invalid(self):
        a = fixture("0000000000000001")
        a["first_relevance"] = "6"
        with self.assertRaises(ValueError):
            analyze([a])