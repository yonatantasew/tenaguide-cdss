package org.lmhprep.clinicalvoice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.GravityCompat
import androidx.core.widget.doAfterTextChanged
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
import org.lmhprep.clinicalvoice.offline.LanguagePacks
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
    private var ttsEngine: TextToSpeech? = null
    private var ttsReady = false
    private var playingTtsKey: String? = null
    private var lastAutoPlayedId: Long = -1L
    private lateinit var activeDao: ClinicalQueryDao
    private val sessionStartMs: Long = System.currentTimeMillis()
    private val currentConversationId = MutableStateFlow("")
    private var latestConversations: List<ConversationSummary> = emptyList()
    private var activeLanguageCode: String = "en"

    private val onDeviceSpeechLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val text = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim()
            if (!text.isNullOrBlank()) {
                submitTextQuery(activeDao, text)
            }
        }
    }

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
        activeLanguageCode = prefs.getString("language_code", null)
            ?: if (prefs.getBoolean("lang_am", false)) "am" else "en"
        binding.btnLang.text = "${LanguagePacks.get(activeLanguageCode).shortLabel} ▾"
        binding.btnLang.setOnClickListener {
            val packs = LanguagePacks.supported
            val labels = packs.map { it.displayName }.toTypedArray()
            val checked = packs.indexOfFirst { it.code == activeLanguageCode }.coerceAtLeast(0)
            MaterialAlertDialogBuilder(this)
                .setTitle("Language")
                .setSingleChoiceItems(labels, checked) { dialog, idx ->
                    val chosen = packs[idx]
                    activeLanguageCode = chosen.code
                    prefs.edit()
                        .putString("language_code", chosen.code)
                        .putBoolean("lang_am", chosen.code == "am")
                        .apply()
                    binding.btnLang.text = "${chosen.shortLabel} ▾"
                    dialog.dismiss()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        val initialConvId = prefs.getString("active_conversation_id", null)
            ?.takeIf { it.isNotBlank() }
            ?: UUID.randomUUID().toString().also {
                prefs.edit().putString("active_conversation_id", it).apply()
            }
        currentConversationId.value = initialConvId

        val dao = CdssDatabase.get(this).clinicalQueryDao()
        activeDao = dao

        ttsEngine = TextToSpeech(this) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) {
                ttsEngine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        runOnUiThread { stopTts() }
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        runOnUiThread { stopTts() }
                    }
                })
            }
        }

        chatAdapter = ChatAdapter { item -> togglePlayItem(item) }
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
                renderDrawerConversations(convs, prefs)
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
                    renderDrawerConversations(latestConversations, prefs)
                    val latest = items.lastOrNull()
                    val latestTts = latest?.ttsAudioPath?.takeIf { File(it).exists() }
                    if (latest != null && latestTts != null && latest.id != lastAutoPlayedId && latest.createdAtMs >= sessionStartMs) {
                        lastAutoPlayedId = latest.id
                        playTtsFile(latestTts)
                    }
                }
        }

        val startNewChat = {
            stopTts()
            val newId = UUID.randomUUID().toString()
            currentConversationId.value = newId
            prefs.edit().putString("active_conversation_id", newId).apply()
            binding.etQuery.text?.clear()
            binding.drawerLayout.closeDrawer(GravityCompat.START)
        }

        binding.btnMenu.setOnClickListener {
            stopTts()
            binding.drawerLayout.openDrawer(GravityCompat.START)
        }
        binding.btnNewChat.setOnClickListener { startNewChat() }
        binding.btnDrawerNewChat.setOnClickListener { startNewChat() }

        binding.etQuery.doAfterTextChanged { text ->
            val hasText = !text.isNullOrBlank()
            if (!isRecording) {
                binding.btnAsk.visibility = if (hasText) View.VISIBLE else View.GONE
                binding.btnVoice.visibility = if (hasText) View.GONE else View.VISIBLE
            }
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
            binding.drawerLayout.closeDrawer(GravityCompat.START)
            Toast.makeText(this, "Sync queued", Toast.LENGTH_SHORT).show()
        }

        binding.btnVoice.setOnClickListener {
            if (isRecording) {
                stopAndQueueVoice(dao)
            } else if (isNetworkAvailable()) {
                ensureMicAndRecord()
            } else {
                launchOnDeviceSpeech()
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

    private fun renderDrawerConversations(
        convs: List<ConversationSummary>,
        prefs: android.content.SharedPreferences,
    ) {
        val container = binding.drawerRecentList
        container.removeAllViews()
        if (convs.isEmpty()) {
            val empty = TextView(this).apply {
                text = "No conversations yet"
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_on_navy_muted))
                textSize = 13f
                setPadding(8, 12, 8, 12)
            }
            container.addView(empty)
            return
        }
        val fmt = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
        val padH = (12 * resources.displayMetrics.density).toInt()
        val padV = (10 * resources.displayMetrics.density).toInt()
        val gap = (6 * resources.displayMetrics.density).toInt()
        convs.forEach { conv ->
            val isActive = conv.conversationId == currentConversationId.value
            val title = conv.title.take(36).let { if (conv.title.length > 36) "$it…" else it }
            val tv = TextView(this).apply {
                text = "$title\n${conv.messageCount} msg · ${fmt.format(Date(conv.lastMessageAtMs))}"
                textSize = 13.5f
                setTextColor(
                    ContextCompat.getColor(
                        this@MainActivity,
                        if (isActive) R.color.text_on_navy else R.color.text_on_navy_muted,
                    )
                )
                setPadding(padH, padV, padH, padV)
                if (isActive) {
                    background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_pill)
                } else {
                    setBackgroundResource(android.R.color.transparent)
                }
                layoutParams = android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = gap }
                setOnClickListener {
                    stopTts()
                    currentConversationId.value = conv.conversationId
                    prefs.edit().putString("active_conversation_id", conv.conversationId).apply()
                    binding.drawerLayout.closeDrawer(GravityCompat.START)
                }
            }
            container.addView(tv)
        }
    }

    private fun selectedLanguage(): String = activeLanguageCode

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
            binding.btnAsk.visibility = View.GONE
            binding.btnVoice.visibility = View.VISIBLE
            binding.btnVoice.setImageResource(R.drawable.ic_stop_24)
            binding.btnVoice.backgroundTintList = ContextCompat.getColorStateList(this, R.color.urgent_bg)
            binding.btnVoice.imageTintList = ContextCompat.getColorStateList(this, R.color.urgent_fg)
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
            val hasText = !binding.etQuery.text.isNullOrBlank()
            binding.btnVoice.setImageResource(R.drawable.ic_mic_24)
            binding.btnVoice.backgroundTintList = ContextCompat.getColorStateList(this, R.color.bg_user_bubble)
            binding.btnVoice.imageTintList = ContextCompat.getColorStateList(this, R.color.text_primary)
            binding.btnVoice.visibility = if (hasText) View.GONE else View.VISIBLE
            binding.btnAsk.visibility = if (hasText) View.VISIBLE else View.GONE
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

    private fun isNetworkAvailable(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun launchOnDeviceSpeech() {
        val canRunOffline = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            SpeechRecognizer.isOnDeviceRecognitionAvailable(this)
        } else {
            false
        }
        if (!canRunOffline) {
            Toast.makeText(
                this,
                "Offline voice pack unavailable — recording audio to sync when online",
                Toast.LENGTH_LONG,
            ).show()
            ensureMicAndRecord()
            return
        }
        val localeTag = when (activeLanguageCode) {
            "am" -> "am-ET"
            "om" -> "om-ET"
            "ti" -> "ti-ET"
            "so" -> "so-SO"
            else -> "en-US"
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Offline voice · Speak clinical question")
        }
        try {
            stopTts()
            onDeviceSpeechLauncher.launch(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "On-device speech unavailable — queueing audio instead", Toast.LENGTH_SHORT).show()
            ensureMicAndRecord()
        }
    }

    private fun togglePlayItem(item: ClinicalQueryEntity) {
        val mp3Path = item.ttsAudioPath?.takeIf { File(it).exists() }
        if (mp3Path != null) {
            playTtsFile(mp3Path)
            return
        }
        val text = item.answer?.replace("**", "")?.takeIf { it.isNotBlank() } ?: return
        val key = "tts_${item.id}"
        if (playingTtsKey == key) {
            stopTts()
            return
        }
        if (!ttsReady) {
            Toast.makeText(this, "On-device speech not ready", Toast.LENGTH_SHORT).show()
            return
        }
        stopTts()
        val locale = when (item.language) {
            "am" -> Locale("am", "ET")
            "om" -> Locale("om", "ET")
            "ti" -> Locale("ti", "ET")
            "so" -> Locale("so", "SO")
            else -> Locale.US
        }
        ttsEngine?.language = locale
        playingTtsKey = key
        chatAdapter.playingKey = key
        ttsEngine?.speak(text, TextToSpeech.QUEUE_FLUSH, null, key)
    }

    private fun playTtsFile(path: String) {
        if (playingTtsKey == path && mediaPlayer?.isPlaying == true) {
            stopTts()
            return
        }
        stopTts()
        try {
            mediaPlayer = MediaPlayer().apply {
                setDataSource(path)
                setOnCompletionListener { stopTts() }
                prepare()
                start()
            }
            playingTtsKey = path
            chatAdapter.playingKey = path
        } catch (_: Exception) {
            stopTts()
        }
    }

    private fun stopTts() {
        try {
            if (mediaPlayer?.isPlaying == true) {
                mediaPlayer?.stop()
            }
        } catch (_: Exception) {
        }
        mediaPlayer?.release()
        mediaPlayer = null
        try {
            ttsEngine?.stop()
        } catch (_: Exception) {
        }
        playingTtsKey = null
        if (::chatAdapter.isInitialized) {
            chatAdapter.playingKey = null
        }
    }

    override fun onPause() {
        super.onPause()
        stopTts()
    }

    override fun onStop() {
        super.onStop()
        stopTts()
    }

    override fun onDestroy() {
        super.onDestroy()
        recorder?.release()
        stopTts()
        ttsEngine?.shutdown()
        ttsEngine = null
    }
}
