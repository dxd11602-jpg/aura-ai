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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.aura.ai.R
import com.aura.ai.agent.AgentEngine
import com.aura.ai.agent.LlmClient
import com.aura.ai.data.ApprovalEntity
import com.aura.ai.data.AuraDatabase
import com.aura.ai.data.ConversationEntity
import com.aura.ai.data.TaskEntity
import com.aura.ai.data.TaskStatus
import com.aura.ai.security.AuthManager
import com.aura.ai.security.SecureSettings
import com.aura.ai.service.AgentService
import kotlinx.coroutines.launch

private val AuraColors = darkColorScheme(
    primary = Color(0xFF7DE3FF),
    onPrimary = Color(0xFF00313D),
    primaryContainer = Color(0xFF1F3A5F),
    onPrimaryContainer = Color(0xFFD6F3FF),
    secondary = Color(0xFFC9A7FF),
    background = Color(0xFF0F0D1E),
    surface = Color(0xFF0F0D1E),
    surfaceVariant = Color(0xFF1E1B33),
    onSurfaceVariant = Color(0xFFE6E1F5),
    error = Color(0xFFFF8A80),
)

class MainActivity : ComponentActivity() {
    private val dao by lazy { AuraDatabase.get(this).dao() }
    private val settings by lazy { SecureSettings(this) }
    private val auth by lazy { AuthManager(settings) }
    private val engine by lazy { AgentEngine(dao, LlmClient(settings)) }
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    private var current by mutableStateOf<Long?>(null) // open conversation, null = new chat
    private var screen by mutableIntStateOf(0)          // 0 chat, 1 history, 2 approvals, 3 settings

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        // Recover tasks left behind when the process was killed.
        if (!AgentService.isRunning) lifecycleScope.launch { dao.markInterrupted() }
        setContent {
            MaterialTheme(colorScheme = AuraColors) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { App() }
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

    private fun send(prompt: String) = lifecycleScope.launch {
        refreshSession()
        val conversation = current
            ?: dao.insertConversation(ConversationEntity(title = prompt.take(40))).also { current = it }
        AgentService.run(this@MainActivity, engine.createTask(prompt, conversation))
    }

    private fun retry(task: TaskEntity) = lifecycleScope.launch {
        dao.deleteTask(task.id)
        send(task.prompt)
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

    // ---------- screens ----------

    @Composable
    private fun App() {
        val approvals by remember { dao.pendingApprovals() }.collectAsState(emptyList())
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (screen) {
                    0 -> ChatScreen()
                    1 -> HistoryScreen()
                    2 -> ApprovalsScreen(approvals)
                    else -> SettingsScreen()
                }
            }
            NavigationBar(windowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp)) {
                val tabs = listOf(
                    "💬" to stringResource(R.string.chat),
                    "🕘" to stringResource(R.string.history),
                    "✅" to "${stringResource(R.string.approvals)} (${approvals.size})",
                    "⚙️" to stringResource(R.string.settings),
                )
                tabs.forEachIndexed { i, (icon, label) ->
                    NavigationBarItem(
                        selected = screen == i,
                        onClick = { screen = i },
                        icon = { Text(icon, fontSize = 20.sp) },
                        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.sp) },
                    )
                }
            }
        }
    }

    @Composable
    private fun ChatScreen() {
        val tasks by remember(current) { dao.tasksOf(current ?: -1L) }.collectAsState(emptyList())
        val recent by remember { dao.tasks() }.collectAsState(emptyList())
        val busy = recent.any {
            it.status == TaskStatus.QUEUED || it.status == TaskStatus.RUNNING || it.status == TaskStatus.WAITING
        }
        var input by remember { mutableStateOf("") }

        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Zerkso ✦", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.weight(1f))
                if (busy) TextButton(onClick = { stopAll() }) { Text(stringResource(R.string.stop)) }
                TextButton(onClick = { current = null }) { Text("＋ " + stringResource(R.string.new_chat)) }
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
                    Text(
                        stringResource(R.string.empty_chat),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    )
                }
            } else {
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(),
                    reverseLayout = true,
                    contentPadding = PaddingValues(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(tasks, key = { it.id }) { TaskBubbles(it) }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.take(4000) },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text(stringResource(R.string.hint)) },
                    maxLines = 4,
                    shape = RoundedCornerShape(24.dp),
                )
                Button(
                    enabled = input.isNotBlank(),
                    onClick = { send(input.trim()); input = "" },
                    shape = CircleShape,
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.size(52.dp),
                ) { Text("➤", fontSize = 20.sp) }
            }
        }
    }

    @Composable
    private fun TaskBubbles(task: TaskEntity) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BubbleRow(mine = true) { SelectionContainer { Text(task.prompt) } }
            BubbleRow(mine = false) {
                when (task.status) {
                    TaskStatus.DONE -> SelectionContainer { Text(task.result) }
                    TaskStatus.FAILED -> Column {
                        Text(task.result.ifBlank { "Error" }, color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { retry(task) }) { Text(stringResource(R.string.retry)) }
                    }
                    TaskStatus.WAITING -> Text(stringResource(R.string.waiting))
                    TaskStatus.CANCELLED -> Text(stringResource(R.string.cancelled))
                    else -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.thinking))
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
    private fun BubbleRow(mine: Boolean, content: @Composable () -> Unit) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.widthIn(max = 320.dp),
            ) { Box(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) { content() } }
        }
    }

    @Composable
    private fun HistoryScreen() {
        val conversations by remember { dao.conversations() }.collectAsState(emptyList())
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Text(stringResource(R.string.history), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            if (conversations.isEmpty()) Text(stringResource(R.string.no_history))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(conversations, key = { it.id }) { c ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth().clickable { current = c.id; screen = 0 },
                    ) {
                        Row(Modifier.padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(c.title, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            TextButton(onClick = { deleteConversation(c.id) }) { Text("🗑") }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun ApprovalsScreen(approvals: List<ApprovalEntity>) {
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Text(stringResource(R.string.approvals), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            if (approvals.isEmpty()) Text(stringResource(R.string.no_approvals))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(approvals, key = { it.id }) { a ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(a.tool, style = MaterialTheme.typography.titleMedium)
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
        var email by remember { mutableStateOf(settings.email) }
        var message by remember { mutableStateOf("") }
        var key by remember { mutableStateOf("") }
        var model by remember { mutableStateOf(settings.model) }
        var url by remember { mutableStateOf(settings.baseUrl) }
        var saved by remember { mutableStateOf(false) }
        var hasKey by remember { mutableStateOf(settings.hasKey()) }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(R.string.settings), style = MaterialTheme.typography.titleLarge)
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

            Spacer(Modifier.height(16.dp))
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
            Button(onClick = {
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
}
