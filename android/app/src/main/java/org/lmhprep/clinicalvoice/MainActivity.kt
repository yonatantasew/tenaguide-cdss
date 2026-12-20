package org.lmhprep.clinicalvoice

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import org.lmhprep.clinicalvoice.data.CdssDatabase
import org.lmhprep.clinicalvoice.data.ClinicalQueryDao
import org.lmhprep.clinicalvoice.data.ClinicalQueryEntity
import org.lmhprep.clinicalvoice.data.ConversationSummary
import org.lmhprep.clinicalvoice.databinding.ActivityMainBinding
import org.lmhprep.clinicalvoice.offline.LocalGuidelineStore
import org.lmhprep.clinicalvoice.sync.SyncPendingQueriesWorker
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var chatAdapter: ChatAdapter
    private var recorder: MediaRecorder? = null
    private var currentAudioFile: File? = null
    private var isRecording = false
    private var mediaPlayer: MediaPlayer? = null
    private var lastAutoPlayedId: Long = -1L
    private val sessionStartMs: Long = System.currentTimeMillis()
    private val currentConversationId = MutableStateFlow("")
    private var latestConversations: List<ConversationSummary> = emptyList()

    private val requestMicPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            startVoiceRecording()
        } else {
            Toast.makeText(this, "Microphone permission required for voice input", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val prefs = getSharedPreferences("hep_assist_prefs", MODE_PRIVATE)
        binding.swAmharic.isChecked = prefs.getBoolean("lang_am", false)
        binding.swAmharic.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("lang_am", isChecked).apply()
        }

        val initialConvId = prefs.getString("active_conversation_id", null)
            ?.takeIf { it.isNotBlank() }
            ?: UUID.randomUUID().toString().also {
                prefs.edit().putString("active_conversation_id", it).apply()
            }
        currentConversationId.value = initialConvId

        val dao = CdssDatabase.get(this).clinicalQueryDao()

        chatAdapter = ChatAdapter { path -> playTtsFile(path) }
        binding.rvChat.apply {
            layoutManager = LinearLayoutManager(this@MainActivity).apply { stackFromEnd = true }
            adapter = chatAdapter
        }

        lifecycleScope.launch {
            dao.observePendingCount().collect { count ->
                binding.tvQueueStatus.text = if (count == 0) {
                    "Offline-ready · All synced"
                } else {
                    "Offline queue · $count pending"
                }
            }
        }

        lifecycleScope.launch {
            dao.observeConversations().collect { convs ->
                latestConversations = convs
                binding.btnChats.text = "Chats (${convs.size})"
            }
        }

        lifecycleScope.launch {
            currentConversationId
                .flatMapLatest { convId -> dao.observeByConversation(convId) }
                .collect { items ->
                    binding.layoutWelcome.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
                    binding.rvChat.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
                    chatAdapter.submitList(items) {
                        if (items.isNotEmpty()) {
                            binding.rvChat.scrollToPosition(items.size - 1)
                        }
                    }
                    val latest = items.lastOrNull()
                    val latestTts = latest?.ttsAudioPath?.takeIf { File(it).exists() }
                    if (latest != null && latestTts != null && latest.id != lastAutoPlayedId && latest.createdAtMs >= sessionStartMs) {
                        lastAutoPlayedId = latest.id
                        playTtsFile(latestTts)
                    }
                }
        }

        binding.btnNewChat.setOnClickListener {
            val newId = UUID.randomUUID().toString()
            currentConversationId.value = newId
            prefs.edit().putString("active_conversation_id", newId).apply()
            binding.etQuery.text?.clear()
        }

        binding.btnChats.setOnClickListener {
            if (latestConversations.isEmpty()) {
                Toast.makeText(this, "No saved conversations yet", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val fmt = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
            val labels = latestConversations.map { conv ->
                val activeMark = if (conv.conversationId == currentConversationId.value) "● " else ""
                val title = conv.title.take(42).let { if (conv.title.length > 42) "$it…" else it }
                "$activeMark$title\n${conv.messageCount} msg · ${fmt.format(Date(conv.lastMessageAtMs))}"
            }.toTypedArray()

            MaterialAlertDialogBuilder(this)
                .setTitle("Conversations")
                .setItems(labels) { _, idx ->
                    val chosen = latestConversations[idx].conversationId
                    currentConversationId.value = chosen
                    prefs.edit().putString("active_conversation_id", chosen).apply()
                }
                .setPositiveButton("New Chat") { _, _ ->
                    binding.btnNewChat.performClick()
                }
                .setNegativeButton("Close", null)
                .show()
        }

        binding.btnAsk.setOnClickListener {
            val q = binding.etQuery.text.toString().trim()
            if (q.length < 3) return@setOnClickListener
            submitTextQuery(dao, q)
        }

        binding.chipAnc.setOnClickListener {
            submitTextQuery(dao, "Pregnant woman at 32 weeks has severe headache and blurred vision")
        }
        binding.chipImci.setOnClickListener {
            submitTextQuery(dao, "Child 6 months with fast breathing")
        }
        binding.chipStroke.setOnClickListener {
            submitTextQuery(dao, "Patient has sudden face droop and slurred speech")
        }

        binding.btnSync.setOnClickListener {
            SyncPendingQueriesWorker.enqueue(this)
        }

        binding.btnVoice.setOnClickListener {
            if (isRecording) {
                stopAndQueueVoice(dao)
            } else {
                ensureMicAndRecord()
            }
        }
    }

    private val localGuidelines by lazy { LocalGuidelineStore.fromAssets(this) }

    private fun submitTextQuery(dao: ClinicalQueryDao, query: String) {
        val lang = selectedLanguage()
        val (safety, offlineAnswer) = localGuidelines.buildOfflineAnswer(query, lang)
        val offlineCitations = localGuidelines.search(query, topK = 2)
            .joinToString(" | ") { "${it.chunk.sectionId}: ${it.chunk.title}" }
            .ifBlank { null }
        lifecycleScope.launch {
            dao.insert(
                ClinicalQueryEntity(
                    conversationId = currentConversationId.value,
                    queryText = query,
                    language = lang,
                    urgency = safety.urgency,
                    answer = offlineAnswer,
                    citations = offlineCitations,
                )
            )
            binding.etQuery.text?.clear()
            SyncPendingQueriesWorker.enqueue(this@MainActivity)
        }
    }

    private fun selectedLanguage(): String = if (binding.swAmharic.isChecked) "am" else "en"

    private fun ensureMicAndRecord() {
        val hasPerm = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            startVoiceRecording()
        } else {
            requestMicPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun startVoiceRecording() {
        val outFile = File(filesDir, "voice_${System.currentTimeMillis()}.m4a")
        val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(this)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        try {
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioEncodingBitRate(64000)
            mr.setAudioSamplingRate(16000)
            mr.setOutputFile(outFile.absolutePath)
            mr.prepare()
            mr.start()
            recorder = mr
            currentAudioFile = outFile
            isRecording = true
            binding.btnVoice.text = "Stop"
            binding.tvRecordingBanner.visibility = View.VISIBLE
        } catch (e: Exception) {
            mr.release()
            Toast.makeText(this, "Mic unavailable: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun stopAndQueueVoice(dao: ClinicalQueryDao) {
        val audioFile = currentAudioFile
        try {
            recorder?.stop()
        } catch (_: Exception) {
        } finally {
            recorder?.release()
            recorder = null
            isRecording = false
            binding.btnVoice.text = "Mic"
            binding.tvRecordingBanner.visibility = View.GONE
        }

        if (audioFile == null || !audioFile.exists() || audioFile.length() == 0L) {
            Toast.makeText(this, "No audio captured", Toast.LENGTH_SHORT).show()
            return
        }

        val lang = selectedLanguage()
        lifecycleScope.launch {
            dao.insert(
                ClinicalQueryEntity(
                    conversationId = currentConversationId.value,
                    queryText = "Voice query",
                    language = lang,
                    audioFilePath = audioFile.absolutePath,
                ),
            )
            SyncPendingQueriesWorker.enqueue(this@MainActivity)
        }
    }

    private fun playTtsFile(path: String) {
        mediaPlayer?.release()
        mediaPlayer = MediaPlayer().apply {
            setDataSource(path)
            prepare()
            start()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        recorder?.release()
        mediaPlayer?.release()
    }
}
