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


// Shared building blocks extracted from MainActivity (Task 16).

@Composable
internal fun PeriodChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        border = androidx.compose.foundation.BorderStroke(1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.clickable(onClick = onClick),
    ) { Text(label, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), fontSize = 14.sp) }
}

@Composable
internal fun ChoiceCard(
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
internal fun SettingsRow(index: Int, icon: ImageVector, title: String, onClick: () -> Unit) {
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
internal fun InfoPage(title: Int, body: Int, extra: String = "") {
    Text(stringResource(title), style = MaterialTheme.typography.titleLarge)
    if (extra.isNotEmpty()) Text(extra, color = MaterialTheme.colorScheme.primary)
    Text(stringResource(body))
}

@Composable
internal fun LangChoice(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onClick)
        Text(label)
    }
}

@Composable
internal fun DrawerItem(icon: ImageVector, title: String, onClick: () -> Unit) {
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

internal fun spokenChunks(text: String): List<String> {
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

internal fun toDataUrl(bitmap: android.graphics.Bitmap): String {
    val max = 800f
    val k = minOf(1f, max / maxOf(bitmap.width, bitmap.height))
    val small = if (k < 1f) android.graphics.Bitmap.createScaledBitmap(
        bitmap, (bitmap.width * k).toInt(), (bitmap.height * k).toInt(), true) else bitmap
    val out = java.io.ByteArrayOutputStream()
    small.compress(android.graphics.Bitmap.CompressFormat.JPEG, 70, out)
    return "data:image/jpeg;base64," + android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
}

@Composable
internal fun Brand() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        OrbLogo(24.dp)
        Spacer(Modifier.width(10.dp))
        Text("Zerkso", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
    }
}

@Composable
internal fun toolTitle(tool: String): String = when (tool) {
    "propose_plan" -> "📋 " + stringResource(R.string.plan_review)
    "send_reply" -> "✉️ " + stringResource(R.string.reply_review)
    else -> tool
}

@Composable
internal fun BubbleRow(mine: Boolean, content: @Composable () -> Unit) {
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
internal fun TermsSections(t: Terms) {
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
        Text(t.disclaimer, Modifier.padding(14.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
    t.sections.forEach { (h, p) ->
        Text(h, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Text(p, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun ActivateDialog(email: String, onDismiss: () -> Unit, onConfirm: (String, String, Int) -> Unit) {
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

@Composable
internal fun OnboardingStepCard(index: Int, ok: Boolean, termuxInstalled: Boolean) {
    Box(Modifier.staggerIn(index)) { OnboardingStepCardContent(index, ok, termuxInstalled) }
}

@Composable
internal fun ApprovalsScreen(approvals: List<ApprovalEntity>, onDecide: (ApprovalEntity, Boolean) -> Unit) {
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
                            Button(onClick = { onDecide(a, true) }) { Text(stringResource(R.string.approve)) }
                            OutlinedButton(onClick = { onDecide(a, false) }) { Text(stringResource(R.string.reject)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun MemoryPage() {
    val store = remember { com.aura.ai.agent.MemoryStore(androidx.compose.ui.platform.LocalContext.current.applicationContext) }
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
internal fun PanicSection(onDone: () -> Unit, onLockdownChange: (Boolean) -> Unit = {}) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var locked by remember { mutableStateOf(com.aura.ai.agent.Guard.lockdown(context)) }
    var ask by remember { mutableStateOf(false) }
    HorizontalDivider()
    Text("🚨 " + stringResource(R.string.panic_title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(if (locked) R.string.panic_active else R.string.panic_help), fontSize = 13.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (locked) {
        Button(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://myaccount.google.com/security"))) }) {
            Text(stringResource(R.string.panic_google))
        }
        OutlinedButton(onClick = { context.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) {
            Text(stringResource(R.string.panic_access))
        }
        TextButton(onClick = {
            com.aura.ai.agent.Guard.endLockdown(context); locked = false; onLockdownChange(false)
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
                com.aura.ai.agent.Guard.panic(context); locked = true; onLockdownChange(true); ask = false; onDone()
            }) { Text(stringResource(R.string.panic_button), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { ask = false }) { Text(stringResource(R.string.m_cancel)) } },
    )
}
