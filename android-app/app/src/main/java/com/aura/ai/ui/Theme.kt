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


internal val AuraColors = darkColorScheme(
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

internal val AuraLightColors = lightColorScheme(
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

internal val AuraTypography = Typography(
    headlineMedium = androidx.compose.ui.text.TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
    headlineSmall = androidx.compose.ui.text.TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
    titleLarge = androidx.compose.ui.text.TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
    titleMedium = androidx.compose.ui.text.TextStyle(fontSize = 17.sp, lineHeight = 24.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
    bodyLarge = androidx.compose.ui.text.TextStyle(fontSize = 16.sp, lineHeight = 25.sp),
    bodyMedium = androidx.compose.ui.text.TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    labelLarge = androidx.compose.ui.text.TextStyle(fontSize = 14.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
)

internal val AuraShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

