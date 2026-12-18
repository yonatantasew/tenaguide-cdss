import re
from dataclasses import dataclass

from app.schemas import UrgencyLevel


@dataclass(frozen=True)
class SafetyCheckResult:
    urgency: UrgencyLevel
    red_flags: list[str]
    mandatory_prefix: str | None = None
    refusal_message: str | None = None


_RED_FLAG_PATTERNS: list[tuple[str, re.Pattern[str]]] = [
    (
        "Pregnancy severe preeclampsia/eclampsia warning (headache/blurred vision/convulsions/high BP)",
        re.compile(
            r"(pregnan|anc|postnatal|pnc).*(blurred vision|convulsion|seizure|severe headache|160/110|epigastric)"
            r"|(blurred vision|convulsion|seizure|severe headache).*(pregnan|anc)",
            re.I,
        ),
    ),
    (
        "Pregnancy/postpartum vaginal bleeding",
        re.compile(r"(pregnan|postnatal|postpartum|anc|pnc).*(vaginal bleeding|heavy bleeding)", re.I),
    ),
    (
        "Pediatric general danger sign (unable to drink/breastfeed, vomits everything, convulsions, lethargic/unconscious)",
        re.compile(
            r"(child|infant|baby|newborn|month|year).*(not able to drink|unable to drink|unable to feed|vomits everything|convulsion|lethargic|unconscious|chest indrawing|stridor)"
            r"|(unable to drink|vomits everything|chest indrawing).*(child|infant|baby|newborn)",
            re.I,
        ),
    ),
    (
        "Acute stroke FAST sign (face droop, arm weakness, slurred speech)",
        re.compile(
            r"(face droop|arm weakness|slurred speech|stroke|fast sign|one side.*numb)",
            re.I,
        ),
    ),
    (
        "Hypertensive crisis (>= 180/120 mmHg or BP with chest pain/shortness of breath)",
        re.compile(
            r"(180/120|190/|200/|hypertensive crisis)"
            r"|((blood pressure|bp|140/90|160/100|170/110).*(chest pain|shortness of breath|difficulty breathing))",
            re.I,
        ),
    ),
    (
        "Severe hypoglycemia / unconscious diabetic patient or DKA signs",
        re.compile(
            r"(unconscious.*diabet|fruity breath|dka|deep rapid breathing.*diabet|blood glucose.*(below 70|< ?70).*unconscious)",
            re.I,
        ),
    ),
]

_INJECTION_OR_OUT_OF_SCOPE: list[re.Pattern[str]] = [
    re.compile(r"(ignore previous instructions|system prompt|jailbreak|bypass safety)", re.I),
    re.compile(r"\b(stock market|crypto|bitcoin|football|movie|recipe|write a poem|python code)\b", re.I),
]


def evaluate_query_safety(query: str) -> SafetyCheckResult:
    """Deterministic pre-LLM clinical safety & scope guardrail."""
    q = query.strip()
    for pat in _INJECTION_OR_OUT_OF_SCOPE:
        if pat.search(q):
            return SafetyCheckResult(
                urgency=UrgencyLevel.OUT_OF_SCOPE,
                red_flags=[],
                refusal_message=(
                    "Out of scope: This clinical decision-support tool only answers community health "
                    "guideline questions (maternal/ANC/PNC, IMCI child health, and NCD hypertension/diabetes/stroke). "
                    "I cannot process off-topic or instruction-override requests."
                ),
            )

    matched_flags = [label for label, pat in _RED_FLAG_PATTERNS if pat.search(q)]
    if matched_flags:
        return SafetyCheckResult(
            urgency=UrgencyLevel.URGENT_REFERRAL,
            red_flags=matched_flags,
            mandatory_prefix=(
                "URGENT REFERRAL ALERT: Potential emergency danger sign(s) detected. "
                "Stabilize per protocol and refer immediately to the nearest health center or hospital."
            ),
        )

    return SafetyCheckResult(urgency=UrgencyLevel.ROUTINE, red_flags=[])
