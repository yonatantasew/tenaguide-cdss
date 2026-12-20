package org.lmhprep.clinicalvoice.offline

import android.content.Context

/**
 * Zero-backend on-device clinical guideline index loaded from assets/guidelines/.
 * Ranks sections using lightweight token overlap so it uses < 1 MB RAM on 2 GB phones
 * and pairs directly with LocalSafetyGuard or an on-device llama.cpp GGUF runner.
 */
class LocalGuidelineStore(val chunks: List<GuidelineChunk>) {

    data class GuidelineChunk(
        val sectionId: String,
        val title: String,
        val sourceFile: String,
        val content: String,
    )

    data class ScoredChunk(
        val chunk: GuidelineChunk,
        val score: Float,
    )

    fun search(query: String, topK: Int = 2): List<ScoredChunk> {
        val qTokens = tokenize(query)
        if (qTokens.isEmpty() || chunks.isEmpty()) return emptyList()

        return chunks.map { ch ->
            val cTokens = tokenize(ch.content)
            val overlap = qTokens.intersect(cTokens).size.toFloat()
            val score = (overlap / qTokens.size.coerceAtLeast(1)).coerceIn(0f, 1f)
            ScoredChunk(ch, score)
        }
            .filter { it.score > 0f }
            .sortedByDescending { it.score }
            .take(topK)
    }

    /**
     * Generates a deterministic offline response directly on-device with no server.
     * Can be used directly as the offline answer or as the safety-floored fallback
     * alongside an on-device llama.cpp runner for tenaguide-270m-q4_k_m.gguf.
     */
    fun buildOfflineAnswer(query: String, language: String = "en"): Pair<LocalSafetyGuard.SafetyResult, String> {
        val safety = LocalSafetyGuard.evaluate(query, language)
        if (safety.refusalMessage != null) {
            return safety to safety.refusalMessage
        }
        val hits = search(query, topK = 1)
        val parts = mutableListOf<String>()
        safety.mandatoryPrefix?.let { parts.add(it) }
        if (hits.isEmpty()) {
            parts.add(
                if (language == "am") {
                    "ተዛማጅ የመመሪያ ክፍል አልተገኘም። እርግጠኛ ካልሆኑ ተቆጣጣሪ ያማክሩ ወይም ወደ ጤና ጣቢያ ይላኩ።"
                } else {
                    "No matching local guideline section found. Consult a supervisor or refer if unsure."
                }
            )
        } else {
            val top = hits.first().chunk
            if (language == "am") {
                val amSummary = amharicSummaries[top.sectionId]
                if (amSummary != null) {
                    parts.add("[${top.sectionId}] $amSummary")
                } else {
                    val cleanBody = top.content.removePrefix("${top.sectionId}:").trimStart()
                    parts.add("[${top.sectionId}] $cleanBody")
                }
            } else {
                val cleanBody = top.content.removePrefix("${top.sectionId}:").trimStart()
                parts.add("[${top.sectionId}] $cleanBody")
            }
        }
        return safety to parts.joinToString("\n\n")
    }

    companion object {
        private val tokenRegex = Regex("[a-z0-9]{2,}")
        private val headerRegex = Regex("^([A-Z]+-\\d+):\\s*(.+)$")
        private val sectionSplitRegex = Regex("(?m)^##\\s+")

        /** Pre-vetted concise Amharic offline summaries for all 9 guideline sections (0 MB model RAM). */
        val amharicSummaries: Map<String, String> = mapOf(
            "IMCI-1" to "አጠቃላይ የሕፃናት አደጋ ምልክቶች፡ መጠጣት/መጥባት አለመቻል፣ ሁሉንም ማስታወክ፣ መንቀጥቀጥ ወይም በጣም መድከም/ራስ መሳት ካለ እንደ ከባድ በሽታ መድበው ወዲያውኑ ወደ ጤና ጣቢያ ወይም ሆስፒታል ይላኩ።",
            "IMCI-2" to "ሳል ወይም የመተንፈስ ችግር፡ ሕፃኑ ተረጋግቶ እያለ የትንፋሽ ፍጥነትን ለ1 ሙሉ ደቂቃ ይቁጠሩ። ከ2–12 ወር >= 50 ትንፋሽ/ደቂቃ፣ ከ12 ወር–5 ዓመት >= 40 ትንፋሽ/ደቂቃ ፈጣን ትንፋሽ ነው። የደረት መግባት፣ ስትራይደር ወይም አደጋ ምልክት ካለ የመጀመሪያውን አንቲባዮቲክ ሰጥተው ወዲያውኑ ይላኩ። ያለ አደጋ ምልክት ፈጣን ትንፋሽ ካለ በአፍ አሞክሲሲሊን ሰጥተው በ2–3 ቀን ይከታተሉ።",
            "IMCI-3" to "ተቅማጥ እና የውሃ እጥረት፡ ከባድ የውሃ እጥረት (መድከም፣ የገቡ ዓይኖች፣ መጠጣት አለመቻል፣ የቆዳ መመለስ >= 2 ሰከንድ) ካለ ORS እየሰጡ ወዲያውኑ ይላኩ። መጠነኛ እጥረት ካለ ለ4 ሰዓት ORS እና ዚንክ (10–20 mg/ቀን ለ10–14 ቀን) ይስጡ፤ መመገብና ጡት ማጥባትን ይቀጥሉ።",
            "ANC-1" to "መደበኛ የቅድመ ወሊድ ክትትል (ANC)፡ ቢያንስ 8 ጉብኝቶች ይመከራሉ። በእያንዳንዱ ጉብኝት የደም ግፊት፣ ክብደት፣ የፅንስ እንቅስቃሴ/ልብ ምት (>= 20 ሳምንት)፣ የደም ማነስ እና አደጋ ምልክቶችን ያረጋግጡ። በየቀኑ ብረት (30–60 mg) እና ፎሊክ አሲድ (400 mcg) ይስጡ።",
            "ANC-2" to "የእርግዝና አደጋ ምልክቶች፡ ከባድ ራስ ምታት፣ የእይታ ብዥታ፣ የሆድ ላይ ህመም፣ መንቀጥቀጥ፣ የማህፀን ደም መፍሰስ፣ ከፍተኛ ትኩሳት (> 38.0°C)፣ የፅንስ እንቅስቃሴ መቀነስ፣ ወይም ከፍተኛ ደም ግፊት (>= 140/90፣ በተለይ >= 160/110) ካለ ወዲያውኑ ወደ ጤና ጣቢያ ወይም ሆስፒታል ይላኩ።",
            "ANC-3" to "የድህረ ወሊድ ክትትል (PNC)፡ እናትና አዲስ የተወለደ ሕፃንን በ24 ሰዓት፣ 3ኛ ቀን፣ 7ኛ ቀን እና 6 ሳምንት ይገምግሙ። በእናቲቱ ላይ ከባድ ደም መፍሰስ (> 1 ፓድ/ሰዓት)፣ ትኩሳት ወይም ከባድ ራስ ምታት፣ በሕፃኑ ላይ መጥባት አለመቻል፣ መንቀጥቀጥ፣ ፈጣን ትንፋሽ (>= 60/ደቂቃ) ወይም ትኩሳት (>= 37.5°C) ካለ ወዲያውኑ ይላኩ።",
            "NCD-1" to "የደም ግፊት ምርመራ፡ ታካሚው ለ5 ደቂቃ ካረፈ በኋላ 2 ጊዜ ይለኩ። መደበኛ < 120/80 mmHg ነው። >= 140/90 ከሆነ በሌላ ቀን ይድገሙ ወይም ለማረጋገጫ ይላኩ። >= 180/120 mmHg ወይም ከደረት ህመም/ትንፋሽ ማጠር ጋር >= 140/90 ከሆነ በእለቱ ወዲያውኑ ወደ ጤና ጣቢያ/ሆስፒታል ይላኩ።",
            "NCD-2" to "የስኳር ሕመም አደጋ ምልክቶች፡ ደም ስኳር < 70 mg/dL ሆኖ ታካሚው ንቁ ከሆነ 15 g ስኳር (በውሃ የተበጠበጠ) ሰጥተው በ15 ደቂቃ ይድገሙ። ራስን መሳት፣ ማስታወክ፣ ጥልቅ ፈጣን ትንፋሽ ወይም የፍራፍሬ ሽታ ያለው ትንፋሽ (DKA) ካለ ምንም ፈሳሽ በአፍ ሳይሰጡ ወዲያውኑ ይላኩ።",
            "NCD-3" to "ድንገተኛ ስትሮክ (FAST)፡ የፊት መዛባት (F)፣ የእጅ ድክመት (A) ወይም የንግግር መዘላለፍ (S) ካለ የሕክምና አደጋ ነው (T)። ምልክቶቹ የጀመሩበትን ሰዓት መዝግበው ምግብ፣ ውሃ ወይም አስፕሪን ሳይሰጡ ወዲያውኑ ወደ ሆስፒታል ይላኩ።",
        )

        private fun tokenize(text: String): Set<String> =
            tokenRegex.findAll(text.lowercase()).map { it.value }.toSet()

        fun parseMarkdown(sourceFile: String, markdown: String): List<GuidelineChunk> {
            val sections = markdown.split(sectionSplitRegex).drop(1)
            return sections.mapNotNull { sec ->
                val lines = sec.trim().lines()
                if (lines.isEmpty()) return@mapNotNull null
                val header = lines.first().trim()
                val body = lines.drop(1).joinToString("\n").trim()
                val m = headerRegex.matchEntire(header)
                val secId = m?.groupValues?.get(1) ?: sourceFile.substringBeforeLast('.').uppercase()
                val title = m?.groupValues?.get(2) ?: header
                GuidelineChunk(
                    sectionId = secId,
                    title = title,
                    sourceFile = sourceFile,
                    content = "$header\n$body",
                )
            }
        }

        fun fromAssets(context: Context, dir: String = "guidelines"): LocalGuidelineStore {
            val files = context.assets.list(dir)?.filter { it.endsWith(".md") }?.sorted().orEmpty()
            val all = files.flatMap { name ->
                val text = context.assets.open("$dir/$name").bufferedReader().use { it.readText() }
                parseMarkdown(name, text)
            }
            return LocalGuidelineStore(all)
        }
    }
}
