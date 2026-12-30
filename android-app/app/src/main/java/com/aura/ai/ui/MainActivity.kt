package com.aura.ai.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List as ListIcon
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.aura.ai.R
import com.aura.ai.agent.AgentEngine
import com.aura.ai.agent.LlmClient
import com.aura.ai.data.ApprovalEntity
import com.aura.ai.data.Backup
import com.aura.ai.data.BackupData
import com.aura.ai.data.NoteEntity
import com.aura.ai.data.AuraDatabase
import com.aura.ai.data.ConversationEntity
import com.aura.ai.data.TaskEntity
import com.aura.ai.data.TaskStatus
import com.aura.ai.security.AuthManager
import com.aura.ai.security.SecureSettings
import com.aura.ai.service.AgentService
import com.aura.ai.service.WakeWordService
import com.aura.ai.agent.AccountClient
import com.aura.ai.agent.CatalogPlan
import com.aura.ai.agent.CrashLogger
import com.aura.ai.agent.OwnerClient
import com.aura.ai.agent.OwnerOverview
import com.aura.ai.agent.PlanClient
import com.aura.ai.agent.Terms
import com.aura.ai.agent.TermsClient
import com.aura.ai.agent.UpdateChecker
import com.aura.ai.agent.PlanInfo
import com.aura.ai.agent.VoicePlayer
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

private val AuraColors = darkColorScheme(
    primary = Color(0xFF7AB0FF),
    onPrimary = Color(0xFF06214A),
    primaryContainer = Color(0xFF1B3A73),
    onPrimaryContainer = Color(0xFFE3EDFF),
    secondary = Color(0xFFB9A6FF),
    background = Color(0xFF0A0F1F),
    onBackground = Color(0xFFE8ECF6),
    surface = Color(0xFF0A0F1F),
    onSurface = Color(0xFFE8ECF6),
    surfaceVariant = Color(0xFF141C33),
    onSurfaceVariant = Color(0xFFC3CBE0),
    surfaceContainer = Color(0xFF0F1630),
    surfaceContainerHigh = Color(0xFF141C33),
    surfaceContainerHighest = Color(0xFF1A2440),
    outline = Color(0xFF3A4668),
    outlineVariant = Color(0xFF222C4A),
    error = Color(0xFFFF8A80),
)

private val AuraLightColors = lightColorScheme(
    primary = Color(0xFF1B5FD9),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD8E6FF),
    onPrimaryContainer = Color(0xFF06214A),
    secondary = Color(0xFF5B4BC4),
    background = Color(0xFFF6F8FF),
    onBackground = Color(0xFF10182E),
    surface = Color(0xFFF6F8FF),
    onSurface = Color(0xFF10182E),
    surfaceVariant = Color(0xFFE3EAF8),
    onSurfaceVariant = Color(0xFF3D4A68),
    surfaceContainer = Color(0xFFEDF2FC),
    surfaceContainerHigh = Color(0xFFE3EAF8),
    surfaceContainerHighest = Color(0xFFD8E2F4),
    outline = Color(0xFF7A89AC),
    outlineVariant = Color(0xFFC2CEE4),
    error = Color(0xFFB3261E),
)

private val AuraTypography = Typography(
    headlineMedium = androidx.compose.ui.text.TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
    headlineSmall = androidx.compose.ui.text.TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
    titleLarge = androidx.compose.ui.text.TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
    titleMedium = androidx.compose.ui.text.TextStyle(fontSize = 17.sp, lineHeight = 24.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
    bodyLarge = androidx.compose.ui.text.TextStyle(fontSize = 16.sp, lineHeight = 25.sp),
    bodyMedium = androidx.compose.ui.text.TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    labelLarge = androidx.compose.ui.text.TextStyle(fontSize = 14.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
)

private val AuraShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

class MainActivity : ComponentActivity() {
    private val dao by lazy { AuraDatabase.get(this).dao() }
    private val settings by lazy { SecureSettings(this) }
    private val auth by lazy { AuthManager(settings) }
    private val engine by lazy { AgentEngine(dao, LlmClient(settings), applicationContext) }
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }

    private val contactsPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    private val callPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    private val termuxPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    private val onboardingMicPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    private var voiceOn by mutableStateOf(false)
    private var lockdownOn by mutableStateOf(false)
    private val voiceTasks = HashSet<Long>()
    private var spokenTask = 0L
    private var tts: android.speech.tts.TextToSpeech? = null
    private val speechLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            val said = r.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!said.isNullOrBlank()) send(said.trim(), voice = true)
        }

    private fun setVoice(on: Boolean) {
        voiceOn = on
        getSharedPreferences("zerkso_ui", MODE_PRIVATE).edit().putBoolean("voice_mode", on).apply()
        if (!on) { tts?.stop(); speakJob?.cancel(); player.stop() }
    }

    private fun listen() {
        setVoice(true)
        val lang = getSharedPreferences("zerkso_ui", MODE_PRIVATE).getString("agent_lang", "")
        val i = Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        if (lang == "ar" || (lang.isNullOrEmpty() && java.util.Locale.getDefault().language == "ar"))
            i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "ar-EG")
        try { speechLauncher.launch(i) } catch (e: Exception) {
            android.widget.Toast.makeText(this, getString(R.string.voice_unavailable), android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private val voice by lazy { VoiceSession(this, settings) { refreshSession() } }
    private var voiceScreen by mutableStateOf(false)
    private val micPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) openVoice() else android.widget.Toast.makeText(this, getString(R.string.voice_unavailable), android.widget.Toast.LENGTH_LONG).show()
        }

    private fun openVoice() {
        if (!granted(Manifest.permission.RECORD_AUDIO)) { micPermission.launch(Manifest.permission.RECORD_AUDIO); return }
        voiceScreen = true
        voice.start()
    }

    private fun closeVoice() {
        voice.stop()
        voiceScreen = false
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(WakeWordService.EXTRA_WAKE, false)) openVoice()
    }

    override fun onStop() {
        if (voiceScreen) closeVoice() // never keep the microphone open in the background
        super.onStop()
    }

    private val player by lazy { VoicePlayer(settings) }
    private var speakJob: Job? = null

    private fun spokenChunks(text: String): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        for (s in text.split(Regex("(?<=[.!?؟…\\n])\\s+"))) {
            if (cur.isNotEmpty() && cur.length + s.length > 260) { out.add(cur.toString().trim()); cur.clear() }
            cur.append(s).append(' ')
            while (cur.length > 500) { out.add(cur.substring(0, 500)); cur.delete(0, 500) }
        }
        if (cur.isNotBlank()) out.add(cur.toString().trim())
        return out.take(4)
    }

    /** Natural AI voice from the server; falls back to the phone's own voice if it is unavailable. */
    private fun speak(text: String) {
        val clean = text.replace(Regex("[*#`_>\\[\\]]"), " ").replace(Regex("\\s+"), " ").trim().take(1500)
        speakJob?.cancel()
        if (clean.isEmpty()) return
        if (!player.available()) { speakSystem(clean); return }
        speakJob = lifecycleScope.launch {
            val parts = spokenChunks(clean)
            var next = async { player.fetch(parts[0]) }
            for (i in parts.indices) {
                val pcm = next.await()
                if (pcm == null) { speakSystem(parts.drop(i).joinToString(" ")); return@launch }
                if (i + 1 < parts.size) next = async { player.fetch(parts[i + 1]) }
                player.play(pcm)
            }
            if (voiceOn) listen()
        }
    }

    private var ttsReady = false
    private fun speakSystem(text: String) {
        val clean = text.replace(Regex("[*#`_>\\[\\]]"), " ").take(1500)
        val arabic = clean.count { it in '\u0600'..'\u06FF' } > clean.length / 4
        val say = {
            tts?.setLanguage(if (arabic) java.util.Locale("ar") else java.util.Locale.getDefault())
            tts?.setSpeechRate(0.95f)
            tts?.speak(clean, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "z")
            Unit
        }
        if (ttsReady) { say(); return }
        tts = android.speech.tts.TextToSpeech(this) { st ->
            if (st == android.speech.tts.TextToSpeech.SUCCESS) {
                ttsReady = true
                tts?.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onError(id: String?) {}
                    // Keep the conversation going: listen again once the reply has been spoken.
                    override fun onDone(id: String?) { runOnUiThread { if (voiceOn) listen() } }
                })
                say()
            }
        }
    }

    override fun onDestroy() { tts?.shutdown(); player.stop(); voice.release(); super.onDestroy() }

    private var tick by mutableIntStateOf(0)
    private var settingsPage by mutableIntStateOf(0)

    private fun openPaywall() { settingsPage = 13; screen = 3 }
    private var onboardingGate by mutableStateOf(false)
    private fun finishOnboarding() {
        ui.edit().putBoolean("onboarding_done", true).apply()
        onboardingGate = false
    }
    private var renameTarget by mutableStateOf<ConversationEntity?>(null)
    private var deleteTarget by mutableStateOf<ConversationEntity?>(null)
    private val ui by lazy { getSharedPreferences("zerkso_ui", MODE_PRIVATE) }

    override fun attachBaseContext(base: android.content.Context) {
        val lang = base.getSharedPreferences("zerkso_ui", MODE_PRIVATE).getString("lang", "").orEmpty()
        if (lang.isEmpty()) return super.attachBaseContext(base)
        val config = android.content.res.Configuration(base.resources.configuration)
        config.setLocale(java.util.Locale(lang))
        super.attachBaseContext(base.createConfigurationContext(config))
    }
    override fun onResume() {
        super.onResume()
        tick++
    }

    private fun granted(permission: String) =
        androidx.core.content.ContextCompat.checkSelfPermission(this, permission) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED

    private fun listenerEnabled() =
        androidx.core.app.NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)

    private var current by mutableStateOf<Long?>(null) // open conversation, null = new chat
    private var screen by mutableIntStateOf(0)          // 0 chat, 1 history, 2 approvals, 3 settings

    @OptIn(androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLogger.install(this)
        if (intent?.getBooleanExtra(WakeWordService.EXTRA_WAKE, false) == true) {
            window.decorView.post { openVoice() }
        }
        setVoice(false) // voice mode never survives a restart
        lockdownOn = com.aura.ai.agent.Guard.lockdown(this)
        if (getSharedPreferences("zerkso_ui", MODE_PRIVATE).getBoolean("auto_approve", false)) com.aura.ai.agent.Guard.noticeShow(this)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        // Recover tasks left behind when the process was killed.
        if (!AgentService.isRunning) lifecycleScope.launch { dao.markInterrupted() }
        // Everyone (new installs and old ones) accepts the terms once; again whenever the text changes.
        termsGate = settings.termsVersion.isEmpty()
        onboardingGate = !ui.getBoolean("onboarding_done", false)
        lifecycleScope.launch {
            try {
                val t = TermsClient.fetch()
                terms = t
                if (t.version != settings.termsVersion) termsGate = true
            } catch (e: Exception) { /* offline: keep what was accepted */ }
        }
        lifecycleScope.launch {
            if (System.currentTimeMillis() - settings.lastUpdateCheck < 12 * 3600_000L) return@launch
            val latest = UpdateChecker.latest() ?: return@launch
            settings.lastUpdateCheck = System.currentTimeMillis()
            val current = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "0" } catch (e: Exception) { "0" }
            if (UpdateChecker.isNewer(latest.first, current) && latest.first != settings.dismissedUpdate) {
                updateUrl = latest.second
                updateTag = latest.first
            }
        }
        setContent {
            val dark = when (themeMode) {
                "dark" -> true
                "light" -> false
                else -> androidx.compose.foundation.isSystemInDarkTheme()
            }
            val windowSize = androidx.compose.material3.windowsizeclass.calculateWindowSizeClass(this)
            val expanded = windowSize.widthSizeClass ==
                androidx.compose.material3.windowsizeclass.WindowWidthSizeClass.Expanded
            MaterialTheme(colorScheme = if (dark) AuraColors else AuraLightColors,
                typography = AuraTypography, shapes = AuraShapes) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    if (termsGate) TermsScreen() else if (onboardingGate) OnboardingScreen(firstRun = true) { finishOnboarding() } else {
                        // On wide screens (tablets, foldables) the app keeps a comfortable reading width, centred.
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                            Box(Modifier.widthIn(max = if (expanded) 1400.dp else 760.dp).fillMaxSize()) { App(expanded) }
                        }
                        if (voiceScreen) VoiceScreen(voice, { closeVoice() }, { closeVoice(); openPaywall() })
                        updateTag?.let { tag ->
                            AlertDialog(
                                onDismissRequest = { settings.dismissedUpdate = tag; updateTag = null },
                                title = { Text(stringResource(R.string.update_title)) },
                                text = { Text(stringResource(R.string.update_body, tag)) },
                                confirmButton = {
                                    TextButton(onClick = {
                                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(updateUrl)))
                                        updateTag = null
                                    }) { Text(stringResource(R.string.update_download)) }
                                },
                                dismissButton = {
                                    TextButton(onClick = { settings.dismissedUpdate = tag; updateTag = null }) { Text(stringResource(R.string.update_later)) }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    // ---------- actions ----------

    /** Google ID tokens last about an hour; renew quietly before using the server. */
    private suspend fun refreshSession() {
        if (settings.hasKey() || !settings.signedIn) return
        if (System.currentTimeMillis() - settings.idTokenTime < 40 * 60_000L) return
        auth.signIn(this, silent = true)
    }

    /** Runs a server call with a fresh Google token; if the server still says 401, signs in silently once more and retries. */
    private suspend fun <T> withFreshToken(block: suspend () -> T): T {
        refreshSession()
        return try {
            block()
        } catch (e: java.io.IOException) {
            if (e.message?.contains("401") == true && !settings.hasKey() && settings.signedIn) {
                auth.signIn(this, silent = true)
                block()
            } else throw e
        }
    }

    private val pendingImages = mutableStateListOf<String>()
    private var pendingText by mutableStateOf("")
    private var pendingName by mutableStateOf("")

    private fun toDataUrl(bitmap: android.graphics.Bitmap): String {
        val max = 800f
        val k = minOf(1f, max / maxOf(bitmap.width, bitmap.height))
        val small = if (k < 1f) android.graphics.Bitmap.createScaledBitmap(
            bitmap, (bitmap.width * k).toInt(), (bitmap.height * k).toInt(), true) else bitmap
        val out = java.io.ByteArrayOutputStream()
        small.compress(android.graphics.Bitmap.CompressFormat.JPEG, 70, out)
        return "data:image/jpeg;base64," + android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
    }

    private fun addUri(uri: Uri) {
        try {
            val type = contentResolver.getType(uri).orEmpty()
            if (type.startsWith("image/")) {
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
                val opts = android.graphics.BitmapFactory.Options().apply {
                    inSampleSize = maxOf(1, maxOf(bounds.outWidth, bounds.outHeight) / 1600)
                }
                val bmp = contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, opts) }
                if (bmp != null && pendingImages.size < 4) pendingImages.add(toDataUrl(bmp))
            } else {
                val text = contentResolver.openInputStream(uri)?.use { it.readBytes().let { b -> String(b, 0, minOf(b.size, 30_000)) } }.orEmpty()
                pendingName = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
                pendingText = text
            }
        } catch (e: Exception) {
            android.widget.Toast.makeText(this, getString(R.string.file_read_failed), android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    private val pickPhoto =
        registerForActivityResult(ActivityResultContracts.GetContent()) { it?.let(::addUri) }
    private val pickFile =
        registerForActivityResult(ActivityResultContracts.GetContent()) { it?.let(::addUri) }
    private val takePhoto =
        registerForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
            if (bmp != null && pendingImages.size < 4) pendingImages.add(toDataUrl(bmp))
        }

    private var termsGate by mutableStateOf(false)
    private var terms by mutableStateOf<Terms?>(null)
    private var updateTag by mutableStateOf<String?>(null)
    private var updateUrl by mutableStateOf("")

    private var themeMode by mutableStateOf(
        getSharedPreferences("zerkso_ui", MODE_PRIVATE).getString("theme_mode", "system") ?: "system")
    private var missionOn by mutableStateOf(false)
    private var replyOn by mutableStateOf(false)

    private fun send(prompt: String, images: List<String> = emptyList(), voice: Boolean = false, mission: Boolean = false, reply: Boolean = false) = lifecycleScope.launch {
        refreshSession()
        val conversation = current
            ?: dao.insertConversation(ConversationEntity(title = prompt.take(40))).also { current = it }
        val id = engine.createTask(prompt, conversation, images, mission, reply)
        if (voice) voiceTasks.add(id)
        AgentService.run(this@MainActivity, id)
    }

    /* Retry keeps the whole task state: plan, finished steps and tool
       results stay in the saved messages; only the step budget restarts. */
    private fun retry(task: TaskEntity) = lifecycleScope.launch {
        val messages = org.json.JSONArray(task.messages)
        messages.put(org.json.JSONObject().put("role", "user")
            .put("content", com.aura.ai.agent.RETRY_MARK))
        dao.deleteApprovalsOfTask(task.id)
        dao.updateTask(task.id, messages.toString(), TaskStatus.QUEUED, "")
        refreshSession()
        AgentService.run(this@MainActivity, task.id)
    }

    private fun decide(a: ApprovalEntity, approve: Boolean) = lifecycleScope.launch {
        val status = if (approve) "approved" else "rejected"
        if (dao.decide(a.id, status, System.currentTimeMillis()) == 0) dao.expire(a.id)
        refreshSession()
        AgentService.run(this@MainActivity, a.taskId)
    }

    private fun stopAll() = lifecycleScope.launch {
        dao.cancelTasks()
        dao.cancelApprovals()
        AgentService.stop(this@MainActivity)
    }

    private fun deleteConversation(id: Long) = lifecycleScope.launch {
        dao.deleteApprovalsOf(id)
        dao.deleteTasksOf(id)
        dao.deleteConversation(id)
        if (current == id) current = null
    }

    private fun togglePin(c: ConversationEntity) = lifecycleScope.launch { dao.setPinned(c.id, !c.pinned) }

    private fun rename(id: Long, title: String) = lifecycleScope.launch { dao.renameConversation(id, title) }

    private fun shareChat(tasks: List<TaskEntity>) {
        val text = tasks.joinToString("\n\n") { "${it.prompt}\n→ ${it.result}" }
        startActivity(Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
    }

    // ---------- screens ----------

    @Composable
    private fun App(expanded: Boolean = false) {
        val approvals by remember { dao.pendingApprovals() }.collectAsState(emptyList())
        val drawer = rememberDrawerState(DrawerValue.Closed)
        val scope = rememberCoroutineScope()
        androidx.activity.compose.BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }
        androidx.activity.compose.BackHandler(enabled = screen != 0 && !drawer.isOpen) { screen = 0 }
        val openDrawer: () -> Unit = { scope.launch { drawer.open() } }
        if (expanded) {
            // Tablet / unfolded foldable: conversations stay visible beside the chat.
            Row(Modifier.fillMaxSize().safeDrawingPadding()) {
                Box(Modifier.width(320.dp).fillMaxHeight()) {
                    DrawerContent(approvals.size) {}
                }
                Box(Modifier.weight(1f).fillMaxHeight()) { MainContent(approvals, openDrawer, showMenu = false) }
            }
        } else {
        ModalNavigationDrawer(
            drawerState = drawer,
            drawerContent = { DrawerContent(approvals.size) { scope.launch { drawer.close() } } },
        ) {
            MainContent(approvals, openDrawer, showMenu = true)
        }
        }
        approvals.firstOrNull()?.let { a ->
            AlertDialog(
                onDismissRequest = {},
                title = { Text(stringResource(R.string.approvals)) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(toolTitle(a.tool), style = MaterialTheme.typography.titleMedium)
                        Text(a.arguments)
                    }
                },
                confirmButton = { Button(onClick = { decide(a, true) }) { Text(stringResource(R.string.approve)) } },
                dismissButton = { OutlinedButton(onClick = { decide(a, false) }) { Text(stringResource(R.string.reject)) } },
            )
        }
        renameTarget?.let { c ->
            var text by remember(c.id) { mutableStateOf(c.title) }
            AlertDialog(
                onDismissRequest = { renameTarget = null },
                title = { Text(stringResource(R.string.m_rename)) },
                text = { OutlinedTextField(text, { text = it.take(60) }, singleLine = true) },
                confirmButton = {
                    TextButton(onClick = { if (text.isNotBlank()) rename(c.id, text.trim()); renameTarget = null }) {
                        Text(stringResource(R.string.m_ok))
                    }
                },
                dismissButton = { TextButton(onClick = { renameTarget = null }) { Text(stringResource(R.string.m_cancel)) } },
            )
        }
        deleteTarget?.let { c ->
            AlertDialog(
                onDismissRequest = { deleteTarget = null },
                title = { Text(stringResource(R.string.m_delete_q)) },
                text = { Text(c.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                confirmButton = {
                    TextButton(onClick = { deleteConversation(c.id); deleteTarget = null }) {
                        Text(stringResource(R.string.m_delete), color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text(stringResource(R.string.m_cancel)) } },
            )
        }
    }


    @Composable
    private fun MainContent(approvals: List<ApprovalEntity>, openDrawer: () -> Unit, showMenu: Boolean) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            if (screen != 0 && showMenu) {
                IconButton(onClick = openDrawer) { Icon(Icons.Filled.Menu, stringResource(R.string.cd_menu)) }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                    val reducedMotion = rememberReducedMotion()
                    androidx.compose.animation.AnimatedContent(
                        targetState = screen, label = "screen",
                        transitionSpec = {
                            val ms = if (reducedMotion) 0 else 260
                            (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(ms)) +
                                androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(ms)) { it / 24 })
                                .togetherWith(androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(ms)))
                        },
                    ) { s ->
                        when (s) {
                            0 -> ChatScreen(openDrawer)
                            2 -> ApprovalsScreen(approvals)
                            else -> SettingsScreen()
                        }
                    }
                }
            }
        }

    @Composable
    private fun ConversationMenu(expanded: Boolean, c: ConversationEntity, onClose: () -> Unit) {
        DropdownMenu(expanded = expanded, onDismissRequest = onClose) {
            DropdownMenuItem(
                text = { Text(stringResource(if (c.pinned) R.string.m_unpin else R.string.m_pin)) },
                trailingIcon = { Icon(Icons.Filled.Star, null) },
                onClick = { onClose(); togglePin(c) },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.m_rename)) },
                trailingIcon = { Icon(Icons.Filled.Edit, null) },
                onClick = { onClose(); renameTarget = c },
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.m_delete), color = MaterialTheme.colorScheme.error) },
                trailingIcon = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) },
                onClick = { onClose(); deleteTarget = c },
            )
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun DrawerContent(approvalCount: Int, close: () -> Unit) {
        val conversations by remember { dao.conversations() }.collectAsState(emptyList())
        var query by remember { mutableStateOf("") }
        val shown = remember(conversations, query) { conversations.filter { it.title.contains(query.trim(), ignoreCase = true) } }
        ModalDrawerSheet {
            Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                Box(Modifier.padding(vertical = 16.dp)) { Brand() }
                Text(stringResource(R.string.m_recents), fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    items(shown, key = { it.id }) { c ->
                        Box(Modifier.animateItem()) {
                        var menu by remember { mutableStateOf(false) }
                        val selected = current == c.id && screen == 0
                        Box {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent,
                                modifier = Modifier.fillMaxWidth().combinedClickable(
                                    onClick = { current = c.id; screen = 0; close() },
                                    onLongClick = { menu = true },
                                ),
                            ) {
                                Row(Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    if (c.pinned) {
                                        Icon(Icons.Filled.Star, stringResource(R.string.cd_pinned), Modifier.size(14.dp),
                                            tint = MaterialTheme.colorScheme.primary)
                                        Spacer(Modifier.width(6.dp))
                                    }
                                    Text(c.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            ConversationMenu(menu, c) { menu = false }
                        }
                        }
                    }
                    item {
                        Spacer(Modifier.height(20.dp))
                        Text(stringResource(R.string.m_more), fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        DrawerItem(Icons.Filled.CheckCircle,
                            stringResource(R.string.approvals) + " ($approvalCount)") { screen = 2; close() }
                        DrawerItem(Icons.Filled.Build, stringResource(R.string.s_connectors)) {
                            settingsPage = 5; screen = 3; close()
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledIconButton(onClick = { current = null; screen = 0; close() }) {
                        Icon(Icons.Filled.Edit, stringResource(R.string.new_chat))
                    }
                    TextField(
                        value = query, onValueChange = { query = it },
                        modifier = Modifier.weight(1f), singleLine = true,
                        placeholder = { Text(stringResource(R.string.m_search)) },
                        leadingIcon = { Icon(Icons.Filled.Search, null) },
                        shape = RoundedCornerShape(24.dp),
                        colors = TextFieldDefaults.colors(
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                    )
                    FilledTonalIconButton(onClick = { settingsPage = 0; screen = 3; close() }) {
                        Icon(Icons.Filled.Settings, stringResource(R.string.settings))
                    }
                }
            }
        }
    }

    @Composable
    private fun DrawerItem(icon: ImageVector, title: String, onClick: () -> Unit) {
        val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).pressScale(interaction)
                .clickable(interactionSource = interaction, indication = null, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null)
            Spacer(Modifier.width(14.dp))
            Text(title)
        }
    }

    @Composable
    private fun ChatScreen(openDrawer: () -> Unit) {
        val tasks by remember(current) { dao.tasksOf(current ?: -1L) }.collectAsState(emptyList())
        val recent by remember { dao.tasks() }.collectAsState(emptyList())
        LaunchedEffect(tasks) {
            val t = tasks.lastOrNull()
            if (voiceOn && t != null && t.status == TaskStatus.DONE && t.id in voiceTasks && t.id != spokenTask && t.result.isNotBlank()) {
                spokenTask = t.id
                speak(t.result)
            }
        }
        val busy = recent.any {
            it.status == TaskStatus.QUEUED || it.status == TaskStatus.RUNNING || it.status == TaskStatus.WAITING
        }
        var input by remember { mutableStateOf("") }
        val convs by remember { dao.conversations() }.collectAsState(emptyList())
        val conv = convs.firstOrNull { it.id == current }
        var chatMenu by remember { mutableStateOf(false) }
        var showOutline by remember { mutableStateOf(false) }
        if (showOutline) {
            AlertDialog(
                onDismissRequest = { showOutline = false },
                title = { Text(stringResource(R.string.m_outline)) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        tasks.forEachIndexed { i, t -> Text("${i + 1}. ${t.prompt.take(120)}") }
                    }
                },
                confirmButton = { TextButton(onClick = { showOutline = false }) { Text(stringResource(R.string.m_ok)) } },
            )
        }

        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = openDrawer) { Icon(Icons.Filled.Menu, stringResource(R.string.cd_menu)) }
                Brand()
                Spacer(Modifier.weight(1f))
                if (busy) TextButton(onClick = { stopAll() }) { Text(stringResource(R.string.stop)) }
                Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                    Row {
                        Box {
                            IconButton(onClick = { chatMenu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.cd_more)) }
                            DropdownMenu(expanded = chatMenu, onDismissRequest = { chatMenu = false }) {
                                Text(conv?.title ?: stringResource(R.string.new_chat),
                                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp), fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                DropdownMenuItem(
                                    enabled = conv != null,
                                    text = { Text(stringResource(if (conv?.pinned == true) R.string.m_unpin else R.string.m_pin)) },
                                    trailingIcon = { Icon(Icons.Filled.Star, null) },
                                    onClick = { chatMenu = false; conv?.let { togglePin(it) } },
                                )
                                DropdownMenuItem(
                                    enabled = tasks.isNotEmpty(),
                                    text = { Text(stringResource(R.string.m_share)) },
                                    trailingIcon = { Icon(Icons.Filled.Share, null) },
                                    onClick = { chatMenu = false; shareChat(tasks) },
                                )
                                DropdownMenuItem(
                                    enabled = conv != null,
                                    text = { Text(stringResource(R.string.m_rename)) },
                                    trailingIcon = { Icon(Icons.Filled.Edit, null) },
                                    onClick = { chatMenu = false; renameTarget = conv },
                                )
                                DropdownMenuItem(
                                    enabled = tasks.isNotEmpty(),
                                    text = { Text(stringResource(R.string.m_outline)) },
                                    trailingIcon = { Icon(Icons.AutoMirrored.Filled.ListIcon, null) },
                                    onClick = { chatMenu = false; showOutline = true },
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    enabled = conv != null,
                                    text = { Text(stringResource(R.string.m_delete), color = MaterialTheme.colorScheme.error) },
                                    trailingIcon = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                    onClick = { chatMenu = false; deleteTarget = conv },
                                )
                            }
                        }
                        IconButton(onClick = { current = null }) { Icon(Icons.Filled.Edit, stringResource(R.string.new_chat)) }
                        IconButton(onClick = { showOutline = true }, enabled = tasks.isNotEmpty()) {
                            Icon(Icons.AutoMirrored.Filled.ListIcon, stringResource(R.string.m_outline))
                        }
                    }
                }
            }
            if (!settings.hasKey() && !settings.signedIn) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth().clickable { screen = 3 },
                ) { Text(stringResource(R.string.key_missing), Modifier.padding(12.dp)) }
                Spacer(Modifier.height(6.dp))
            }
            if (tasks.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Orb(VoicePhase.LISTENING, 0f, 150.dp)
                        Text(stringResource(R.string.empty_chat),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f))
                        Spacer(Modifier.height(8.dp))
                        listOf(R.string.sugg1, R.string.sugg2, R.string.sugg3).forEach { id ->
                            val t = stringResource(id)
                            Surface(shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth(0.9f).clickable { input = t }) {
                                Text(t, Modifier.padding(horizontal = 14.dp, vertical = 10.dp), fontSize = 14.sp)
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(),
                    reverseLayout = true,
                    contentPadding = PaddingValues(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(tasks, key = { it.id }) { Box(Modifier.animateItem()) { TaskBubbles(it) } }
                }
            }
            if (pendingImages.isNotEmpty() || pendingText.isNotEmpty()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        (if (pendingImages.isNotEmpty()) "🖼 ${pendingImages.size}  " else "") +
                            (if (pendingText.isNotEmpty()) "📄 $pendingName" else ""),
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { pendingImages.clear(); pendingText = ""; pendingName = "" }) { Text("✕") }
                }
            }
            var menu by remember { mutableStateOf(false) }
            if (missionOn) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.mission_chip), Modifier.weight(1f), color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
                TextButton(onClick = { missionOn = false }) { Text("✕") }
            }
            if (replyOn) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.reply_chip), Modifier.weight(1f), color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
                TextButton(onClick = { replyOn = false }) { Text("✕") }
            }
            if (lockdownOn) Text("🚨 " + stringResource(R.string.panic_banner), color = MaterialTheme.colorScheme.error)
            if (voiceOn) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("🎙 " + stringResource(R.string.voice_banner), Modifier.weight(1f), color = MaterialTheme.colorScheme.primary)
                TextButton(onClick = { setVoice(false) }) { Text(stringResource(R.string.voice_exit)) }
            }
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            ) {
                Row(
                    Modifier.padding(start = 4.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Box {
                        TextButton(onClick = { menu = true }, contentPadding = PaddingValues(0.dp),
                            modifier = Modifier.size(48.dp)) { Icon(Icons.Filled.Add, stringResource(R.string.cd_attach)) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("📷  " + stringResource(R.string.attach_camera)) },
                                onClick = { menu = false; takePhoto.launch(null) })
                            DropdownMenuItem(text = { Text("🖼  " + stringResource(R.string.attach_photos)) },
                                onClick = { menu = false; pickPhoto.launch("image/*") })
                            DropdownMenuItem(text = { Text("📄  " + stringResource(R.string.attach_files)) },
                                onClick = { menu = false; pickFile.launch("*/*") })
                            DropdownMenuItem(text = { Text("✉️  " + stringResource(R.string.reply_menu)) },
                                onClick = { menu = false; replyOn = !replyOn })
                            DropdownMenuItem(text = { Text("📋  " + stringResource(R.string.mission_menu)) },
                                onClick = {
                                    menu = false
                                    if (settings.hasKey() || settings.planMission) missionOn = !missionOn
                                    else android.widget.Toast.makeText(this@MainActivity, getString(R.string.mission_paid), android.widget.Toast.LENGTH_LONG).show()
                                })
                            DropdownMenuItem(text = { Text("🔌  " + stringResource(R.string.phone_access)) },
                                onClick = { menu = false; screen = 3 })
                        }
                    }
                    TextField(
                        value = input,
                        onValueChange = { input = it.take(4000) },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text(stringResource(R.string.hint)) },
                        maxLines = 5,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                    )
                    TextButton(onClick = { openVoice() }, contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.size(44.dp)) { Text("🎤", fontSize = 20.sp) }
                    val canSend = input.isNotBlank() || pendingImages.isNotEmpty() || pendingText.isNotEmpty()
                    Button(
                        enabled = canSend,
                        onClick = {
                            val text = (input.trim() + if (pendingText.isNotEmpty())
                                "\n\n[file: $pendingName]\n$pendingText" else "").ifBlank { "?" }
                            send(text, pendingImages.toList(), mission = missionOn, reply = replyOn)
                            missionOn = false
                            input = ""; pendingImages.clear(); pendingText = ""; pendingName = ""
                        },
                        shape = CircleShape,
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.size(44.dp),
                    ) { Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.cd_send)) }
                }
            }
        }
    }

    @Composable
    private fun TaskBubbles(task: TaskEntity) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BubbleRow(mine = true) { SelectionContainer { Text(task.prompt) } }
            BubbleRow(mine = false) {
              Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val progress = remember(task.messages) {
                    com.aura.ai.agent.TaskProgressParser.parse(task.messages)
                }
                if (progress != null && task.status != TaskStatus.DONE) {
                    Text(stringResource(R.string.step_x_of_y, progress.current, progress.total),
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                    LinearProgressIndicator(
                        progress = { progress.current.toFloat() / progress.total },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                when (task.status) {
                    TaskStatus.DONE -> SelectionContainer { Text(task.result) }
                    TaskStatus.FAILED -> Column {
                        Text(task.result.ifBlank { "Error" }, color = MaterialTheme.colorScheme.error)
                        if (task.result.contains("Plan limit reached")) {
                            Button(onClick = { openPaywall() }) { Text(stringResource(R.string.pw_upgrade_btn)) }
                        }
                        TextButton(onClick = { retry(task) }) { Text(stringResource(R.string.retry)) }
                    }
                    TaskStatus.WAITING -> Text(stringResource(R.string.waiting))
                    TaskStatus.CANCELLED -> Text(stringResource(R.string.cancelled))
                    else -> Row(verticalAlignment = Alignment.CenterVertically) {
                        TypingDots()
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.thinking), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
              }
            }
            if (task.info.isNotBlank() && (task.status == TaskStatus.DONE || task.status == TaskStatus.FAILED)) {
                Text(
                    task.info,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                )
            }
        }
    }

    @Composable
    private fun Brand() {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OrbLogo(24.dp)
            Spacer(Modifier.width(10.dp))
            Text("Zerkso", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
        }
    }

    @Composable
    private fun toolTitle(tool: String): String = when (tool) {
        "propose_plan" -> "📋 " + stringResource(R.string.plan_review)
        "send_reply" -> "✉️ " + stringResource(R.string.reply_review)
        else -> tool
    }

    @Composable
    private fun BubbleRow(mine: Boolean, content: @Composable () -> Unit) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
        ) {
            Surface(
                shape = RoundedCornerShape(
                    topStart = 22.dp, topEnd = 22.dp,
                    bottomStart = if (mine) 22.dp else 6.dp, bottomEnd = if (mine) 6.dp else 22.dp),
                color = if (mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                border = if (mine) null else androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(0.88f).widthIn(max = 560.dp),
            ) { Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) { content() } }
        }
    }

    @Composable
    private fun ApprovalsScreen(approvals: List<ApprovalEntity>) {
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Text(stringResource(R.string.approvals), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(8.dp))
            if (approvals.isEmpty()) Text(stringResource(R.string.no_approvals))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(approvals, key = { it.id }) { a ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth().animateItem(),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(toolTitle(a.tool), style = MaterialTheme.typography.titleMedium)
                            Text(a.arguments)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { decide(a, true) }) { Text(stringResource(R.string.approve)) }
                                OutlinedButton(onClick = { decide(a, false) }) { Text(stringResource(R.string.reject)) }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun SettingsScreen() {
        androidx.activity.compose.BackHandler(enabled = settingsPage != 0) { settingsPage = 0 }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (settingsPage == 0) {
                Text(stringResource(R.string.settings), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()) {
                    Text(settings.email.ifEmpty { stringResource(R.string.not_signed) },
                        Modifier.padding(16.dp), fontSize = 16.sp)
                }
                SettingsRow(0, Icons.Filled.Person, stringResource(R.string.s_account)) { settingsPage = 1 }
                SettingsRow(1, Icons.Filled.Star, stringResource(R.string.s_plan)) { settingsPage = 10 }
                SettingsRow(2, Icons.Filled.Face, stringResource(R.string.s_model_voice)) { settingsPage = 12 }
                SettingsRow(3, Icons.Filled.Info, stringResource(R.string.s_terms)) { settingsPage = 14 }
                SettingsRow(4, Icons.Filled.Warning, stringResource(R.string.s_errors)) { settingsPage = 15 }
                if (settings.isOwner) SettingsRow(5, Icons.Filled.Lock, stringResource(R.string.s_owner)) { settingsPage = 11 }
                SettingsRow(6, Icons.Filled.Place, stringResource(R.string.s_language)) { settingsPage = 2 }
                SettingsRow(7, Icons.Filled.Phone, stringResource(R.string.phone_access)) { settingsPage = 3 }
                SettingsRow(8, Icons.Filled.PlayArrow, stringResource(R.string.s_onboarding)) { settingsPage = 16 }
                SettingsRow(9, Icons.Filled.Favorite, stringResource(R.string.s_memory)) { settingsPage = 9 }
                SettingsRow(10, Icons.Filled.Share, stringResource(R.string.s_backup)) { settingsPage = 17 }
                SettingsRow(11, Icons.Filled.CheckCircle, stringResource(R.string.s_approvals)) { settingsPage = 8 }
                SettingsRow(12, Icons.Filled.Lock, stringResource(R.string.s_privacy)) { settingsPage = 4 }
                SettingsRow(13, Icons.Filled.Build, stringResource(R.string.s_connectors)) { settingsPage = 5 }
                SettingsRow(14, Icons.Filled.Settings, stringResource(R.string.s_advanced)) { settingsPage = 6 }
                SettingsRow(15, Icons.Filled.Star, stringResource(R.string.s_appearance)) { settingsPage = 18 }
                SettingsRow(16, Icons.Filled.Face, stringResource(R.string.wake_title)) { settingsPage = 19 }
                SettingsRow(17, Icons.Filled.Info, stringResource(R.string.s_about)) { settingsPage = 7 }
            } else {
                TextButton(onClick = { settingsPage = 0 }) { Text("← " + stringResource(R.string.settings)) }
                when (settingsPage) {
                    1 -> AccountPage()
                    2 -> LanguagePage()
                    3 -> PhonePage()
                    4 -> InfoPage(R.string.s_privacy, R.string.privacy_text)
                    5 -> InfoPage(R.string.s_connectors, R.string.connectors_text)
                    6 -> AdvancedPage()
                    8 -> SafetyPage()
                    9 -> MemoryPage()
                    10 -> PlanPage()
                    11 -> OwnerPage()
                    12 -> ModelVoicePage()
                    13 -> PaywallPage()
                    14 -> TermsPage()
                    15 -> ErrorReportPage()
                    16 -> OnboardingScreen(firstRun = false) { settingsPage = 0 }
                    17 -> BackupPage()
                    18 -> AppearancePage()
                    19 -> WakeWordPage()
                    else -> InfoPage(R.string.s_about, R.string.about_text, versionLine())
                }
            }
        }
    }

    @Composable
    private fun PlanPage() {
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        var info by remember { mutableStateOf<PlanInfo?>(null) }
        var err by remember { mutableStateOf("") }
        var loading by remember { mutableStateOf(false) }
        val load: () -> Unit = {
            scope.launch {
                loading = true
                err = ""
                try { info = withFreshToken { PlanClient(settings).fetch() } } catch (e: Exception) { err = (e.message ?: "Error").take(120) }
                loading = false
            }
        }
        androidx.compose.runtime.LaunchedEffect(Unit) { if (!settings.hasKey() && settings.signedIn) load() }
        Text(stringResource(R.string.s_plan), style = MaterialTheme.typography.titleLarge)
        if (settings.hasKey()) { Text(stringResource(R.string.plan_own_key)); return }
        if (!settings.signedIn) { Text(stringResource(R.string.not_signed)); return }
        val p = info
        if (p != null) {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(p.name, style = MaterialTheme.typography.headlineSmall)
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { if (p.budget > 0) (p.used.toFloat() / p.budget).coerceIn(0f, 1f) else 0f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(stringResource(R.string.plan_used, tokensText(p.used), tokensText(p.budget)))
                    Text(stringResource(if (p.period == "day") R.string.plan_day else R.string.plan_month),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (p.until > 0) Text(stringResource(R.string.plan_until,
                        java.text.DateFormat.getDateInstance().format(java.util.Date(p.until))))
                    val daysLeft = if (p.until > 0) ((p.until - System.currentTimeMillis()) / 86400000L).toInt() else -1
                    if (daysLeft in 0..7) Text(stringResource(R.string.plan_expiring_soon, daysLeft),
                        color = MaterialTheme.colorScheme.error)
                    Button(onClick = { openPaywall() }) { Text(stringResource(R.string.pw_upgrade_btn)) }
                }
            }
        }
        if (err.isNotEmpty()) Text(err, color = MaterialTheme.colorScheme.error)
        Button(onClick = { load() }, enabled = !loading) { Text(stringResource(R.string.plan_refresh)) }
        var confirmDelete by remember { mutableStateOf(false) }
        TextButton(onClick = { confirmDelete = true }) { Text(stringResource(R.string.delete_data), color = MaterialTheme.colorScheme.error) }
        if (confirmDelete) {
            val done = stringResource(R.string.delete_data_done)
            AlertDialog(
                onDismissRequest = { confirmDelete = false },
                title = { Text(stringResource(R.string.delete_data)) },
                text = { Text(stringResource(R.string.delete_data_body)) },
                confirmButton = {
                    TextButton(onClick = {
                        confirmDelete = false
                        scope.launch {
                            try {
                                withFreshToken { AccountClient(settings).deleteMyData() }
                                android.widget.Toast.makeText(this@MainActivity, done, android.widget.Toast.LENGTH_LONG).show()
                            } catch (e: Exception) { err = (e.message ?: "Error").take(120) }
                        }
                    }) { Text(stringResource(R.string.delete_data_yes), color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.owner_cancel)) } },
            )
        }
    }

    @Composable
    private fun ErrorReportPage() {
        var report by remember { mutableStateOf(CrashLogger.last(this@MainActivity)) }
        Text(stringResource(R.string.s_errors), style = MaterialTheme.typography.titleLarge)
        val r = report
        if (r == null) { Text(stringResource(R.string.errors_none), color = MaterialTheme.colorScheme.onSurfaceVariant); return }
        Text(stringResource(R.string.errors_hint), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
            SelectionContainer { Text(r, Modifier.padding(12.dp), fontSize = 11.sp, lineHeight = 15.sp) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, r)
                startActivity(Intent.createChooser(send, null))
            }) { Text(stringResource(R.string.errors_share)) }
            TextButton(onClick = { CrashLogger.clear(this@MainActivity); report = null }) { Text(stringResource(R.string.errors_clear)) }
        }
    }

    @Composable
    private fun TermsSections(t: Terms) {
        Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
            Text(t.disclaimer, Modifier.padding(14.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        t.sections.forEach { (h, p) ->
            Text(h, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Text(p, style = MaterialTheme.typography.bodyMedium)
        }
    }

    @Composable
    private fun TermsScreen() {
        var agreed by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        var attempt by remember { mutableStateOf(0) }
        val t = terms
        androidx.compose.runtime.LaunchedEffect(attempt, t == null) {
            if (t == null) {
                failed = false
                try { terms = TermsClient.fetch() } catch (e: Exception) { failed = true }
            }
        }
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
            Brand()
            Spacer(Modifier.height(12.dp))
            if (t == null) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (failed) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.terms_failed), color = MaterialTheme.colorScheme.error)
                        Button(onClick = { attempt++ }) { Text(stringResource(R.string.retry)) }
                    } else SkeletonLines(4)
                }
            } else {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(t.title, style = MaterialTheme.typography.titleLarge)
                    TermsSections(t)
                }
                Row(Modifier.fillMaxWidth().clickable { agreed = !agreed }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(agreed, { agreed = it })
                    Text(stringResource(R.string.terms_agree), fontSize = 14.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { finishAffinity() }) { Text(stringResource(R.string.terms_exit)) }
                    Button(
                        onClick = { settings.termsVersion = t.version; settings.termsAcceptedAt = System.currentTimeMillis(); termsGate = false },
                        enabled = agreed, modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.terms_accept)) }
                }
            }
        }
    }

    @Composable
    private fun TermsPage() {
        Text(stringResource(R.string.s_terms), style = MaterialTheme.typography.titleLarge)
        if (settings.termsAcceptedAt > 0) Text(
            stringResource(R.string.terms_accepted_on, java.text.DateFormat.getDateInstance().format(java.util.Date(settings.termsAcceptedAt))),
            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        val t = terms
        if (t == null) SkeletonLines(5) else TermsSections(t)
    }

    @Composable
    private fun PeriodChip(label: String, selected: Boolean, onClick: () -> Unit) {
        Surface(
            shape = RoundedCornerShape(50),
            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            border = androidx.compose.foundation.BorderStroke(1.dp,
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.clickable(onClick = onClick),
        ) { Text(label, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), fontSize = 14.sp) }
    }

    @Composable
    private fun PaywallPage() {
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        var info by remember { mutableStateOf<PlanInfo?>(null) }
        var err by remember { mutableStateOf("") }
        var months by remember { mutableStateOf(1) }
        var picked by remember { mutableStateOf<CatalogPlan?>(null) }
        androidx.compose.runtime.LaunchedEffect(Unit) {
            if (!settings.hasKey() && settings.signedIn) {
                try { info = withFreshToken { PlanClient(settings).fetch() } } catch (e: Exception) { err = (e.message ?: "Error").take(120) }
            }
        }
        Text(stringResource(R.string.pw_title), style = MaterialTheme.typography.titleLarge)
        if (settings.hasKey()) { Text(stringResource(R.string.plan_own_key)); return }
        if (!settings.signedIn) { Text(stringResource(R.string.not_signed)); return }
        val p = info
        if (p == null) {
            if (err.isEmpty()) SkeletonLines(4) else Text(err, color = MaterialTheme.colorScheme.error)
            return
        }
        if (p.used >= p.budget) Text(stringResource(R.string.pw_limit), color = MaterialTheme.colorScheme.error)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PeriodChip(stringResource(R.string.pw_m1), months == 1) { months = 1 }
            PeriodChip(stringResource(R.string.pw_m6), months == 6) { months = 6 }
            PeriodChip(stringResource(R.string.pw_m12), months == 12) { months = 12 }
        }
        p.catalog.forEach { c ->
            val current = c.key == p.plan
            val price = c.prices[months]
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = androidx.compose.foundation.BorderStroke(if (current) 1.5.dp else 1.dp,
                    if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(c.name, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                        if (current) Text(stringResource(R.string.pw_current), color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
                    }
                    if (price != null) {
                        val unit = stringResource(R.string.pw_egp)
                        Text(
                            price.toString() + " " + unit + (if (months == 1) " " + stringResource(R.string.pw_per_month)
                            else " · " + stringResource(R.string.pw_every, months)),
                            style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
                        )
                        val monthly = c.prices[1]
                        if (months > 1 && monthly != null && monthly > 0) {
                            val save = Math.round((1.0 - price.toDouble() / (monthly * months)) * 100).toInt()
                            Text((price / months).toString() + " " + unit + " " + stringResource(R.string.pw_per_month) +
                                (if (save > 0) " · " + stringResource(R.string.pw_save, save) else ""),
                                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else Text(stringResource(R.string.pw_free_price), style = MaterialTheme.typography.titleMedium)
                    c.features.forEach { f -> Text("✓  $f", fontSize = 14.sp) }
                    if (price != null && !current) Button(onClick = { picked = c }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.pw_subscribe))
                    }
                }
            }
        }
        picked?.let { c ->
            val amount = c.prices[months] ?: 0
            val clip = androidx.compose.ui.platform.LocalClipboardManager.current
            val how = p.pay.ifBlank { stringResource(R.string.pw_no_pay) }
            AlertDialog(
                onDismissRequest = { picked = null },
                title = { Text(c.name + " · " + amount + " " + stringResource(R.string.pw_egp)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.pw_how), color = MaterialTheme.colorScheme.primary)
                        SelectionContainer { Text(how) }
                        if (p.me.isNotEmpty()) SelectionContainer { Text(stringResource(R.string.pw_your_email, p.me)) }
                        Text(stringResource(R.string.pw_note), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                confirmButton = { TextButton(onClick = { picked = null }) { Text(stringResource(R.string.pw_close)) } },
                dismissButton = {
                    TextButton(onClick = { clip.setText(androidx.compose.ui.text.AnnotatedString(how)) }) { Text(stringResource(R.string.pw_copy)) }
                },
            )
        }
    }

    @Composable
    private fun ChoiceCard(
        selected: Boolean, enabled: Boolean, title: String, subtitle: String, onClick: () -> Unit,
        trailing: @Composable () -> Unit = {},
    ) {
        val choiceInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            border = androidx.compose.foundation.BorderStroke(
                if (selected) 1.5.dp else 1.dp,
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth().pressScale(choiceInteraction)
                .clickable(interactionSource = choiceInteraction, indication = null, onClick = onClick),
        ) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, fontSize = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.45f))
                    Text(subtitle, fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.5f))
                }
                if (!enabled) Text("🔒", fontSize = 16.sp)
                if (selected) Text("✓", color = MaterialTheme.colorScheme.primary, fontSize = 18.sp)
                trailing()
            }
        }
    }

    @Composable
    private fun ModelVoicePage() {
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        var info by remember { mutableStateOf<PlanInfo?>(null) }
        var err by remember { mutableStateOf("") }
        var tier by remember { mutableStateOf(settings.modelTier) }
        var voiceId by remember { mutableStateOf(settings.voiceId) }
        var playing by remember { mutableStateOf("") }
        var sample by remember { mutableStateOf<Job?>(null) }
        val sampleText = stringResource(R.string.mv_sample)
        val locked = stringResource(R.string.mv_locked)
        val failed = stringResource(R.string.mv_preview_fail)
        androidx.compose.runtime.LaunchedEffect(Unit) {
            if (!settings.hasKey() && settings.signedIn) {
                try { info = withFreshToken { PlanClient(settings).fetch() } } catch (e: Exception) { err = (e.message ?: "Error").take(120) }
            }
        }
        Text(stringResource(R.string.s_model_voice), style = MaterialTheme.typography.titleLarge)
        if (settings.hasKey()) { Text(stringResource(R.string.plan_own_key)); return }
        if (!settings.signedIn) { Text(stringResource(R.string.not_signed)); return }
        val p = info
        if (p == null) {
            if (err.isEmpty()) SkeletonLines(4) else Text(err, color = MaterialTheme.colorScheme.error)
            return
        }
        Text(stringResource(R.string.mv_model), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        p.tiers.forEach { t ->
            ChoiceCard(tier == t.key, t.allowed, t.name, stringResource(R.string.mv_weight, t.weight), {
                if (t.allowed) { tier = t.key; settings.modelTier = t.key }
                else android.widget.Toast.makeText(this@MainActivity, locked, android.widget.Toast.LENGTH_SHORT).show()
            })
        }
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.mv_voice), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        if (p.plan == "free") Text(stringResource(R.string.mv_free_voice), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        p.voices.forEach { v ->
            ChoiceCard(voiceId == v.id, v.allowed, v.id, v.style, {
                if (v.allowed) { voiceId = v.id; settings.voiceId = v.id }
                else android.widget.Toast.makeText(this@MainActivity, locked, android.widget.Toast.LENGTH_SHORT).show()
            }) {
                if (v.allowed) TextButton(onClick = {
                    sample?.cancel()
                    sample = scope.launch {
                        playing = v.id
                        val ok = try { VoicePlayer(settings).stream(sampleText, {}, v.id) } catch (e: java.io.IOException) { false }
                        if (!ok) android.widget.Toast.makeText(this@MainActivity, failed, android.widget.Toast.LENGTH_SHORT).show()
                        playing = ""
                    }
                }, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(40.dp)) {
                    if (playing == v.id) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Icon(Icons.Filled.PlayArrow, stringResource(R.string.cd_play_sample))
                }
            }
        }
    }

    @Composable
    private fun OwnerPage() {
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        var data by remember { mutableStateOf<OwnerOverview?>(null) }
        var err by remember { mutableStateOf("") }
        var loading by remember { mutableStateOf(false) }
        var editing by remember { mutableStateOf<String?>(null) } // email being edited; "" means a new subscriber
        val load: () -> Unit = {
            scope.launch {
                loading = true
                err = ""
                try { data = withFreshToken { OwnerClient(settings).overview() } } catch (e: Exception) { err = (e.message ?: "Error").take(120) }
                loading = false
            }
        }
        androidx.compose.runtime.LaunchedEffect(Unit) { load() }
        Text(stringResource(R.string.s_owner), style = MaterialTheme.typography.titleLarge)
        data?.let { d ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(R.string.owner_users to d.users, R.string.owner_paid to d.paid, R.string.owner_active to d.activeToday).forEach { (label, n) ->
                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.weight(1f)) {
                        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(n.toString(), style = MaterialTheme.typography.headlineMedium)
                            Text(stringResource(label), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (!d.persistent) Text(stringResource(R.string.owner_temp), color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
            Button(onClick = { editing = "" }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.owner_add)) }
            OutlinedButton(onClick = {
                scope.launch {
                    try {
                        val csv = withFreshToken { OwnerClient(settings).exportCsv() }
                        val share = Intent(Intent.ACTION_SEND).setType("text/csv")
                            .putExtra(Intent.EXTRA_TEXT, csv)
                            .putExtra(Intent.EXTRA_SUBJECT, "zerkso-users.csv")
                        startActivity(Intent.createChooser(share, null))
                    } catch (e: Exception) { err = (e.message ?: "Error").take(120) }
                }
            }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.owner_export_csv)) }
            d.list.forEach { u ->
                Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth().clickable { editing = u.email }) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(u.email, fontSize = 15.sp)
                        Text(u.name + (if (u.until > 0) " · " + java.text.DateFormat.getDateInstance().format(java.util.Date(u.until)) else ""),
                            color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { if (u.budget > 0) (u.used.toFloat() / u.budget).coerceIn(0f, 1f) else 0f },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(tokensText(u.used) + " / " + tokensText(u.budget) + (if (u.last > 0) " · " + agoText(u.last) else ""),
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (err.isNotEmpty()) Text(err, color = MaterialTheme.colorScheme.error)
        Button(onClick = { load() }, enabled = !loading) { Text(stringResource(R.string.plan_refresh)) }
        editing?.let { email ->
            ActivateDialog(email, onDismiss = { editing = null }) { mail, plan, months ->
                scope.launch {
                    try { withFreshToken { OwnerClient(settings).setPlan(mail, plan, months) }; editing = null; load() } catch (e: Exception) { err = (e.message ?: "Error").take(120); editing = null }
                }
            }
        }
    }

    @Composable
    private fun ActivateDialog(email: String, onDismiss: () -> Unit, onConfirm: (String, String, Int) -> Unit) {
        var mail by remember { mutableStateOf(email) }
        var plan by remember { mutableStateOf("cloud") }
        var months by remember { mutableStateOf(1) }
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.owner_add)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    OutlinedTextField(mail, { mail = it }, label = { Text(stringResource(R.string.owner_email)) }, singleLine = true,
                        enabled = email.isEmpty(), modifier = Modifier.fillMaxWidth())
                    listOf("cloud" to R.string.plan_n_cloud, "sky" to R.string.plan_n_sky, "orbit" to R.string.plan_n_orbit, "free" to R.string.plan_n_free)
                        .forEach { (k, label) -> LangChoice(stringResource(label), plan == k) { plan = k } }
                    if (plan != "free") listOf(1 to R.string.owner_m1, 6 to R.string.owner_m6, 12 to R.string.owner_m12)
                        .forEach { (m, label) -> LangChoice(stringResource(label), months == m) { months = m } }
                }
            },
            confirmButton = {
                TextButton(onClick = { onConfirm(mail.trim().lowercase(), plan, months) }, enabled = mail.contains("@")) {
                    Text(stringResource(R.string.owner_activate))
                }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.owner_cancel)) } },
        )
    }

    private fun agoText(ms: Long): String {
        val m = (System.currentTimeMillis() - ms) / 60_000
        return when {
            m < 1 -> "now"
            m < 60 -> "${m}m"
            m < 1440 -> "${m / 60}h"
            else -> "${m / 1440}d"
        }
    }

    private fun tokensText(n: Long): String = when {
        n >= 1_000_000_000_000L -> "∞" // owner accounts have no limit
        n >= 1_000_000 -> String.format(java.util.Locale.US, "%.1fM", n / 1_000_000.0)
        n >= 1_000 -> (n / 1_000).toString() + "K"
        else -> n.toString()
    }

    private fun versionLine(): String = try {
        "Zerkso AI " + packageManager.getPackageInfo(packageName, 0).versionName
    } catch (e: Exception) { "Zerkso AI" }

    @Composable
    private fun SettingsRow(index: Int, icon: ImageVector, title: String, onClick: () -> Unit) {
        val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        Surface(
            shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceVariant,
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth().staggerIn(index).pressScale(interaction)
                .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        ) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(14.dp))
                Text(title, fontSize = 16.sp, modifier = Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    @Composable
    private fun InfoPage(title: Int, body: Int, extra: String = "") {
        Text(stringResource(title), style = MaterialTheme.typography.titleLarge)
        if (extra.isNotEmpty()) Text(extra, color = MaterialTheme.colorScheme.primary)
        Text(stringResource(body))
    }

    @Composable
    private fun LangChoice(label: String, selected: Boolean, onClick: () -> Unit) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = selected, onClick = onClick)
            Text(label)
        }
    }

    @Composable
    private fun LanguagePage() {
        var uiLang by remember { mutableStateOf(ui.getString("lang", "") ?: "") }
        var agentLang by remember { mutableStateOf(ui.getString("agent_lang", "") ?: "") }
        val options = listOf("" to R.string.lang_auto, "ar" to R.string.lang_ar, "en" to R.string.lang_en)
        Text(stringResource(R.string.ui_language), style = MaterialTheme.typography.titleMedium)
        options.forEach { (code, label) ->
            LangChoice(stringResource(label), uiLang == code) {
                if (uiLang != code) {
                    uiLang = code
                    ui.edit().putString("lang", code).apply()
                    recreate()
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.agent_language), style = MaterialTheme.typography.titleMedium)
        options.forEach { (code, label) ->
            LangChoice(stringResource(label), agentLang == code) {
                agentLang = code
                ui.edit().putString("agent_lang", code).apply()
            }
        }
    }

    @Composable
    private fun WakeWordPage() {
        var on by remember { mutableStateOf(WakeWordService.isEnabled(applicationContext)) }
        Text(stringResource(R.string.wake_title), style = MaterialTheme.typography.titleLarge)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.wake_enable), Modifier.weight(1f))
            Switch(checked = on, onCheckedChange = { wanted ->
                if (wanted && !granted(Manifest.permission.RECORD_AUDIO)) {
                    onboardingMicPermission.launch(Manifest.permission.RECORD_AUDIO)
                } else {
                    on = wanted
                    WakeWordService.setEnabled(applicationContext, wanted)
                }
            })
        }
        Text(stringResource(R.string.wake_help), fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    @Composable
    private fun AppearancePage() {
        Text(stringResource(R.string.s_appearance), style = MaterialTheme.typography.titleLarge)
        listOf(
            "system" to R.string.theme_system,
            "light" to R.string.theme_light,
            "dark" to R.string.theme_dark,
        ).forEach { (mode, label) ->
            ChoiceCard(themeMode == mode, true, stringResource(label), "", onClick = {
                themeMode = mode
                ui.edit().putString("theme_mode", mode).apply()
            })
        }
    }

    @Composable
    private fun BackupPage() {
        val scope = rememberCoroutineScope()
        val store = remember { com.aura.ai.agent.MemoryStore(applicationContext) }
        var password by remember { mutableStateOf("") }
        var status by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var pendingExport by remember { mutableStateOf<String?>(null) }
        var pendingEncrypted by remember { mutableStateOf<String?>(null) }
        var importPassword by remember { mutableStateOf("") }
        var pendingData by remember { mutableStateOf<BackupData?>(null) }

        val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/json")) { uri ->
            val text = pendingExport; pendingExport = null
            if (uri != null && text != null) {
                busy = true
                scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    val ok = runCatching {
                        contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                            ?: error("no stream")
                    }.isSuccess
                    busy = false
                    status = getString(if (ok) R.string.backup_export_done else R.string.backup_error)
                }
            }
        }
        val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
            ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                busy = true
                scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    val text = runCatching {
                        contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.readText()
                    }.getOrNull()
                    busy = false
                    when {
                        text.isNullOrBlank() -> status = getString(R.string.backup_error)
                        Backup.isEncrypted(text) -> { importPassword = ""; pendingEncrypted = text }
                        else -> runCatching { Backup.decode(text) }
                            .onSuccess { pendingData = it }
                            .onFailure { status = getString(R.string.backup_error) }
                    }
                }
            }
        }

        Text(stringResource(R.string.s_backup), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.backup_help), fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(password, { password = it }, singleLine = true,
            label = { Text(stringResource(R.string.backup_password)) },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth())
        Text(stringResource(R.string.backup_password_help), fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
            busy = true
            scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                val data = BackupData(dao.allConversations(), dao.allTasks(), dao.allNotes(), store.all())
                val plain = Backup.encode(data)
                pendingExport = if (password.isEmpty()) plain else Backup.encrypt(plain, password)
                busy = false
                val day = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
                    .format(java.util.Date())
                exportLauncher.launch("zerkso-backup-$day.json")
            }
        }) { Text(stringResource(R.string.backup_export)) }
        OutlinedButton(enabled = !busy, modifier = Modifier.fillMaxWidth(),
            onClick = { importLauncher.launch(arrayOf("*/*")) }) {
            Text(stringResource(R.string.backup_import))
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (status.isNotEmpty()) Text(status)

        pendingEncrypted?.let { sealed ->
            AlertDialog(
                onDismissRequest = { pendingEncrypted = null },
                title = { Text(stringResource(R.string.backup_enter_password)) },
                text = {
                    OutlinedTextField(importPassword, { importPassword = it }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth())
                },
                confirmButton = {
                    TextButton(onClick = {
                        val pw = importPassword
                        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                            runCatching { Backup.decode(Backup.decrypt(sealed, pw)) }
                                .onSuccess { pendingEncrypted = null; pendingData = it }
                                .onFailure { status = getString(R.string.backup_wrong_password) }
                        }
                    }) { Text(stringResource(R.string.m_ok)) }
                },
                dismissButton = {
                    TextButton(onClick = { pendingEncrypted = null }) {
                        Text(stringResource(R.string.m_cancel))
                    }
                },
            )
        }
        pendingData?.let { data ->
            AlertDialog(
                onDismissRequest = { pendingData = null },
                title = { Text(stringResource(R.string.backup_import)) },
                text = {
                    Text(stringResource(R.string.backup_confirm, data.conversations.size,
                        data.tasks.size, data.notes.size, data.memory.size))
                },
                confirmButton = {
                    TextButton(onClick = {
                        pendingData = null; busy = true
                        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                            val ok = runCatching {
                                val idMap = HashMap<Long, Long>()
                                data.conversations.forEach { c ->
                                    idMap[c.id] = dao.insertConversation(c.copy(id = 0))
                                }
                                data.tasks.forEach { t ->
                                    dao.insertTask(t.copy(id = 0,
                                        conversationId = idMap[t.conversationId] ?: 0))
                                }
                                data.notes.forEach { n -> dao.insertNote(NoteEntity(text = n.text)) }
                                store.restore(data.memory)
                            }.isSuccess
                            busy = false
                            status = getString(if (ok) R.string.backup_import_done else R.string.backup_error)
                        }
                    }) { Text(stringResource(R.string.backup_restore)) }
                },
                dismissButton = {
                    TextButton(onClick = { pendingData = null }) {
                        Text(stringResource(R.string.m_cancel))
                    }
                },
            )
        }
    }

    @Composable
    private fun MemoryPage() {
        val store = remember { com.aura.ai.agent.MemoryStore(applicationContext) }
        var on by remember { mutableStateOf(store.enabled()) }
        var count by remember { mutableIntStateOf(store.count()) }
        Text(stringResource(R.string.s_memory), style = MaterialTheme.typography.titleLarge)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.memory_on), Modifier.weight(1f))
            Switch(checked = on, onCheckedChange = { on = it; store.setEnabled(it) })
        }
        Text(stringResource(R.string.memory_help), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(R.string.memory_count, count))
        OutlinedButton(onClick = { store.clear(); count = 0 }) { Text(stringResource(R.string.memory_clear)) }
    }

    @Composable
    private fun SafetyPage() {
        var auto by remember { mutableStateOf(ui.getBoolean("auto_approve", false)) }
        var confirm by remember { mutableStateOf(false) }
        var accepted by remember { mutableStateOf(false) }
        Text(stringResource(R.string.s_approvals), style = MaterialTheme.typography.titleLarge)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.auto_approve), Modifier.weight(1f))
            Switch(checked = auto, onCheckedChange = {
                if (it) { accepted = false; confirm = true } else {
                    auto = false
                    com.aura.ai.agent.Guard.stopAuto(this@MainActivity)
                }
            })
        }
        Text(stringResource(R.string.auto_help), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (confirm) {
            AlertDialog(
                onDismissRequest = { confirm = false },
                title = { Text(stringResource(R.string.auto_warn_title)) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text(stringResource(R.string.auto_warn))
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.clickable { accepted = !accepted }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = accepted, onCheckedChange = { accepted = it })
                            Text(stringResource(R.string.auto_accept), fontSize = 14.sp)
                        }
                    }
                },
                confirmButton = {
                    TextButton(enabled = accepted, onClick = {
                        auto = true
                        ui.edit().putBoolean("auto_approve", true).putLong("auto_approve_at", System.currentTimeMillis()).apply()
                        com.aura.ai.agent.Guard.noticeShow(this@MainActivity)
                        confirm = false
                    }) { Text(stringResource(R.string.auto_enable), color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.m_cancel)) } },
            )
        }
        PanicSection { auto = false }
    }

    @Composable
    private fun PanicSection(onDone: () -> Unit) {
        var locked by remember { mutableStateOf(com.aura.ai.agent.Guard.lockdown(this)) }
        var ask by remember { mutableStateOf(false) }
        HorizontalDivider()
        Text("🚨 " + stringResource(R.string.panic_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(if (locked) R.string.panic_active else R.string.panic_help), fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (locked) {
            Button(onClick = { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://myaccount.google.com/security"))) }) {
                Text(stringResource(R.string.panic_google))
            }
            OutlinedButton(onClick = { startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) {
                Text(stringResource(R.string.panic_access))
            }
            TextButton(onClick = {
                com.aura.ai.agent.Guard.endLockdown(this); locked = false; lockdownOn = false
            }) { Text(stringResource(R.string.panic_end)) }
        } else {
            Button(
                onClick = { ask = true },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            ) { Text("🚨 " + stringResource(R.string.panic_button)) }
        }
        if (ask) AlertDialog(
            onDismissRequest = { ask = false },
            title = { Text(stringResource(R.string.panic_title)) },
            text = { Text(stringResource(R.string.panic_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    com.aura.ai.agent.Guard.panic(this); locked = true; lockdownOn = true; ask = false; onDone()
                }) { Text(stringResource(R.string.panic_button), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { ask = false }) { Text(stringResource(R.string.m_cancel)) } },
        )
    }

    @Composable
    private fun AccountPage() {
        var email by remember { mutableStateOf(settings.email) }
        var message by remember { mutableStateOf("") }
        Text(stringResource(R.string.s_account), style = MaterialTheme.typography.titleLarge)
        if (email.isNotEmpty()) {
            Text(stringResource(R.string.signed_as, email))
            OutlinedButton(onClick = { settings.signOut(); email = "" }) { Text(stringResource(R.string.sign_out)) }
        } else {
            Button(onClick = {
                lifecycleScope.launch {
                    val error = auth.signIn(this@MainActivity)
                    if (error == null) { email = settings.email; message = "" } else message = error
                }
            }) { Text(stringResource(R.string.sign_in)) }
        }
        if (message.isNotEmpty()) Text(message, color = MaterialTheme.colorScheme.error)
    }


    // ---------- first-run setup guide (also available any time from Settings) ----------

    @Composable
    private fun OnboardingScreen(firstRun: Boolean, onDone: () -> Unit) {
        val refresh = tick // re-read permission states after returning from system settings
        val accessibilityOk = refresh >= 0 && com.aura.ai.agent.AuraAccessibilityService.instance != null
        val postOk = Build.VERSION.SDK_INT < 33 || granted(Manifest.permission.POST_NOTIFICATIONS)
        val notificationsOk = postOk && listenerEnabled()
        val micOk = granted(Manifest.permission.RECORD_AUDIO)
        val termuxInstalled = try { packageManager.getPackageInfo("com.termux", 0); true } catch (e: Exception) { false }
        val termuxOk = termuxInstalled && granted("com.termux.permission.RUN_COMMAND")
        val enabled = listOf(accessibilityOk, notificationsOk, micOk, termuxOk)
        // First run skips steps that are already enabled; Settings shows every step.
        var step by remember { mutableIntStateOf(enabled.indexOfFirst { !it }.let { if (it < 0) enabled.size else it }) }
        val advance = {
            step = enabled.indices.firstOrNull { it > step && !enabled[it] } ?: enabled.size
        }
        val columnModifier = if (firstRun)
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)
        else Modifier.fillMaxWidth()
        Column(columnModifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(stringResource(R.string.onboarding_title), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.onboarding_subtitle), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!firstRun) {
                for (i in enabled.indices) OnboardingStepCard(i, enabled[i], termuxInstalled)
                Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.onboarding_done_btn))
                }
            } else if (step >= enabled.size) {
                Icon(Icons.Filled.CheckCircle, stringResource(R.string.granted),
                    tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
                Text(stringResource(R.string.onboarding_all_done))
                Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.onboarding_finish))
                }
            } else {
                LinearProgressIndicator(
                    progress = { (step + 1).toFloat() / enabled.size },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.onboarding_step_of, step + 1, enabled.size),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                OnboardingStepCard(step, enabled[step], termuxInstalled)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = advance) { Text(stringResource(R.string.onboarding_skip_step)) }
                    if (enabled[step]) Button(onClick = advance) { Text(stringResource(R.string.onboarding_next)) }
                }
                TextButton(onClick = onDone) { Text(stringResource(R.string.onboarding_later)) }
            }
        }
    }

    @Composable
    private fun OnboardingStepCard(index: Int, ok: Boolean, termuxInstalled: Boolean) {
        Box(Modifier.staggerIn(index)) { OnboardingStepCardContent(index, ok, termuxInstalled) }
    }

    @Composable
    private fun OnboardingStepCardContent(index: Int, ok: Boolean, termuxInstalled: Boolean) {
        val icons = listOf(Icons.Filled.Settings, Icons.Filled.Info, Icons.Filled.Face, Icons.Filled.Build)
        val titles = listOf(
            R.string.onboarding_accessibility_title, R.string.onboarding_notifications_title,
            R.string.onboarding_mic_title, R.string.onboarding_termux_title,
        )
        val descs = listOf(
            R.string.onboarding_accessibility_desc, R.string.onboarding_notifications_desc,
            R.string.onboarding_mic_desc, R.string.onboarding_termux_desc,
        )
        val enableLabel = when {
            ok -> stringResource(R.string.granted)
            index == 0 -> stringResource(R.string.allow_screen)
            index == 1 -> stringResource(R.string.allow_notifications)
            index == 2 -> stringResource(R.string.onboarding_allow_mic)
            !termuxInstalled -> stringResource(R.string.onboarding_install_termux)
            else -> stringResource(R.string.enable_termux)
        }
        Surface(
            shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceVariant,
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icons[index], null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(titles[index]), style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f))
                    if (ok) Icon(Icons.Filled.CheckCircle, stringResource(R.string.granted),
                        tint = MaterialTheme.colorScheme.primary)
                }
                Text(stringResource(descs[index]), color = MaterialTheme.colorScheme.onSurfaceVariant)
                when (index) {
                    0 -> Text(stringResource(R.string.a11y_help), fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    1 -> Text(stringResource(R.string.onboarding_notifications_help), fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    3 -> {
                        if (!termuxInstalled) Text(stringResource(R.string.onboarding_termux_missing),
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        SelectionContainer {
                            Text(stringResource(R.string.termux_help), fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Text(
                    stringResource(if (ok) R.string.granted else R.string.not_granted),
                    fontSize = 13.sp,
                    color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = { enableOnboardingStep(index, termuxInstalled) },
                    enabled = !ok,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(enableLabel) }
            }
        }
    }

    /** Opens the exact system screen / permission dialog for one setup step. */
    private fun enableOnboardingStep(index: Int, termuxInstalled: Boolean) {
        try {
            when (index) {
                0 -> startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
                1 -> if (Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS))
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                else startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                2 -> onboardingMicPermission.launch(Manifest.permission.RECORD_AUDIO)
                else -> if (!termuxInstalled)
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://f-droid.org/packages/com.termux/")))
                else termuxPermission.launch("com.termux.permission.RUN_COMMAND")
            }
        } catch (e: Exception) {
            android.widget.Toast.makeText(this, getString(R.string.onboarding_open_failed),
                android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Composable
    private fun PhonePage() {
        val refresh = tick // re-read permission states after returning to the app
        Text(stringResource(R.string.phone_access), style = MaterialTheme.typography.titleLarge)
        val contactsOk = refresh >= 0 && granted(Manifest.permission.READ_CONTACTS)
        OutlinedButton(onClick = { contactsPermission.launch(Manifest.permission.READ_CONTACTS) }) {
            Text(stringResource(R.string.allow_contacts) + " — " +
                stringResource(if (contactsOk) R.string.granted else R.string.not_granted))
        }
        val callOk = refresh >= 0 && granted(Manifest.permission.CALL_PHONE)
        OutlinedButton(onClick = { callPermission.launch(Manifest.permission.CALL_PHONE) }) {
            Text(stringResource(R.string.allow_call) + " — " +
                stringResource(if (callOk) R.string.granted else R.string.not_granted))
        }
        val listenerOk = refresh >= 0 && listenerEnabled()
        OutlinedButton(onClick = {
            startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }) {
            Text(stringResource(R.string.allow_notifications) + " — " +
                stringResource(if (listenerOk) R.string.granted else R.string.not_granted))
        }
        val screenOk = refresh >= 0 && com.aura.ai.agent.AuraAccessibilityService.instance != null
        OutlinedButton(onClick = {
            startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }) {
            Text(stringResource(R.string.allow_screen) + " — " +
                stringResource(if (screenOk) R.string.granted else R.string.not_granted))
        }
        Text(stringResource(R.string.a11y_help), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val termuxOk = refresh >= 0 && granted("com.termux.permission.RUN_COMMAND")
        OutlinedButton(onClick = { termuxPermission.launch("com.termux.permission.RUN_COMMAND") }) {
            Text(stringResource(R.string.enable_termux) + " — " +
                stringResource(if (termuxOk) R.string.granted else R.string.not_granted))
        }
        SelectionContainer {
            Text(stringResource(R.string.termux_help), fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    @Composable
    private fun AdvancedPage() {
        var key by remember { mutableStateOf("") }
        var model by remember { mutableStateOf(settings.model) }
        var url by remember { mutableStateOf(settings.baseUrl) }
        var servers by remember { mutableStateOf(settings.backupServers) }
        var saved by remember { mutableStateOf(false) }
        var hasKey by remember { mutableStateOf(settings.hasKey()) }
        Text(stringResource(R.string.advanced), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(if (hasKey) R.string.key_saved else R.string.key_not_set))
        OutlinedButton(onClick = {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")))
        }) { Text(stringResource(R.string.get_key)) }
        OutlinedTextField(
            key, { key = it; saved = false },
            label = { Text(stringResource(R.string.api_key)) },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            model, { model = it; saved = false },
            label = { Text(stringResource(R.string.model)) },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            url, { url = it; saved = false },
            label = { Text(stringResource(R.string.base_url)) },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            servers, { servers = it; saved = false },
            label = { Text(stringResource(R.string.backup_servers)) },
            supportingText = { Text(stringResource(R.string.backup_servers_hint)) },
            minLines = 2, modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = {
            settings.backupServers = servers
            if (key.isNotBlank()) settings.saveApiKey(key)
            settings.model = model
            settings.baseUrl = url
            key = ""
            hasKey = settings.hasKey()
            saved = true
        }) { Text(stringResource(R.string.save)) }
        if (saved) Text(stringResource(R.string.saved))
        if (hasKey) TextButton(onClick = { settings.clearApiKey(); hasKey = false }) {
            Text(stringResource(R.string.use_account))
        }
    }
}
