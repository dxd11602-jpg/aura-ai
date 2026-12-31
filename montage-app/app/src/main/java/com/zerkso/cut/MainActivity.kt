@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package com.zerkso.cut

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as UiColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.ui.PlayerView
import java.io.File
import kotlinx.coroutines.delay

enum class Screen { HOME, AUTO, EDITOR, LIBRARY, PRO, EXPORT }

data class Segment(val startMs: Long, val endMs: Long)

data class ProjectState(
    var videoUri: String = "",
    var durationMs: Long = 0,
    var game: String = "",
    var title: String = "",
    var targetSeconds: Int = 30,
    var template: Int = 0,
    var aspect: Int = 0, // 0=9:16 1=1:1 2=16:9
    var quality: Int = 0,
    var trimStart: Float = 0f,
    var trimEnd: Float = 1f,
    var split: Float = 0.5f,
    var speed: Float = 1f,
    var brightness: Float = 0f,
    var contrast: Float = 0f,
    var saturation: Float = 0f,
    var keepAudio: Boolean = true,
    var overlayPath: String = "",
    var category: Int = 0,
    var kfScaleStart: Float = 0.8f,
    var kfScaleEnd: Float = 1f,
    var kfOpacityStart: Float = 0.6f,
    var kfOpacityEnd: Float = 1f,
    var mask: Int = 0,
    var tracking: Boolean = false,
    var stabilize: Boolean = false,
)

fun aspectSize(aspect: Int, quality: Int): Pair<Int, Int> {
    val long = when (quality) { 0 -> 1920; 1 -> 1280; else -> 854 }
    return when (aspect) {
        1 -> long to long
        2 -> long to (long * 9 / 16)
        else -> (long * 9 / 16) to long
    }
}

/** Center highlight window for auto montage. Pure, unit-tested. */
fun autoWindow(durationMs: Long, targetSeconds: Int): Pair<Long, Long> {
    if (durationMs <= 0) return 0L to 0L
    val target = targetSeconds * 1000L
    if (durationMs <= target) return 0L to durationMs
    val start = (durationMs - target) / 2
    return start to (start + target)
}

fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t.coerceIn(0f, 1f)

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        val app = base.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val trace = java.io.StringWriter().also { error.printStackTrace(java.io.PrintWriter(it)) }.toString()
                File(app.filesDir, "last_crash.txt").writeText(trace.take(6000))
                app.getExternalFilesDir(null)?.let { File(it, "last_crash.txt").writeText(trace.take(6000)) }
            }
            previous?.uncaughtException(thread, error)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = UiColor(0xFF22D3EE), secondary = UiColor(0xFFFACC15),
                background = UiColor(0xFF0B0F14), surface = UiColor(0xFF141B24),
            )) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { App() }
            }
        }
    }
}

@Composable
fun App() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("cut_project", Context.MODE_PRIVATE) }
    var lastCrash by remember { mutableStateOf(runCatching { File(context.filesDir, "last_crash.txt").takeIf { it.exists() }?.readText() }.getOrNull()) }
    var screen by remember { mutableStateOf(Screen.HOME) }
    var tick by remember { mutableIntStateOf(0) }
    val p = remember {
        ProjectState(
            videoUri = prefs.getString("video", "") ?: "",
            game = prefs.getString("game", "") ?: "",
            title = prefs.getString("title", "") ?: "",
        )
    }
    val segments = remember { mutableStateListOf<Segment>() }
    val assets = remember { mutableStateListOf<File>() }
    fun refreshAssets() {
        val dir = File(context.filesDir, "assets").apply { mkdirs() }
        assets.clear(); assets.addAll(dir.listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList())
    }
    LaunchedEffect(Unit) { refreshAssets(); if (p.videoUri.isNotEmpty()) p.durationMs = videoDuration(context, Uri.parse(p.videoUri)) }
    fun save() {
        prefs.edit().putString("video", p.videoUri).putString("game", p.game).putString("title", p.title).apply()
        tick++
    }
    if (lastCrash != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { File(context.filesDir, "last_crash.txt").delete(); lastCrash = null },
            title = { Text(stringResource(R.string.crash_title)) },
            text = { Text(lastCrash!!.take(1500), fontSize = 11.sp) },
            confirmButton = { Button(onClick = { File(context.filesDir, "last_crash.txt").delete(); lastCrash = null }) { Text(stringResource(R.string.ok)) } },
        )
    }
    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            p.videoUri = uri.toString(); p.durationMs = videoDuration(context, uri); save()
        }
    }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val dir = File(context.filesDir, "assets").apply { mkdirs() }
            val out = File(dir, "asset_${System.currentTimeMillis()}.img")
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { input -> out.outputStream().use { input.copyTo(it) } }
                p.overlayPath = out.absolutePath; refreshAssets(); tick++
            }
        }
    }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text(stringResource(R.string.app_name), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = UiColor(0xFF22D3EE))
                Text(stringResource(R.string.clean_badge), fontSize = 12.sp, color = UiColor(0xFFFACC15))
            }
            if (screen != Screen.HOME) OutlinedButton(onClick = { screen = Screen.HOME }) { Text(stringResource(R.string.home)) }
        }
        Spacer(Modifier.height(10.dp))
        key(tick) {
            when (screen) {
                Screen.HOME -> Home(p, { pickVideo.launch(arrayOf("video/*")) }, { screen = it })
                Screen.AUTO -> Auto(p, save = { save() })
                Screen.EDITOR -> Editor(p, segments, { pickImage.launch(arrayOf("image/*")) }, { screen = Screen.EXPORT })
                Screen.LIBRARY -> Library(p, assets, { pickImage.launch(arrayOf("image/*")) }, { refreshAssets(); tick++ })
                Screen.PRO -> Pro(p)
                Screen.EXPORT -> Export(p, segments)
            }
        }
    }
}

@Composable
fun key(tick: Int, content: @Composable () -> Unit) { androidx.compose.runtime.key(tick) { content() } }

fun videoDuration(context: Context, uri: Uri): Long = runCatching {
    val r = MediaMetadataRetriever(); r.setDataSource(context, uri)
    val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
    r.release(); d
}.getOrDefault(0L)

@Composable
fun Preview(uri: String) {
    val context = LocalContext.current
    if (uri.isEmpty()) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(UiColor(0xFF141B24), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center) { Text(stringResource(R.string.no_video)) }
        return
    }
    val player = remember(uri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(uri)); prepare(); playWhenReady = false
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    AndroidView(factory = { PlayerView(it).apply { this.player = player; useController = true } },
        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f))
}

@Composable
fun Chips(labels: List<String>, selected: Int, onPick: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { i, label ->
            FilterChip(selected = selected == i, onClick = { onPick(i) }, label = { Text(label) })
        }
    }
}

@Composable
fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Text("$label: ${"%.2f".format(value)}", fontSize = 13.sp)
    Slider(value = value, onValueChange = onChange, valueRange = range)
}

@Composable
fun Home(p: ProjectState, pickVideo: () -> Unit, go: (Screen) -> Unit) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text(stringResource(R.string.tagline)) }
        item { Preview(p.videoUri) }
        item {
            Button(onClick = pickVideo, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.pick_video)) }
        }
        item { Text(stringResource(R.string.projects), fontWeight = FontWeight.Bold, fontSize = 18.sp) }
        if (p.videoUri.isNotEmpty()) item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text(if (p.game.isBlank()) stringResource(R.string.new_project) else p.game, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.saved_project), fontSize = 12.sp)
                    Text("${p.durationMs / 1000} s", fontSize = 12.sp)
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { go(Screen.AUTO) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.auto)) }
                OutlinedButton(onClick = { go(Screen.EDITOR) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.editor)) }
                OutlinedButton(onClick = { go(Screen.LIBRARY) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.library)) }
                OutlinedButton(onClick = { go(Screen.PRO) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.pro)) }
                OutlinedButton(onClick = { go(Screen.EXPORT) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.export)) }
            }
        }
        item { Text(stringResource(R.string.version), fontSize = 11.sp) }
    }
}

@Composable
fun Auto(p: ProjectState, save: () -> Unit) {
    var game by remember { mutableStateOf(p.game) }
    var title by remember { mutableStateOf(p.title) }
    var target by remember { mutableIntStateOf(listOf(15, 30, 60).indexOf(p.targetSeconds).coerceAtLeast(0)) }
    var template by remember { mutableIntStateOf(p.template) }
    var aspect by remember { mutableIntStateOf(p.aspect) }
    var status by remember { mutableStateOf("") }
    var progress by remember { mutableIntStateOf(-1) }
    val context = LocalContext.current
    val doneText = stringResource(R.string.export_done)
    val failPrefix = stringResource(R.string.export_failed, "")
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Preview(p.videoUri) }
        item { Text(stringResource(R.string.auto_note), fontSize = 13.sp) }
        item {
            OutlinedTextField(game, { game = it; p.game = it }, label = { Text(stringResource(R.string.game)) },
                placeholder = { Text(stringResource(R.string.game_hint)) }, modifier = Modifier.fillMaxWidth())
        }
        item {
            OutlinedTextField(title, { title = it; p.title = it }, label = { Text(stringResource(R.string.title_text)) },
                placeholder = { Text(stringResource(R.string.title_hint)) }, modifier = Modifier.fillMaxWidth())
        }
        item {
            Text(stringResource(R.string.duration), fontWeight = FontWeight.Bold)
            Chips(listOf(15, 30, 60).map { stringResource(R.string.seconds, it) }, target) {
                target = it; p.targetSeconds = listOf(15, 30, 60)[it]
            }
        }
        item {
            Text(stringResource(R.string.template), fontWeight = FontWeight.Bold)
            Chips(listOf(stringResource(R.string.tpl_hype), stringResource(R.string.tpl_clean), stringResource(R.string.tpl_meme)), template) {
                template = it; p.template = it
                when (it) { 0 -> { p.speed = 1.25f; p.saturation = 25f }; 1 -> { p.speed = 1f; p.saturation = 0f }; else -> { p.speed = 1f; p.saturation = 15f } }
            }
        }
        item {
            Text(stringResource(R.string.aspect), fontWeight = FontWeight.Bold)
            Chips(listOf("9:16", "1:1", "16:9"), aspect) { aspect = it; p.aspect = it }
        }
        item {
            Button(onClick = {
                save()
                val (s, e) = autoWindow(p.durationMs, p.targetSeconds)
                progress = 0; status = ""
                exportVideo(context, p, listOf(Segment(s, e)),
                    onProgress = { progress = it },
                    onDone = { progress = -1; status = doneText },
                    onError = { progress = -1; status = failPrefix + it })
            }, enabled = p.videoUri.isNotEmpty() && progress < 0, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.auto_run))
            }
        }
        if (progress >= 0) item { Text(stringResource(R.string.exporting, progress)) }
        if (status.isNotEmpty()) item { Text(status) }
    }
}

@Composable
fun Editor(p: ProjectState, segments: MutableList<Segment>, pickImage: () -> Unit, goExport: () -> Unit) {
    var trimStart by remember { mutableFloatStateOf(p.trimStart) }
    var trimEnd by remember { mutableFloatStateOf(p.trimEnd) }
    var split by remember { mutableFloatStateOf(p.split) }
    var speed by remember { mutableFloatStateOf(p.speed) }
    var brightness by remember { mutableFloatStateOf(p.brightness) }
    var contrast by remember { mutableFloatStateOf(p.contrast) }
    var saturation by remember { mutableFloatStateOf(p.saturation) }
    var title by remember { mutableStateOf(p.title) }
    var keepAudio by remember { mutableStateOf(p.keepAudio) }
    var segTick by remember { mutableIntStateOf(0) }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Preview(p.videoUri) }
        item { LabeledSlider(stringResource(R.string.trim_start), trimStart, 0f..0.95f) { trimStart = it; p.trimStart = it } }
        item { LabeledSlider(stringResource(R.string.trim_end), trimEnd, 0.05f..1f) { trimEnd = it; p.trimEnd = it } }
        item { LabeledSlider(stringResource(R.string.split), split, 0f..1f) { split = it; p.split = it } }
        item {
            Text(stringResource(R.string.segments), fontWeight = FontWeight.Bold)
            key(segTick) {
                Column {
                    segments.forEachIndexed { i, s ->
                        Text(stringResource(R.string.segment, i + 1) + ": ${s.startMs / 1000}-${s.endMs / 1000} s", fontSize = 13.sp)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val d = p.durationMs.coerceAtLeast(1)
                    segments.add(Segment((trimStart * d).toLong(), (split * d).toLong().coerceAtLeast((trimStart * d).toLong() + 100)))
                    segments.add(Segment((split * d).toLong(), (trimEnd * d).toLong()))
                    segTick++
                }) { Text(stringResource(R.string.add_segment)) }
                OutlinedButton(onClick = { segments.clear(); segTick++ }) { Text(stringResource(R.string.clear_segments)) }
            }
        }
        item { LabeledSlider(stringResource(R.string.speed), speed, 0.5f..2f) { speed = it; p.speed = it } }
        item { LabeledSlider(stringResource(R.string.brightness), brightness, -0.5f..0.5f) { brightness = it; p.brightness = it } }
        item { LabeledSlider(stringResource(R.string.contrast), contrast, -0.5f..0.5f) { contrast = it; p.contrast = it } }
        item { LabeledSlider(stringResource(R.string.saturation), saturation, -100f..100f) { saturation = it; p.saturation = it } }
        item {
            OutlinedTextField(title, { title = it; p.title = it }, label = { Text(stringResource(R.string.overlay_text)) },
                modifier = Modifier.fillMaxWidth())
        }
        item {
            Text(stringResource(R.string.selected_overlay) + ": " +
                if (p.overlayPath.isEmpty()) stringResource(R.string.none) else File(p.overlayPath).name, fontSize = 13.sp)
            Text(stringResource(R.string.chroma_note), fontSize = 12.sp)
            OutlinedButton(onClick = pickImage) { Text(stringResource(R.string.add_meme)) }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.keep_audio), Modifier.weight(1f))
                Switch(checked = keepAudio, onCheckedChange = { keepAudio = it; p.keepAudio = it })
            }
            Text(stringResource(R.string.audio_note), fontSize = 12.sp)
        }
        item { Button(onClick = goExport, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.export)) } }
    }
}

@Composable
fun Library(p: ProjectState, assets: List<File>, pickImage: () -> Unit, refresh: () -> Unit) {
    var category by remember { mutableIntStateOf(p.category) }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text(stringResource(R.string.category), fontWeight = FontWeight.Bold) }
        item {
            Chips(listOf(stringResource(R.string.cat_all), stringResource(R.string.cat_memes),
                stringResource(R.string.cat_chroma), stringResource(R.string.cat_reactions)), category) {
                category = it; p.category = it
            }
        }
        item { Button(onClick = pickImage, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.add_meme)) } }
        if (assets.isEmpty()) item { Text(stringResource(R.string.no_assets)) }
        items(assets) { file ->
            val bmp = remember(file.absolutePath) { runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull() }
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (bmp != null) Image(bmp.asImageBitmap(), contentDescription = file.name, Modifier.size(64.dp))
                    Column(Modifier.weight(1f)) {
                        Text(file.name, fontSize = 12.sp)
                        if (p.overlayPath == file.absolutePath) Text(stringResource(R.string.selected_overlay), fontSize = 12.sp, color = UiColor(0xFF22D3EE))
                    }
                    OutlinedButton(onClick = { p.overlayPath = file.absolutePath; refresh() }) { Text(stringResource(R.string.apply_overlay)) }
                    OutlinedButton(onClick = { file.delete(); if (p.overlayPath == file.absolutePath) p.overlayPath = ""; refresh() }) {
                        Text(stringResource(R.string.remove))
                    }
                }
            }
        }
    }
}

@Composable
fun Pro(p: ProjectState) {
    var ks by remember { mutableFloatStateOf(p.kfScaleStart) }
    var ke by remember { mutableFloatStateOf(p.kfScaleEnd) }
    var os by remember { mutableFloatStateOf(p.kfOpacityStart) }
    var oe by remember { mutableFloatStateOf(p.kfOpacityEnd) }
    var mask by remember { mutableIntStateOf(p.mask) }
    var tracking by remember { mutableStateOf(p.tracking) }
    var stabilize by remember { mutableStateOf(p.stabilize) }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text(stringResource(R.string.keyframes), fontWeight = FontWeight.Bold, fontSize = 18.sp) }
        item { Text(stringResource(R.string.kf_note), fontSize = 13.sp) }
        item { LabeledSlider(stringResource(R.string.kf_scale_start), ks, 0.3f..1.5f) { ks = it; p.kfScaleStart = it } }
        item { LabeledSlider(stringResource(R.string.kf_scale_end), ke, 0.3f..1.5f) { ke = it; p.kfScaleEnd = it } }
        item { LabeledSlider(stringResource(R.string.kf_opacity_start), os, 0f..1f) { os = it; p.kfOpacityStart = it } }
        item { LabeledSlider(stringResource(R.string.kf_opacity_end), oe, 0f..1f) { oe = it; p.kfOpacityEnd = it } }
        item { Text(stringResource(R.string.mask), fontWeight = FontWeight.Bold) }
        item {
            Chips(listOf(stringResource(R.string.mask_none), stringResource(R.string.mask_circle),
                stringResource(R.string.mask_rounded), stringResource(R.string.mask_bar)), mask) { mask = it; p.mask = it }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.tracking), Modifier.weight(1f))
                Switch(checked = tracking, onCheckedChange = { tracking = it; p.tracking = it })
            }
            Text(stringResource(R.string.tracking_note), fontSize = 12.sp)
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.stabilize), Modifier.weight(1f))
                Switch(checked = stabilize, onCheckedChange = { stabilize = it; p.stabilize = it })
            }
            Text(stringResource(R.string.stabilize_note), fontSize = 12.sp)
        }
        item {
            Text(stringResource(R.string.voiceover), fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.voiceover_note), fontSize = 12.sp)
        }
    }
}

@Composable
fun Export(p: ProjectState, segments: List<Segment>) {
    val context = LocalContext.current
    var quality by remember { mutableIntStateOf(p.quality) }
    var aspect by remember { mutableIntStateOf(p.aspect) }
    var progress by remember { mutableIntStateOf(-1) }
    var status by remember { mutableStateOf("") }
    var outUri by remember { mutableStateOf<Uri?>(null) }
    val doneText = stringResource(R.string.export_done)
    val failPrefix = stringResource(R.string.export_failed, "")
    val shareLabel = stringResource(R.string.share)
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Preview(p.videoUri) }
        item { Text(stringResource(R.string.aspect), fontWeight = FontWeight.Bold) }
        item { Chips(listOf("9:16", "1:1", "16:9"), aspect) { aspect = it; p.aspect = it } }
        item { Text(stringResource(R.string.quality), fontWeight = FontWeight.Bold) }
        item {
            Chips(listOf(stringResource(R.string.q_high), stringResource(R.string.q_medium), stringResource(R.string.q_low)), quality) {
                quality = it; p.quality = it
            }
        }
        item {
            Button(onClick = {
                progress = 0; status = ""; outUri = null
                val segs = if (segments.isNotEmpty()) segments else {
                    val d = p.durationMs.coerceAtLeast(1)
                    listOf(Segment((p.trimStart * d).toLong(), (p.trimEnd * d).toLong()))
                }
                exportVideo(context, p, segs,
                    onProgress = { progress = it },
                    onDone = { uri -> progress = -1; status = doneText; outUri = uri },
                    onError = { progress = -1; status = failPrefix + it })
            }, enabled = p.videoUri.isNotEmpty() && progress < 0, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.export_now))
            }
        }
        if (progress >= 0) item { Text(stringResource(R.string.exporting, progress)) }
        if (status.isNotEmpty()) item { Text(status) }
        outUri?.let { uri ->
            item {
                OutlinedButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "video/mp4"; putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(send, shareLabel))
                }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.share)) }
            }
        }
    }
}

/** Bake title + meme/chroma image + mask into one transparent overlay frame. */
fun overlayBitmap(p: ProjectState, width: Int, height: Int): Bitmap? {
    val hasImage = p.overlayPath.isNotEmpty() && File(p.overlayPath).exists()
    if (!hasImage && p.title.isBlank() && p.mask != 3) return null
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    if (p.mask == 3) { // cinematic bars
        val paint = Paint().apply { color = Color.BLACK }
        val bar = height * 0.08f
        canvas.drawRect(0f, 0f, width.toFloat(), bar, paint)
        canvas.drawRect(0f, height - bar, width.toFloat(), height.toFloat(), paint)
    }
    if (hasImage) {
        var img = BitmapFactory.decodeFile(p.overlayPath)
        if (img != null) {
            img = chromaKey(img)
            val targetW = (width * 0.55f).toInt()
            val targetH = (targetW.toFloat() * img.height / img.width.coerceAtLeast(1)).toInt()
            val scaled = Bitmap.createScaledBitmap(img, targetW, targetH.coerceAtLeast(1), true)
            val left = (width - targetW) / 2f
            val top = height * 0.58f
            if (p.mask == 1 || p.mask == 2) {
                val clip = Path()
                if (p.mask == 1) clip.addCircle(width / 2f, top + targetH / 2f, targetW / 2f, Path.Direction.CW)
                else clip.addRoundRect(RectF(left, top, left + targetW, top + targetH), 48f, 48f, Path.Direction.CW)
                canvas.save(); canvas.clipPath(clip)
                canvas.drawBitmap(scaled, left, top, null); canvas.restore()
            } else {
                canvas.drawBitmap(scaled, left, top, null)
            }
        }
    }
    if (p.title.isNotBlank()) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textAlign = Paint.Align.CENTER
            textSize = width * 0.07f; isFakeBoldText = true
            setShadowLayer(8f, 0f, 4f, Color.BLACK)
        }
        canvas.drawText(p.title.take(60), width / 2f, height * 0.14f, paint)
    }
    return bmp
}

/** Green-screen removal approximation: strongly green pixels become transparent. */
fun chromaKey(src: Bitmap): Bitmap {
    val out = src.copy(Bitmap.Config.ARGB_8888, true)
    val w = out.width; val h = out.height
    val pixels = IntArray(w * h)
    out.getPixels(pixels, 0, w, 0, 0, w, h)
    for (i in pixels.indices) {
        val c = pixels[i]
        val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
        if (g > 90 && g > r * 1.4 && g > b * 1.4) pixels[i] = Color.TRANSPARENT
    }
    out.setPixels(pixels, 0, w, 0, 0, w, h)
    return out
}

@UnstableApi
fun editedItem(p: ProjectState, segment: Segment): EditedMediaItem {
    val (w, h) = aspectSize(p.aspect, p.quality)
    val mediaItem = MediaItem.Builder()
        .setUri(p.videoUri)
        .setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(segment.startMs.coerceAtLeast(0))
                .setEndPositionMs(segment.endMs.coerceAtLeast(segment.startMs + 100))
                .build()
        ).build()
    val videoEffects = mutableListOf<androidx.media3.common.Effect>()
    videoEffects.add(Presentation.createForWidthAndHeight(w, h, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP))
    if (p.brightness != 0f) videoEffects.add(Brightness(p.brightness))
    if (p.contrast != 0f) videoEffects.add(Contrast(p.contrast))
    if (p.saturation != 0f) videoEffects.add(HslAdjustment.Builder().adjustSaturation(p.saturation).build())
    val overlay = overlayBitmap(p, w, h)
    if (overlay != null) {
        val totalUs = ((segment.endMs - segment.startMs).coerceAtLeast(1) * 1000).toFloat()
        val textureOverlay = object : androidx.media3.effect.BitmapOverlay() {
            override fun getBitmap(presentationTimeUs: Long): Bitmap = overlay
            override fun getOverlaySettings(presentationTimeUs: Long): androidx.media3.effect.OverlaySettings {
                val t = (presentationTimeUs / totalUs).coerceIn(0f, 1f)
                val scale = lerp(p.kfScaleStart, p.kfScaleEnd, t)
                val alpha = lerp(p.kfOpacityStart, p.kfOpacityEnd, t)
                val builder = androidx.media3.effect.OverlaySettings.Builder()
                    .setScale(scale, scale).setAlphaScale(alpha)
                if (p.tracking) builder.setBackgroundFrameAnchor(lerp(-0.15f, 0.15f, t), 0f)
                return builder.build()
            }
        }
        videoEffects.add(OverlayEffect(listOf(textureOverlay)))
    }
    val effects = if (p.speed != 1f) {
        val speedProvider = object : androidx.media3.common.audio.SpeedProvider {
            override fun getSpeed(timeUs: Long): Float = p.speed
            override fun getNextSpeedChangeTimeUs(timeUs: Long): Long = androidx.media3.common.C.TIME_UNSET
        }
        val speedEffect = Effects.createExperimentalSpeedChangingEffect(speedProvider)
        Effects(listOf(speedEffect.first), listOf(speedEffect.second) + videoEffects)
    } else {
        Effects(emptyList(), videoEffects)
    }
    return EditedMediaItem.Builder(mediaItem)
        .setRemoveAudio(!p.keepAudio)
        .setEffects(effects)
        .build()
}

@UnstableApi
fun exportVideo(
    context: Context, p: ProjectState, segments: List<Segment>,
    onProgress: (Int) -> Unit, onDone: (Uri?) -> Unit, onError: (String) -> Unit,
) {
    val outFile = File(context.cacheDir, "zerkso_cut_${System.currentTimeMillis()}.mp4")
    val transformer = Transformer.Builder(context)
        .setVideoMimeType(MimeTypes.VIDEO_H264)
        .setAudioMimeType(MimeTypes.AUDIO_AAC)
        .addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                val uri = saveToMovies(context, outFile)
                onDone(uri)
            }
            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                onError(exportException.message ?: exportException.errorCode.toString())
            }
        }).build()
    try {
        if (segments.size <= 1) {
            transformer.start(editedItem(p, segments.firstOrNull() ?: Segment(0, p.durationMs)), outFile.absolutePath)
        } else {
            val sequence = EditedMediaItemSequence.Builder()
                .apply { segments.forEach { addItem(editedItem(p, it)) } }.build()
            transformer.start(Composition.Builder(sequence).build(), outFile.absolutePath)
        }
    } catch (e: Exception) {
        onError(e.message ?: e.javaClass.simpleName); return
    }
    // Poll progress on the main thread via a lightweight thread posting back.
    Thread {
        val holder = ProgressHolder()
        while (true) {
            Thread.sleep(400)
            val state = try { transformer.getProgress(holder) } catch (e: Exception) { break }
            val pct = holder.progress
            android.os.Handler(android.os.Looper.getMainLooper()).post { onProgress(pct) }
            if (state == Transformer.PROGRESS_STATE_NOT_STARTED || pct >= 100) break
        }
    }.start()
}

fun saveToMovies(context: Context, file: File): Uri? = runCatching {
    val values = ContentValues().apply {
        put(MediaStore.Video.Media.DISPLAY_NAME, "zerkso_cut_${System.currentTimeMillis()}.mp4")
        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
        put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Faction")
    }
    val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
    context.contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
    uri
}.getOrNull()
