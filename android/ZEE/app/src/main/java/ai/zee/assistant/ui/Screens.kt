package ai.zee.assistant.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import ai.zee.assistant.ai.OnlineAi
import ai.zee.assistant.data.ZeeTask
import ai.zee.assistant.device.DeviceControl
import ai.zee.assistant.gaming.Gaming
import ai.zee.assistant.social.Social
import ai.zee.assistant.tasks.ReminderReceiver
import ai.zee.assistant.video.VideoStudio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun copyText(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

fun shareText(context: Context, text: String, pkg: String? = null, stream: Uri? = null) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = if (stream != null) "video/*" else "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
        if (stream != null) {
            putExtra(Intent.EXTRA_STREAM, stream)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        if (pkg != null) setPackage(pkg)
    }
    try {
        context.startActivity(Intent.createChooser(intent, "Share karein"))
    } catch (e: Exception) {
        // Target app missing -> generic chooser
        try {
            val generic = Intent(Intent.ACTION_SEND).apply {
                type = if (stream != null) "video/*" else "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                if (stream != null) {
                    putExtra(Intent.EXTRA_STREAM, stream)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            context.startActivity(Intent.createChooser(generic, "Share karein"))
        } catch (e2: Exception) { /* no share target */ }
    }
}

// ================= GAMING =================
@Composable
fun GamingScreen(ctrl: ZeeController, c: ZeeColors) {
    val context = LocalContext.current
    var tick by remember { mutableStateOf(0L) }
    var notes by remember { mutableStateOf(ctrl.store.gamingNotes) }
    var shotName by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf("Sensitivity") }

    LaunchedEffect(ctrl.gamingMode) {
        while (true) { tick = System.currentTimeMillis(); delay(1000) }
    }
    val sessionMins = if (ctrl.store.gamingSessionStart > 0)
        ((tick - ctrl.store.gamingSessionStart) / 60000).coerceAtLeast(0) else 0
    val sessionSecs = if (ctrl.store.gamingSessionStart > 0)
        (((tick - ctrl.store.gamingSessionStart) / 1000) % 60).coerceAtLeast(0) else 0

    val shotPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) shotName = uri.lastPathSegment ?: "screenshot selected" }

    val (free, _) = DeviceControl.storageInfo()
    LazyColumn(Modifier.fillMaxSize().padding(16.dp)) {
        item {
            SectionTitle(c, "ZEE Gaming Assistant", "PUBG Mobile companion — legitimate madad, koi cheat nahi")
            Row(Modifier.fillMaxWidth()) {
                StatCard(c, "Battery", "${DeviceControl.batteryPercent(context)}%", Modifier.weight(1f))
                HSpacer(); StatCard(c, "Free Storage", DeviceControl.formatBytes(free), Modifier.weight(1f))
                HSpacer(); StatCard(c, "Network", DeviceControl.networkInfo(context), Modifier.weight(1f))
            }
            VSpacer()
            ZeeCard(c) {
                Text(
                    if (ctrl.gamingMode) "Gaming Mode: ON" else "Gaming Mode: OFF",
                    color = if (ctrl.gamingMode) ZeeCyan else c.text,
                    fontWeight = FontWeight.Bold, fontSize = 17.sp
                )
                Text(
                    "Session timer: ${sessionMins}m ${sessionSecs}s",
                    color = c.muted, fontSize = 13.sp
                )
                VSpacer(10)
                Row(Modifier.fillMaxWidth()) {
                    ZeeButton("▶ PUBG Launch", onClick = {
                        ctrl.reply(DeviceControl.openApp(context, "pubg"), speak = false)
                    }, modifier = Modifier.weight(1f))
                    HSpacer(8)
                    ZeeButton(
                        if (ctrl.gamingMode) "Stop Gaming Mode" else "Activate Gaming Mode",
                        onClick = {
                            ctrl.execute(if (ctrl.gamingMode) "gaming mode off karo" else "gaming mode on karo", speakReply = false)
                        },
                        modifier = Modifier.weight(1f), primary = false
                    )
                }
                VSpacer(8)
                ZeeButton("Do Not Disturb Settings", onClick = {
                    ctrl.reply(DeviceControl.openDndSettings(context), speak = false)
                }, modifier = Modifier.fillMaxWidth(), primary = false)
            }
            VSpacer()
            ZeeCard(c) {
                Text("Tips & Training", color = c.text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                VSpacer(8)
                ChipRow(c, listOf("Sensitivity", "Gyro", "Training"), expanded) { expanded = it }
                VSpacer(10)
                val tips = when (expanded) {
                    "Gyro" -> Gaming.GYRO_TIPS
                    "Training" -> Gaming.TRAINING_TIPS
                    else -> Gaming.SENSITIVITY_TIPS
                }
                tips.forEach { tip ->
                    Text("• $tip", color = c.text, fontSize = 13.sp)
                    VSpacer(6)
                }
            }
            VSpacer()
            ZeeCard(c) {
                Text("Match Notes / Screenshot", color = c.text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                VSpacer(4)
                Text(
                    "Screenshot choose karke apni stats/notes likhein — ZEE save kar legi. " +
                    "(Auto screenshot analysis next phase mein; abhi manual notes.)",
                    color = c.muted, fontSize = 13.sp
                )
                VSpacer(8)
                ZeeButton("Screenshot Choose Karein", onClick = {
                    shotPicker.launch(arrayOf("image/*"))
                }, primary = false)
                if (shotName.isNotEmpty()) {
                    VSpacer(6)
                    Text("Selected: $shotName", color = ZeeCyan, fontSize = 13.sp)
                }
                VSpacer(8)
                ZeeField(c, notes, { notes = it }, "Match notes (K/D, galtiyan, agli strategy)",
                    singleLine = false, minLines = 3)
                VSpacer(8)
                ZeeButton("Notes Save Karein", onClick = {
                    ctrl.store.gamingNotes = notes
                    ctrl.reply("Gaming notes save kar liye.", speak = false)
                })
            }
            VSpacer()
            ZeeCard(c) {
                Text("Fair Play Boundary", color = ZeeCyan, fontWeight = FontWeight.Bold)
                VSpacer(4)
                Text(Gaming.BOUNDARY, color = c.muted, fontSize = 13.sp)
            }
            VSpacer(24)
        }
    }
}

// ================= VIDEO STUDIO =================
@Composable
fun StudioScreen(ctrl: ZeeController, c: ZeeColors) {
    val context = LocalContext.current
    var topic by remember { mutableStateOf("") }
    var template by remember { mutableStateOf("YouTube Shorts") }
    var aspect by remember { mutableStateOf(VideoStudio.ASPECTS[0]) }
    var plan by remember { mutableStateOf("") }
    var script by remember { mutableStateOf("") }
    var captions by remember { mutableStateOf("") }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            ctrl.videoUri = uri
            ctrl.scope.launch {
                val (name, info) = withContext(Dispatchers.IO) { probeVideo(context, uri) }
                ctrl.videoName = name
                ctrl.videoInfo = info
            }
        }
    }

    LazyColumn(Modifier.fillMaxSize().padding(16.dp)) {
        item {
            SectionTitle(c, "ZEE AI Video Studio", "Plan, script, captions — phir CapCut/editor mein final edit")
            ZeeCard(c) {
                Text("1) Video Choose Karein", color = c.text, fontWeight = FontWeight.Bold)
                VSpacer(8)
                ZeeButton("Video Pick Karein", onClick = { picker.launch(arrayOf("video/*")) })
                if (ctrl.videoName.isNotEmpty()) {
                    VSpacer(8)
                    Text(ctrl.videoName, color = ZeeCyan, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(ctrl.videoInfo, color = c.muted, fontSize = 13.sp)
                }
            }
            VSpacer()
            ZeeCard(c) {
                Text("2) Topic + Template", color = c.text, fontWeight = FontWeight.Bold)
                VSpacer(8)
                ZeeField(c, topic, { topic = it }, "Video topic (masalan: English ke 5 roz-marra alfaaz)")
                VSpacer(10)
                ChipRow(c, VideoStudio.TEMPLATES, template) { template = it }
                VSpacer(10)
                Text("Export format:", color = c.muted, fontSize = 13.sp)
                VSpacer(6)
                ChipRow(c, VideoStudio.ASPECTS, aspect) { aspect = it }
                VSpacer(12)
                ZeeButton("Plan + Script + Captions Banao", onClick = {
                    plan = VideoStudio.editingPlan(topic, template, aspect)
                    script = VideoStudio.scriptOutline(topic, template)
                    captions = VideoStudio.captions(topic, template)
                    ctrl.reply("Video plan tayyar hai — neeche edit/copy kar sakte hain.", speak = false)
                }, modifier = Modifier.fillMaxWidth())
            }
            if (plan.isNotEmpty()) {
                VSpacer()
                ZeeCard(c) {
                    Text("Editing Plan", color = c.text, fontWeight = FontWeight.Bold)
                    VSpacer(6)
                    ZeeField(c, plan, { plan = it }, "Plan", singleLine = false, minLines = 6)
                    VSpacer(8)
                    ZeeButton("Plan Copy", onClick = { copyText(context, "plan", plan) }, primary = false)
                }
                VSpacer()
                ZeeCard(c) {
                    Text("Script Outline", color = c.text, fontWeight = FontWeight.Bold)
                    VSpacer(6)
                    ZeeField(c, script, { script = it }, "Script", singleLine = false, minLines = 5)
                    VSpacer(8)
                    ZeeButton("Script Copy", onClick = { copyText(context, "script", script) }, primary = false)
                }
                VSpacer()
                ZeeCard(c) {
                    Text("Captions / Subtitles", color = c.text, fontWeight = FontWeight.Bold)
                    VSpacer(6)
                    ZeeField(c, captions, { captions = it }, "Captions", singleLine = false, minLines = 5)
                    VSpacer(8)
                    ZeeButton("Captions Copy", onClick = { copyText(context, "captions", captions) }, primary = false)
                }
            }
            VSpacer()
            ZeeCard(c) {
                Text("3) Editor Mein Bhejein", color = c.text, fontWeight = FontWeight.Bold)
                VSpacer(4)
                Text(
                    "CapCut/VN/KineMaster ka koi public automation API nahi hai — ZEE video share kar degi, " +
                    "edit aap editor mein karein ge. Built-in rendering (trim/merge) next phase mein aayegi; " +
                    "ZEE fake render success kabhi nahi dikhayegi.",
                    color = c.muted, fontSize = 13.sp
                )
                VSpacer(10)
                Row(Modifier.fillMaxWidth()) {
                    listOf("capcut" to "CapCut", "vn" to "VN", "kinemaster" to "KineMaster")
                        .forEach { (key, label) ->
                            ZeeButton(label, onClick = {
                                val pkg = DeviceControl.APP_PACKAGES[key]?.firstOrNull {
                                    DeviceControl.isInstalled(context, it)
                                }
                                if (pkg == null) {
                                    ctrl.reply("$label installed nahi hai.", speak = false)
                                } else if (ctrl.videoUri != null) {
                                    ctrl.askApproval("Selected video $label ko share kar dein?") {
                                        shareText(context, plan.ifEmpty { topic }, pkg, ctrl.videoUri)
                                    }
                                } else {
                                    ctrl.reply(DeviceControl.openApp(context, key), speak = false)
                                }
                            }, modifier = Modifier.weight(1f), primary = false)
                            HSpacer(6)
                        }
                }
            }
            VSpacer(24)
        }
    }
}

fun probeVideo(context: Context, uri: Uri): Pair<String, String> {
    var name = uri.lastPathSegment ?: "video"
    var size = -1L
    try {
        context.contentResolver.query(uri, null, null, null, null)?.use { cur ->
            if (cur.moveToFirst()) {
                val ni = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val si = cur.getColumnIndex(OpenableColumns.SIZE)
                if (ni >= 0) name = cur.getString(ni) ?: name
                if (si >= 0) size = cur.getLong(si)
            }
        }
    } catch (e: Exception) {}
    var info = if (size > 0) "Size: ${DeviceControl.formatBytes(size)}" else "Size: unknown"
    try {
        val mmr = MediaMetadataRetriever()
        mmr.setDataSource(context, uri)
        val durMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
        val w = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH) ?: "?"
        val h = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT) ?: "?"
        val secs = durMs / 1000
        info += " • Duration: ${secs / 60}m ${secs % 60}s • Resolution: ${w}×${h}"
        mmr.release()
    } catch (e: Exception) {
        info += " • (metadata nahi parhi gayi)"
    }
    return name to info
}

// ================= SOCIAL =================
@Composable
fun SocialScreen(ctrl: ZeeController, c: ZeeColors) {
    val context = LocalContext.current
    var topic by remember { mutableStateOf("") }
    var platform by remember { mutableStateOf("YouTube") }
    var metadata by remember { mutableStateOf("") }
    val checks = remember { mutableStateListOf<Boolean>().apply { addAll(List(Social.CHECKLIST.size) { false }) } }
    var approved by remember { mutableStateOf(false) }
    var logRefresh by remember { mutableStateOf(0) }
    val log = remember(logRefresh) { ctrl.store.loadSocialLog() }

    LazyColumn(Modifier.fillMaxSize().padding(16.dp)) {
        item {
            SectionTitle(c, "ZEE Social Media Manager", "Metadata banao, check karo, approval ke baad share karo")
            ZeeCard(c) {
                ZeeField(c, topic, { topic = it }, "Video topic / title idea")
                VSpacer(10)
                ChipRow(c, Social.PLATFORMS, platform) { platform = it }
                VSpacer(10)
                if (ctrl.videoName.isNotEmpty()) {
                    Text("Selected video: ${ctrl.videoName}", color = ZeeCyan, fontSize = 13.sp)
                    VSpacer(8)
                } else {
                    Text("Video select karne ke liye Video Studio tab use karein (optional).",
                        color = c.muted, fontSize = 13.sp)
                    VSpacer(8)
                }
                ZeeButton("Title + Description + Hashtags Banao", onClick = {
                    metadata = Social.metadata(topic, platform)
                }, modifier = Modifier.fillMaxWidth())
            }
            if (metadata.isNotEmpty()) {
                VSpacer()
                ZeeCard(c) {
                    Text("$platform Metadata", color = c.text, fontWeight = FontWeight.Bold)
                    VSpacer(6)
                    ZeeField(c, metadata, { metadata = it }, "Metadata", singleLine = false, minLines = 5)
                    VSpacer(8)
                    ZeeButton("Copy Karein", onClick = { copyText(context, "metadata", metadata) }, primary = false)
                }
            }
            VSpacer()
            ZeeCard(c) {
                Text("Publishing Checklist", color = c.text, fontWeight = FontWeight.Bold)
                VSpacer(6)
                Social.CHECKLIST.forEachIndexed { i, item ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = checks[i], onCheckedChange = { checks[i] = it },
                            colors = CheckboxDefaults.colors(checkedColor = ZeeBlue)
                        )
                        Text(item, color = c.text, fontSize = 13.sp)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = approved, onCheckedChange = { approved = it },
                        colors = CheckboxDefaults.colors(checkedColor = ZeeBlue)
                    )
                    Text("Main publish/share ki approval deta hoon", color = c.text,
                        fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                VSpacer(8)
                ZeeButton("$platform Par Share Karein", onClick = {
                    if (!approved) {
                        ctrl.reply("Pehle approval checkbox tick karein — ZEE bina ijazat publish/share nahi karti.", speak = false)
                        return@ZeeButton
                    }
                    val pkg = Social.PLATFORM_PACKAGES[platform]
                    val installed = pkg != null && DeviceControl.isInstalled(context, pkg)
                    shareText(
                        context, metadata.ifEmpty { topic },
                        if (installed) pkg else null, ctrl.videoUri
                    )
                    val stamp = SimpleDateFormat("d MMM, h:mm a", Locale.US).format(Date())
                    ctrl.store.addSocialLog("$stamp — $platform share shuru kiya: ${topic.ifBlank { ctrl.videoName }}")
                    logRefresh++
                    ctrl.reply("$platform share sheet khol di. Final publish wahan confirm karein — ZEE ne status log mein note kar liya.", speak = false)
                }, modifier = Modifier.fillMaxWidth())
                VSpacer(8)
                Text(
                    "Note: Direct API upload (OAuth) ke liye har platform ki developer approval/credentials chahiye — " +
                    "ye next phase hai. Abhi manual share workflow hai; ZEE kabhi aapka password save nahi karti.",
                    color = c.muted, fontSize = 12.sp
                )
            }
            if (log.isNotEmpty()) {
                VSpacer()
                ZeeCard(c) {
                    Text("Publishing Log", color = c.text, fontWeight = FontWeight.Bold)
                    VSpacer(6)
                    log.take(10).forEach {
                        Text("• $it", color = c.muted, fontSize = 13.sp)
                        VSpacer(4)
                    }
                }
            }
            VSpacer(24)
        }
    }
}

// ================= TASKS =================
@Composable
fun TasksScreen(ctrl: ZeeController, c: ZeeColors) {
    val context = LocalContext.current
    var title by remember { mutableStateOf("") }
    var minutesText by remember { mutableStateOf("60") }

    LazyColumn(Modifier.fillMaxSize().padding(16.dp)) {
        item {
            SectionTitle(c, "Tasks & Reminders", "Reminder time par notification aayegi")
            ZeeCard(c) {
                ZeeField(c, title, { title = it }, "Task / reminder likhein")
                VSpacer(8)
                Row(Modifier.fillMaxWidth()) {
                    listOf("10" to "10 min", "60" to "1 ghanta", "1440" to "Kal").forEach { (v, label) ->
                        ZeeButton(label, onClick = { minutesText = v },
                            modifier = Modifier.weight(1f), primary = minutesText == v)
                        HSpacer(6)
                    }
                }
                VSpacer(8)
                ZeeField(c, minutesText, { minutesText = it.filter { ch -> ch.isDigit() } },
                    "Kitne minute baad? (custom)")
                VSpacer(10)
                ZeeButton("Task Add + Reminder Lagao", onClick = {
                    if (title.isBlank()) return@ZeeButton
                    val mins = minutesText.toLongOrNull() ?: 60
                    val task = ZeeTask(
                        System.currentTimeMillis(), title.trim(),
                        System.currentTimeMillis() + mins * 60_000
                    )
                    ctrl.tasks.add(0, task)
                    ctrl.store.saveTasks(ctrl.tasks)
                    ReminderReceiver.schedule(context, task)
                    title = ""
                    ctrl.reply("Task add ho gaya, reminder lag gaya.", speak = false)
                }, modifier = Modifier.fillMaxWidth())
            }
            VSpacer()
        }
        if (ctrl.tasks.isEmpty()) {
            item { Text("Abhi koi task nahi. Upar se add karein ya bolain: \"yaad dilao...\"",
                color = c.muted, fontSize = 14.sp) }
        }
        items(ctrl.tasks.toList(), key = { it.id }) { task ->
            ZeeCard(c, Modifier.padding(bottom = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = task.done,
                        onCheckedChange = { done ->
                            task.done = done
                            ctrl.store.saveTasks(ctrl.tasks)
                            if (done) ReminderReceiver.cancel(context, task)
                            // force recomposition
                            val idx = ctrl.tasks.indexOf(task)
                            if (idx >= 0) ctrl.tasks[idx] = task.copy()
                        },
                        colors = CheckboxDefaults.colors(checkedColor = ZeeBlue)
                    )
                    Column(Modifier.weight(1f)) {
                        Text(task.title, color = c.text, fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp)
                        Text(
                            SimpleDateFormat("EEE d MMM, h:mm a", Locale.US).format(Date(task.dueAt)) +
                                if (task.done) " • Done" else "",
                            color = c.muted, fontSize = 12.sp
                        )
                    }
                    Text("Delete", color = Color(0xFFF87171), fontSize = 13.sp,
                        modifier = Modifier.clickable {
                            ctrl.askApproval("\"${task.title}\" task delete kar dein?") {
                                ReminderReceiver.cancel(context, task)
                                ctrl.tasks.remove(task)
                                ctrl.store.saveTasks(ctrl.tasks)
                            }
                        }.padding(8.dp))
                }
            }
        }
        item { VSpacer(24) }
    }
}

// ================= FILES =================
@Composable
fun FilesScreen(ctrl: ZeeController, c: ZeeColors) {
    val context = LocalContext.current
    var kind by remember { mutableStateOf("video") }
    var query by remember { mutableStateOf("") }
    var items by remember { mutableStateOf<List<DeviceControl.MediaItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var permTick by remember { mutableStateOf(0) }

    val neededPerms = if (Build.VERSION.SDK_INT >= 33) arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_AUDIO
    ) else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)

    val hasPerm = neededPerms.any {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permTick++ }

    LaunchedEffect(kind, permTick) {
        if (hasPerm) {
            loading = true
            items = withContext(Dispatchers.IO) { DeviceControl.recentMedia(context, kind) }
            loading = false
        }
    }
    val filtered = items.filter { it.name.lowercase().contains(query.lowercase()) }

    LazyColumn(Modifier.fillMaxSize().padding(16.dp)) {
        item {
            SectionTitle(c, "Files", "Recent media — tap karke open/share karein. Original files kabhi delete nahi hoti bina approval.")
            if (!hasPerm) {
                ZeeCard(c) {
                    Text("Media permission chahiye", color = c.text, fontWeight = FontWeight.Bold)
                    VSpacer(4)
                    Text("Recent videos/images dikhane ke liye Android permission lazmi hai.",
                        color = c.muted, fontSize = 13.sp)
                    VSpacer(10)
                    ZeeButton("Permission Dein", onClick = { permLauncher.launch(neededPerms) })
                }
                VSpacer()
            }
            ChipRow(c, listOf("video", "image", "audio", "doc"), kind) { kind = it }
            VSpacer(10)
            ZeeField(c, query, { query = it }, "Search by name")
            VSpacer(10)
            if (loading) Text("Loading...", color = ZeeCyan, fontSize = 14.sp)
            if (hasPerm && !loading && filtered.isEmpty())
                Text("Is category mein kuch nahi mila.", color = c.muted, fontSize = 14.sp)
        }
        items(filtered, key = { it.uri.toString() }) { item ->
            ZeeCard(c, Modifier.padding(bottom = 10.dp)) {
                Text(item.name, color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(
                    "${item.kind} • ${DeviceControl.formatBytes(item.size)} • " +
                        SimpleDateFormat("d MMM yyyy", Locale.US).format(Date(item.dateAdded * 1000)),
                    color = c.muted, fontSize = 12.sp
                )
                VSpacer(8)
                Row {
                    ZeeButton("Open", onClick = {
                        try {
                            val mime = when (item.kind) {
                                "video" -> "video/*"; "audio" -> "audio/*"
                                "image" -> "image/*"; else -> "*/*"
                            }
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW).setDataAndType(item.uri, mime)
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            )
                        } catch (e: Exception) {
                            ctrl.reply("Ye file kholne wali app nahi mili.", speak = false)
                        }
                    }, primary = false)
                    HSpacer(8)
                    ZeeButton("Share", onClick = {
                        ctrl.askApproval("\"${item.name}\" share kar dein?") {
                            shareText(context, item.name, null, item.uri)
                        }
                    }, primary = false)
                    if (item.kind == "video") {
                        HSpacer(8)
                        ZeeButton("Studio Mein", onClick = {
                            ctrl.videoUri = item.uri
                            ctrl.videoName = item.name
                            ctrl.videoInfo = "Size: ${DeviceControl.formatBytes(item.size)}"
                            ctrl.screen = Screen.STUDIO
                        })
                    }
                }
            }
        }
        item { VSpacer(24) }
    }
}

// ================= SETTINGS =================
@Composable
fun SettingsScreen(ctrl: ZeeController, c: ZeeColors) {
    val context = LocalContext.current
    var speed by remember { mutableStateOf(ctrl.store.voiceSpeed) }
    var pitch by remember { mutableStateOf(ctrl.store.voicePitch) }
    var female by remember { mutableStateOf(ctrl.store.femaleVoice) }
    var urdu by remember { mutableStateOf(ctrl.store.urduLanguage) }
    var wake by remember { mutableStateOf(ctrl.store.wakeMode) }
    var memoryOn by remember { mutableStateOf(ctrl.store.memoryOn) }
    var newMemory by remember { mutableStateOf("") }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) ctrl.setWakeMode(true) else {
            wake = false
            ctrl.reply("Mic permission ke baghair listening mode nahi chal sakta.", speak = false)
        }
    }

    fun applyVoice() {
        ctrl.store.voiceSpeed = speed; ctrl.store.voicePitch = pitch
        ctrl.store.femaleVoice = female; ctrl.store.urduLanguage = urdu
        ctrl.voice.speed = speed; ctrl.voice.pitch = pitch
        ctrl.voice.female = female; ctrl.voice.urdu = urdu
        ctrl.voice.applyVoice()
    }

    LazyColumn(Modifier.fillMaxSize().padding(16.dp)) {
        item {
            SectionTitle(c, "Settings", "Voice, AI key, memory, permissions, privacy")

            ZeeCard(c) { ApiKeySection(ctrl, c) }
            VSpacer()

            ZeeCard(c) {
                Text("Voice", color = c.text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                VSpacer(8)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Female voice (default)", color = c.text, fontSize = 14.sp,
                        modifier = Modifier.weight(1f))
                    Switch(checked = female, onCheckedChange = { female = it; applyVoice() },
                        colors = SwitchDefaults.colors(checkedThumbColor = ZeeCyan, checkedTrackColor = ZeeBlue))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Urdu (ur-PK) speech", color = c.text, fontSize = 14.sp,
                        modifier = Modifier.weight(1f))
                    Switch(checked = urdu, onCheckedChange = { urdu = it; applyVoice() },
                        colors = SwitchDefaults.colors(checkedThumbColor = ZeeCyan, checkedTrackColor = ZeeBlue))
                }
                VSpacer(6)
                Text("Speaking speed: ${String.format("%.2f", speed)}x", color = c.muted, fontSize = 13.sp)
                Slider(
                    value = speed, onValueChange = { speed = it; applyVoice() },
                    valueRange = 0.6f..1.6f,
                    colors = SliderDefaults.colors(thumbColor = ZeeCyan, activeTrackColor = ZeeBlue)
                )
                Text("Pitch: ${String.format("%.2f", pitch)}", color = c.muted, fontSize = 13.sp)
                Slider(
                    value = pitch, onValueChange = { pitch = it; applyVoice() },
                    valueRange = 0.7f..1.5f,
                    colors = SliderDefaults.colors(thumbColor = ZeeCyan, activeTrackColor = ZeeBlue)
                )
                ZeeButton("Voice Test — \"Main ZEE hoon\"", onClick = {
                    ctrl.voice.speak("Assalam-o-Alaikum, main ZEE hoon, aapki AI assistant.")
                }, primary = false)
            }
            VSpacer()

            ZeeCard(c) {
                Text("\"Hey ZEE\" Listening Mode", color = c.text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                VSpacer(4)
                Text(
                    "ON ho to ZEE screen open rakh kar \"Hey ZEE\" bolain, phir command. " +
                    "Android battery/privacy ki wajah se unrestricted background listening ki ijazat nahi deta — " +
                    "screen band ho to mic button (push-to-talk) use karein. Mode ON ho to notification dikhegi.",
                    color = c.muted, fontSize = 13.sp
                )
                VSpacer(8)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Listening mode", color = c.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Switch(checked = wake, onCheckedChange = { on ->
                        wake = on
                        if (on) {
                            val granted = ContextCompat.checkSelfPermission(
                                context, Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) ctrl.setWakeMode(true)
                            else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else ctrl.setWakeMode(false)
                    }, colors = SwitchDefaults.colors(checkedThumbColor = ZeeCyan, checkedTrackColor = ZeeBlue))
                }
            }
            VSpacer()

            ZeeCard(c) {
                Text("Theme", color = c.text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                VSpacer(8)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Dark premium theme", color = c.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Switch(checked = ctrl.darkTheme, onCheckedChange = {
                        ctrl.darkTheme = it; ctrl.store.darkTheme = it
                    }, colors = SwitchDefaults.colors(checkedThumbColor = ZeeCyan, checkedTrackColor = ZeeBlue))
                }
            }
            VSpacer()

            ZeeCard(c) {
                Text("Memory", color = c.text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                VSpacer(4)
                Text(
                    "Chat mein \"yaad rakho ...\" bolain to ZEE note kar legi. Sab kuch sirf is phone par hai.",
                    color = c.muted, fontSize = 13.sp
                )
                VSpacer(8)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Memory ON", color = c.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Switch(checked = memoryOn, onCheckedChange = {
                        memoryOn = it; ctrl.store.memoryOn = it
                    }, colors = SwitchDefaults.colors(checkedThumbColor = ZeeCyan, checkedTrackColor = ZeeBlue))
                }
                if (ctrl.memoryItems.isEmpty()) {
                    Text("Memory khaali hai.", color = c.muted, fontSize = 13.sp)
                } else {
                    ctrl.memoryItems.forEach { m ->
                        Text("• $m", color = c.text, fontSize = 13.sp)
                        VSpacer(4)
                    }
                }
                VSpacer(8)
                ZeeField(c, newMemory, { newMemory = it }, "Memory add karein (masalan: Mera channel name ...)")
                VSpacer(8)
                Row {
                    ZeeButton("Add", onClick = {
                        if (newMemory.isNotBlank()) {
                            ctrl.memoryItems.add(newMemory.trim())
                            ctrl.store.saveMemory(ctrl.memoryItems)
                            newMemory = ""
                        }
                    })
                    HSpacer(8)
                    ZeeButton("Memory Clear", onClick = {
                        ctrl.askApproval("Saari saved memory delete kar dein?") {
                            ctrl.memoryItems.clear()
                            ctrl.store.clearMemory()
                        }
                    }, primary = false)
                    HSpacer(8)
                    ZeeButton("Chat History Clear", onClick = {
                        ctrl.askApproval("Conversation history delete kar dein?") {
                            ctrl.messages.clear()
                            ctrl.store.clearHistory()
                        }
                    }, primary = false)
                }
            }
            VSpacer()

            ZeeCard(c) {
                Text("Permissions", color = c.text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                VSpacer(8)
                val perms = listOf(
                    "Microphone" to Manifest.permission.RECORD_AUDIO,
                    "Notifications" to Manifest.permission.POST_NOTIFICATIONS,
                    "Videos" to Manifest.permission.READ_MEDIA_VIDEO,
                    "Images" to Manifest.permission.READ_MEDIA_IMAGES
                )
                perms.forEach { (label, perm) ->
                    val granted = ContextCompat.checkSelfPermission(context, perm) ==
                        PackageManager.PERMISSION_GRANTED
                    Row(Modifier.fillMaxWidth()) {
                        Text(label, color = c.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text(
                            if (granted) "✓ Allowed" else "✗ Not allowed",
                            color = if (granted) ZeeCyan else Color(0xFFF87171), fontSize = 13.sp
                        )
                    }
                    VSpacer(6)
                }
                ZeeButton("App Permission Settings Kholo", onClick = {
                    try {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                                .setData(Uri.parse("package:" + context.packageName))
                        )
                    } catch (e: Exception) {}
                }, primary = false)
            }
            VSpacer()

            ZeeCard(c) {
                Text("Privacy & About ZEE", color = c.text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                VSpacer(6)
                Text(
                    "ZEE AI v1.0 — Android-only personal assistant.\n\n" +
                    "Local (phone par): offline commands, tasks, memory, history, gaming notes, " +
                    "video plan/script/captions, social metadata. Ye sab bina internet chalta hai.\n\n" +
                    "Online (sirf jab aap key lagayein): aapke sawal aapke choose kiye provider " +
                    "(Gemini/Groq/OpenRouter) ko jate hain, aapki apni key se. ZEE koi key hardcode nahi karti, " +
                    "koi password save nahi karti, aur publish/share/delete se pehle hamesha approval mangti hai.\n\n" +
                    "Next phases: OAuth direct upload (platform approval chahiye), built-in video rendering, " +
                    "behtar wake-word. Honest limits README mein likhe hain.",
                    color = c.muted, fontSize = 13.sp
                )
                VSpacer(8)
                Text(
                    "Online AI: " + if (OnlineAi.hasAnyKey(context))
                        "key saved (${OnlineAi.providerName(ctrl.store.aiProvider)} primary)"
                    else "key nahi lagi — offline mode",
                    color = ZeeCyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                )
            }
            VSpacer(24)
        }
    }
}
