from compare import FIELDS, POLICY_FIELDS, compare_policy

LABEL = {"category": "MEALS", "policyVerdict": "NEEDS_REVIEW", "policyRuleIds": ["R03", "R04"]}


def as_dict(results):
    return {r.field: r.correct for r in results}


def test_policy_fields_do_not_touch_receipt_fields():
    assert not set(POLICY_FIELDS) & set(FIELDS)


def test_all_right_when_one_expected_rule_is_cited():
    actual = {"category": "MEALS", "verdict": "NEEDS_REVIEW", "citedRuleIds": ["R04", "R01"]}
    assert as_dict(compare_policy(LABEL, actual)) == {"category": True, "policyVerdict": True, "policyRule": True}


def test_wrong_verdict_and_no_expected_rule_cited():
    actual = {"category": "MEALS", "verdict": "APPROVED", "citedRuleIds": ["R05"]}
    assert as_dict(compare_policy(LABEL, actual)) == {"category": True, "policyVerdict": False, "policyRule": False}


def test_missing_assessment_is_all_wrong():
    assert as_dict(compare_policy(LABEL, None)) == {"category": False, "policyVerdict": False, "policyRule": False}


def test_label_without_policy_gives_nothing():
    assert compare_policy({"merchant": {}}, {"category": "MEALS"}) == []


def test_no_rule_to_cite_skips_policy_rule():
    label = {"category": "OTHER", "policyVerdict": "NEEDS_REVIEW", "policyRuleIds": []}
    actual = {"category": "OTHER", "verdict": "NEEDS_REVIEW", "citedRuleIds": ["R01"]}
    assert as_dict(compare_policy(label, actual)) == {"category": True, "policyVerdict": True}
