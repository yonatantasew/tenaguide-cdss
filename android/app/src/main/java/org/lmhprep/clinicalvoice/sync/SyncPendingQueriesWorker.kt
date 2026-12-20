package org.lmhprep.clinicalvoice.sync

import android.content.Context
import android.util.Base64
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import org.lmhprep.clinicalvoice.data.CdssDatabase
import org.lmhprep.clinicalvoice.network.CdssApiClient
import org.lmhprep.clinicalvoice.network.CdssHttpException
import java.io.File

class SyncPendingQueriesWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val dao = CdssDatabase.get(applicationContext).clinicalQueryDao()
        val pending = dao.getPending()
        if (pending.isEmpty()) return Result.success()

        val api = CdssApiClient()
        var anyFailed = false
        for (item in pending) {
            try {
                val res = if (!item.audioFilePath.isNullOrBlank()) {
                    api.voiceAsk(File(item.audioFilePath), item.language, includeTts = true)
                } else {
                    api.ask(item.queryText, item.language)
                }

                var ttsPath: String? = null
                if (!res.ttsAudioBase64.isNullOrBlank()) {
                    val bytes = Base64.decode(res.ttsAudioBase64, Base64.DEFAULT)
                    val outFile = File(applicationContext.filesDir, "tts_${item.id}.mp3")
                    outFile.writeBytes(bytes)
                    ttsPath = outFile.absolutePath
                }

                val resolvedQuery = res.transcript ?: item.queryText
                val existingAnswer = item.answer
                val keepLocalizedOffline = item.language != "en" &&
                    existingAnswer != null &&
                    res.answer.contains("[") &&
                    existingAnswer.startsWith(org.lmhprep.clinicalvoice.offline.LanguagePacks.get(item.language).urgentPrefix)
                dao.updateResult(
                    id = item.id,
                    queryText = resolvedQuery,
                    status = "synced",
                    urgency = res.urgency,
                    answer = if (keepLocalizedOffline) existingAnswer!! else res.answer,
                    citations = res.citationsSummary.ifBlank { item.citations.orEmpty() },
                    ttsAudioPath = ttsPath,
                )
            } catch (e: CdssHttpException) {
                if (e.code in 400..499) {
                    if (item.answer == null) {
                        dao.updateResult(
                            id = item.id,
                            queryText = item.queryText,
                            status = "failed",
                            urgency = "error",
                            answer = "Could not process request (${e.code}): ${e.message ?: "check audio/query"}",
                            citations = "",
                            ttsAudioPath = null,
                        )
                    } else {
                        // Preserve the verified offline answer instead of replacing a safety alert with a raw HTTP error.
                        dao.updateResult(
                            id = item.id,
                            queryText = item.queryText,
                            status = "synced",
                            urgency = item.urgency ?: "routine",
                            answer = item.answer,
                            citations = item.citations.orEmpty(),
                            ttsAudioPath = item.ttsAudioPath,
                        )
                    }
                } else {
                    anyFailed = true
                }
            } catch (_: Exception) {
                anyFailed = true
            }
        }
        return if (anyFailed) Result.retry() else Result.success()
    }

    companion object {
        private const val UNIQUE_WORK = "cdss_offline_sync"

        fun enqueue(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<SyncPendingQueriesWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(UNIQUE_WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, req)
        }
    }
}
