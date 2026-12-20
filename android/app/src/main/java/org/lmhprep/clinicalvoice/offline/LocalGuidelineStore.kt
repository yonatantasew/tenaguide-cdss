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
            parts.add("No matching local guideline section found. Consult a supervisor or refer if unsure.")
        } else {
            val top = hits.first().chunk
            val cleanBody = top.content.removePrefix("${top.sectionId}:").trimStart()
            parts.add("[${top.sectionId}] $cleanBody")
        }
        return safety to parts.joinToString("\n\n")
    }

    companion object {
        private val tokenRegex = Regex("[a-z0-9]{2,}")
        private val headerRegex = Regex("^([A-Z]+-\\d+):\\s*(.+)$")
        private val sectionSplitRegex = Regex("(?m)^##\\s+")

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
