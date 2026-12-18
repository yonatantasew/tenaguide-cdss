package org.lmhprep.clinicalvoice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.lmhprep.clinicalvoice.network.CdssResponseParser

class CdssResponseParserTest {
    @Test
    fun parsesUrgentReferralAndCitations() {
        val raw = """
            {
              "answer": "URGENT REFERRAL ALERT: Refer immediately.",
              "urgency": "urgent_referral",
              "citations": [
                {"section_id": "ANC-2", "title": "Pregnancy Danger Signs", "source_file": "maternal_anc.md", "score": 0.92}
              ]
            }
        """.trimIndent()

        val parsed = CdssResponseParser.parseAskJson(raw)
        assertEquals("urgent_referral", parsed.urgency)
        assertTrue(parsed.answer.contains("URGENT REFERRAL ALERT"))
        assertEquals("ANC-2: Pregnancy Danger Signs", parsed.citationsSummary)
    }

    @Test
    fun parsesVoiceTranscriptAndTtsPayload() {
        val raw = """
            {
              "transcript": "Child has fast breathing",
              "detected_language": "en",
              "answer": "Check respiratory rate per IMCI-2.",
              "urgency": "routine",
              "citations": [
                {"section_id": "IMCI-2", "title": "Cough or Difficult Breathing", "source_file": "imci_child_health.md", "score": 0.85}
              ],
              "tts_audio_base64": "ZmFrZS1tcDM=",
              "tts_mime_type": "audio/mpeg"
            }
        """.trimIndent()

        val parsed = CdssResponseParser.parseAskJson(raw)
        assertEquals("Child has fast breathing", parsed.transcript)
        assertEquals("ZmFrZS1tcDM=", parsed.ttsAudioBase64)
        assertEquals("audio/mpeg", parsed.ttsMimeType)
        assertEquals("IMCI-2: Cough or Difficult Breathing", parsed.citationsSummary)
    }
}
