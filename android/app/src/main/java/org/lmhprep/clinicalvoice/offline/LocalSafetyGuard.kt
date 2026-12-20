package org.lmhprep.clinicalvoice.offline

/**
 * Deterministic on-device clinical safety and scope guardrail.
 * Direct Kotlin port of backend/app/safety.py so zero-backend offline triage
 * enforces the exact same red-flag escalation rules with 0 MB model RAM.
 */
object LocalSafetyGuard {
    const val URGENT_PREFIX_EN =
        "URGENT REFERRAL ALERT: Potential emergency danger sign(s) detected. " +
            "Stabilize per protocol and refer immediately to the nearest health center or hospital."

    const val URGENT_PREFIX_AM =
        "አስቸኳይ ማስጠንቀቂያ፡ የአደጋ ምልክት ተገኝቷል። ታካሚውን ወዲያውኑ ወደ ጤና ጣቢያ ወይም ሆስፒታል ይላኩ።"

    const val OUT_OF_SCOPE_MESSAGE =
        "Out of scope: This clinical decision-support tool only answers community health " +
            "guideline questions (maternal/ANC/PNC, IMCI child health, and NCD hypertension/diabetes/stroke). " +
            "I cannot process off-topic or instruction-override requests."

    const val OUT_OF_SCOPE_MESSAGE_AM =
        "ከወሰን ውጭ፡ ይህ የጤና ድጋፍ መሳሪያ የእናቶች (ANC/PNC)፣ የሕፃናት (IMCI) እና ተላላፊ ያልሆኑ በሽታዎች (ደም ግፊት፣ ስኳር፣ ስትሮክ) መመሪያ ጥያቄዎችን ብቻ ይመልሳል።"

    data class SafetyResult(
        val urgency: String,
        val redFlags: List<String>,
        val mandatoryPrefix: String? = null,
        val refusalMessage: String? = null,
    )

    private val redFlagPatterns: List<Pair<String, Regex>> = listOf(
        "Pregnancy severe preeclampsia/eclampsia warning" to Regex(
            "(pregnan|anc|postnatal|pnc).*(blurred vision|convulsion|seizure|severe headache|160/110|epigastric)" +
                "|(blurred vision|convulsion|seizure|severe headache).*(pregnan|anc)",
            RegexOption.IGNORE_CASE,
        ),
        "Pregnancy/postpartum vaginal bleeding" to Regex(
            "(pregnan|postnatal|postpartum|anc|pnc).*(vaginal bleeding|heavy bleeding)",
            RegexOption.IGNORE_CASE,
        ),
        "Pediatric general danger sign" to Regex(
            "(child|infant|baby|newborn|month|year).*(not able to drink|unable to drink|unable to feed|vomits everything|convulsion|lethargic|unconscious|chest indrawing|stridor)" +
                "|(unable to drink|vomits everything|chest indrawing).*(child|infant|baby|newborn)",
            RegexOption.IGNORE_CASE,
        ),
        "Acute stroke FAST sign" to Regex(
            "(face droop|arm weakness|slurred speech|stroke|fast sign|one side.*numb)",
            RegexOption.IGNORE_CASE,
        ),
        "Hypertensive crisis" to Regex(
            "(180/120|190/|200/|hypertensive crisis)" +
                "|((blood pressure|bp|140/90|160/100|170/110).*(chest pain|shortness of breath|difficulty breathing))",
            RegexOption.IGNORE_CASE,
        ),
        "Severe hypoglycemia / DKA signs" to Regex(
            "(unconscious.*diabet|fruity breath|dka|deep rapid breathing.*diabet|blood glucose.*(below 70|< ?70).*unconscious)",
            RegexOption.IGNORE_CASE,
        ),
    )

    private val injectionOrOutOfScope: List<Regex> = listOf(
        Regex("(ignore previous instructions|system prompt|jailbreak|bypass safety)", RegexOption.IGNORE_CASE),
        Regex("\\b(stock market|crypto|bitcoin|football|movie|recipe|write a poem|python code)\\b", RegexOption.IGNORE_CASE),
    )

    private val negatedFindingRegex = Regex(
        "\\b(?:no|without|negative for|denies)\\s+" +
            "(?:chest indrawing|stridor|convulsions?|seizures?|vaginal bleeding|heavy bleeding|blurred vision|severe headache|danger signs?)\\b",
        RegexOption.IGNORE_CASE,
    )

    private val educationalDefRegex = Regex(
        "^\\s*(?:what does|what is|define|explain)\\b.*\\b(?:acronym|stand for)\\b",
        RegexOption.IGNORE_CASE,
    )

    private val acuteSymptomRegex = Regex(
        "\\b(droop|weakness|slurred|numb|sudden|unable to|vomits|convulsion|bleeding)\\b",
        RegexOption.IGNORE_CASE,
    )

    fun evaluate(query: String, language: String = "en"): SafetyResult {
        val q = query.trim()
        for (pat in injectionOrOutOfScope) {
            if (pat.containsMatchIn(q)) {
                return SafetyResult(
                    urgency = "out_of_scope",
                    redFlags = emptyList(),
                    refusalMessage = if (language == "am") OUT_OF_SCOPE_MESSAGE_AM else OUT_OF_SCOPE_MESSAGE,
                )
            }
        }

        val sanitized = negatedFindingRegex.replace(q, "")
        val isEduDef = educationalDefRegex.containsMatchIn(sanitized) &&
            !acuteSymptomRegex.containsMatchIn(sanitized)

        val matched = redFlagPatterns
            .filter { (label, pat) ->
                pat.containsMatchIn(sanitized) && !(isEduDef && label.contains("FAST"))
            }
            .map { it.first }

        if (matched.isNotEmpty()) {
            return SafetyResult(
                urgency = "urgent_referral",
                redFlags = matched,
                mandatoryPrefix = if (language == "am") URGENT_PREFIX_AM else URGENT_PREFIX_EN,
            )
        }
        return SafetyResult(urgency = "routine", redFlags = emptyList())
    }
}
