package com.aura.ai.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.aura.ai.R
import com.aura.ai.agent.AgentEngine
import com.aura.ai.agent.LlmClient
import com.aura.ai.data.ApprovalEntity
import com.aura.ai.data.AuraDatabase
import com.aura.ai.data.TaskEntity
import com.aura.ai.security.SecureSettings
import com.aura.ai.service.AgentService
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val dao by lazy { AuraDatabase.get(this).dao() }
    private val settings by lazy { SecureSettings(this) }
    private val engine by lazy { AgentEngine(dao, LlmClient(settings)) }
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        // Recover tasks left behind when the process was killed.
        if (!AgentService.isRunning) lifecycleScope.launch { dao.markInterrupted() }
        setContent { MaterialTheme { Surface(Modifier.fillMaxSize()) { App() } } }
    }

    private fun send(prompt: String) = lifecycleScope.launch {
        AgentService.run(this@MainActivity, engine.createTask(prompt))
    }

    private fun decide(a: ApprovalEntity, approve: Boolean) = lifecycleScope.launch {
        val status = if (approve) "approved" else "rejected"
        if (dao.decide(a.id, status, System.currentTimeMillis()) == 0) dao.expire(a.id)
        AgentService.run(this@MainActivity, a.taskId)
    }

    private fun stopAll() = lifecycleScope.launch {
        dao.cancelTasks()
        dao.cancelApprovals()
        AgentService.stop(this@MainActivity)
    }

    @Composable
    private fun App() {
        var tab by remember { mutableIntStateOf(0) }
        val tasks by remember { dao.tasks() }.collectAsState(emptyList())
        val approvals by remember { dao.pendingApprovals() }.collectAsState(emptyList())
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
            TabRow(selectedTabIndex = tab) {
                listOf(
                    stringResource(R.string.chat),
                    "${stringResource(R.string.approvals)} (${approvals.size})",
                    stringResource(R.string.settings),
                ).forEachIndexed { i, title ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(title) })
                }
            }
            Spacer(Modifier.height(8.dp))
            when (tab) {
                0 -> Chat(tasks)
                1 -> Approvals(approvals)
                else -> Settings()
            }
        }
    }

    @Composable
    private fun ColumnScope.Chat(tasks: List<TaskEntity>) {
        var input by remember { mutableStateOf("") }
        LazyColumn(Modifier.weight(1f), reverseLayout = true) {
            items(tasks, key = { it.id }) { task ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        Text(task.prompt, style = MaterialTheme.typography.titleSmall)
                        Text(task.status, style = MaterialTheme.typography.labelSmall)
                        if (task.result.isNotEmpty()) Text(task.result)
                        if (task.status == "FAILED") {
                            TextButton(onClick = { send(task.prompt) }) { Text(stringResource(R.string.retry)) }
                        }
                    }
                }
            }
        }
        OutlinedTextField(
            value = input,
            onValueChange = { input = it.take(4000) },
            label = { Text(stringResource(R.string.hint)) },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = input.isNotBlank(), onClick = { send(input.trim()); input = "" }) {
                Text(stringResource(R.string.send))
            }
            OutlinedButton(onClick = { stopAll() }) { Text(stringResource(R.string.stop)) }
        }
    }

    @Composable
    private fun Approvals(approvals: List<ApprovalEntity>) {
        if (approvals.isEmpty()) Text(stringResource(R.string.no_approvals))
        LazyColumn {
            items(approvals, key = { it.id }) { a ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.padding(12.dp)) {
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

    @Composable
    private fun Settings() {
        var key by remember { mutableStateOf("") }
        var model by remember { mutableStateOf(settings.model) }
        var url by remember { mutableStateOf(settings.baseUrl) }
        var saved by remember { mutableStateOf(false) }
        val context = LocalContext.current
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                key, { key = it; saved = false },
                label = { Text(context.getString(R.string.api_key)) },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                model, { model = it; saved = false },
                label = { Text(context.getString(R.string.model)) },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                url, { url = it; saved = false },
                label = { Text(context.getString(R.string.base_url)) },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            Button(onClick = {
                if (key.isNotBlank()) settings.saveApiKey(key)
                settings.model = model
                settings.baseUrl = url
                key = ""
                saved = true
            }) { Text(stringResource(R.string.save)) }
            if (saved) Text(stringResource(R.string.saved))
        }
    }
}
