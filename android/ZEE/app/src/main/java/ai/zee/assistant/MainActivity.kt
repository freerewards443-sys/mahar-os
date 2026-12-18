package ai.zee.assistant

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import ai.zee.assistant.ai.OnlineAi
import ai.zee.assistant.device.DeviceControl
import ai.zee.assistant.ui.ApiKeySection
import ai.zee.assistant.ui.ChipRow
import ai.zee.assistant.ui.FilesScreen
import ai.zee.assistant.ui.GamingScreen
import ai.zee.assistant.ui.HSpacer
import ai.zee.assistant.ui.Screen
import ai.zee.assistant.ui.SettingsScreen
import ai.zee.assistant.ui.SocialScreen
import ai.zee.assistant.ui.StatCard
import ai.zee.assistant.ui.StudioScreen
import ai.zee.assistant.ui.TasksScreen
import ai.zee.assistant.ui.VSpacer
import ai.zee.assistant.ui.Waveform
import ai.zee.assistant.ui.ZeeBlue
import ai.zee.assistant.ui.ZeeButton
import ai.zee.assistant.ui.ZeeCard
import ai.zee.assistant.ui.ZeeColors
import ai.zee.assistant.ui.ZeeController
import ai.zee.assistant.ui.ZeeCyan
import ai.zee.assistant.ui.ZeeField
import ai.zee.assistant.ui.ZeeOrb
import ai.zee.assistant.voice.OrbState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { ZeeApp() }
    }
}

@Composable
fun ZeeApp() {
    val context = LocalContext.current
    val ctrl = remember { ZeeController(context) }
    val c = ZeeColors(ctrl.darkTheme)
    var splash by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) { delay(1400); splash = false }
    DisposableEffect(Unit) { onDispose { ctrl.voice.shutdown() } }

    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(c.bg, if (c.dark) Color(0xFF0B1E3A) else Color(0xFFDBEAFE), c.bg))
        )
    ) {
        when {
            splash -> SplashScreen(c, ctrl)
            ctrl.showOnboarding -> OnboardingScreen(ctrl, c)
            else -> Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) {
                    when (ctrl.screen) {
                        Screen.HOME -> HomeScreen(ctrl, c)
                        Screen.GAMING -> GamingScreen(ctrl, c)
                        Screen.STUDIO -> StudioScreen(ctrl, c)
                        Screen.SOCIAL -> SocialScreen(ctrl, c)
                        Screen.TASKS -> TasksScreen(ctrl, c)
                        Screen.FILES -> FilesScreen(ctrl, c)
                        Screen.SETTINGS -> SettingsScreen(ctrl, c)
                    }
                }
                BottomNav(ctrl, c)
            }
        }

        // Approval dialog — sensitive actions (share/publish/delete/remove key)
        ctrl.approvalLabel?.let { label ->
            AlertDialog(
                onDismissRequest = { ctrl.denyApproval() },
                title = { Text("ZEE Approval", fontWeight = FontWeight.Bold) },
                text = { Text(label) },
                confirmButton = {
                    TextButton(onClick = { ctrl.approve() }) { Text("Approve") }
                },
                dismissButton = {
                    TextButton(onClick = { ctrl.denyApproval() }) { Text("Cancel") }
                },
                containerColor = c.panel,
                titleContentColor = c.text,
                textContentColor = c.text
            )
        }
    }
}

@Composable
fun SplashScreen(c: ZeeColors, ctrl: ZeeController) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        ZeeOrb(OrbState.THINKING, 0.4f, Modifier.size(220.dp))
        VSpacer(16)
        Text("ZEE", color = c.text, fontSize = 44.sp, fontWeight = FontWeight.ExtraBold,
            letterSpacing = 8.sp)
        Text("AI PERSONAL ASSISTANT", color = ZeeCyan, fontSize = 13.sp, letterSpacing = 3.sp)
        VSpacer(20)
        CircularProgressIndicator(color = ZeeCyan, modifier = Modifier.size(28.dp))
    }
}

@Composable
fun OnboardingScreen(ctrl: ZeeController, c: ZeeColors) {
    LazyColumn(Modifier.fillMaxSize().padding(20.dp)) {
        item {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                ZeeOrb(OrbState.IDLE, 0f, Modifier.size(160.dp))
                Text("ZEE mein khush-aamdeed!", color = c.text, fontSize = 24.sp,
                    fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                VSpacer(6)
                Text(
                    "Mahar AI ki tarah yahan bhi aap apni API key lagayein ge — phir ZEE online AI jawab degi. " +
                    "Key skip bhi kar sakte hain: offline commands (apps kholna, torch, battery, gaming, reminders) " +
                    "bina key ke bhi chalte hain. Key baad mein Settings se kabhi bhi lag/badli ja sakti hai.",
                    color = c.muted, fontSize = 14.sp, textAlign = TextAlign.Center
                )
            }
            VSpacer(16)
            ZeeCard(c) { ApiKeySection(ctrl, c) }
            VSpacer(16)
            ZeeButton(
                if (OnlineAi.hasAnyKey(ctrl.context)) "Shuru Karein — Key Lag Gayi ✓"
                else "Skip Karein — Offline Shuru Karein",
                onClick = {
                    ctrl.store.onboardingDone = true
                    ctrl.showOnboarding = false
                    ctrl.reply(
                        if (OnlineAi.hasAnyKey(ctrl.context))
                            "Assalam-o-Alaikum! Main ZEE hoon, online AI tayyar hai. Bolain ya likhain — masalan \"YouTube kholo\" ya koi bhi sawal."
                        else
                            "Assalam-o-Alaikum! Main ZEE hoon, offline mode mein. \"Help\" bolain to commands bata dungi. Key Settings se kabhi bhi laga sakte hain."
                    )
                },
                modifier = Modifier.fillMaxWidth()
            )
            VSpacer(24)
        }
    }
}

@Composable
fun BottomNav(ctrl: ZeeController, c: ZeeColors) {
    val items = listOf(
        Screen.HOME to "Home", Screen.GAMING to "Gaming", Screen.STUDIO to "Studio",
        Screen.SOCIAL to "Social", Screen.TASKS to "Tasks", Screen.FILES to "Files",
        Screen.SETTINGS to "Settings"
    )
    Row(
        Modifier.fillMaxWidth()
            .background(c.panel)
            .border(1.dp, c.border)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        items.forEach { (screen, label) ->
            val selected = ctrl.screen == screen
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) ZeeBlue.copy(alpha = 0.35f) else Color.Transparent)
                    .clickable { ctrl.screen = screen }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Box(
                    Modifier.size(8.dp).clip(CircleShape)
                        .background(if (selected) ZeeCyan else c.muted.copy(alpha = 0.5f))
                )
                Text(
                    label, fontSize = 11.sp,
                    color = if (selected) ZeeCyan else c.muted,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                )
            }
        }
    }
}

@Composable
fun HomeScreen(ctrl: ZeeController, c: ZeeColors) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    var showApps by remember { mutableStateOf(false) }
    var apps by remember { mutableStateOf<List<DeviceControl.InstalledApp>>(emptyList()) }

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) ctrl.startListening()
        else ctrl.reply("Mic permission nahi mili — text likh kar command dein, ya Settings se permission dein.", speak = false)
    }
    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(Unit) {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    LaunchedEffect(ctrl.messages.size) {
        if (ctrl.messages.isNotEmpty()) listState.animateScrollToItem(ctrl.messages.size - 1)
    }

    val stateLabel = when (ctrl.orbState) {
        OrbState.IDLE -> "Ready — bolain ya likhain"
        OrbState.LISTENING -> "Sun rahi hoon..."
        OrbState.THINKING -> "Soch rahi hoon..."
        OrbState.SPEAKING -> "Bol rahi hoon... (rokne ke liye Stop)"
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        VSpacer(10)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("ZEE", color = c.text, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 4.sp)
                Text(stateLabel, color = ZeeCyan, fontSize = 13.sp)
            }
            Text(
                if (OnlineAi.hasAnyKey(context)) "● Online AI" else "○ Offline",
                color = if (OnlineAi.hasAnyKey(context)) ZeeCyan else c.muted,
                fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable { ctrl.screen = Screen.SETTINGS }.padding(8.dp)
            )
        }

        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            ZeeOrb(ctrl.orbState, ctrl.amplitude, Modifier.size(210.dp))
        }
        Waveform(ctrl.orbState, ctrl.amplitude, Modifier.fillMaxWidth().height(44.dp))
        if (ctrl.partialText.isNotEmpty()) {
            Text("\"${ctrl.partialText}\"", color = c.muted, fontSize = 14.sp,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
        Text(ctrl.statusLine, color = c.muted, fontSize = 13.sp,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp))
        VSpacer(8)

        Row(Modifier.fillMaxWidth()) {
            StatCard(c, "Battery", "${DeviceControl.batteryPercent(context)}%", Modifier.weight(1f))
            HSpacer()
            val (free, _) = DeviceControl.storageInfo()
            StatCard(c, "Free Storage", DeviceControl.formatBytes(free), Modifier.weight(1f))
            HSpacer()
            StatCard(c, "Network", DeviceControl.networkInfo(context), Modifier.weight(1f))
        }
        VSpacer(10)

        ChipRow(
            c,
            listOf("YouTube kholo", "PUBG launch karo", "Battery kitni hai", "Gaming mode on karo",
                "Video studio kholo", "Torch jalao", "Help"),
            ""
        ) { cmd -> ctrl.execute(cmd) }
        VSpacer(10)

        // Conversation history
        LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (ctrl.messages.isEmpty()) {
                item {
                    Text(
                        "Bolain: \"Hey ZEE, CapCut kholo\" — ya neeche mic dabayein.\n" +
                        "Roman Urdu + English dono samajhti hoon.",
                        color = c.muted, fontSize = 14.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(16.dp)
                    )
                }
            }
            items(ctrl.messages.toList()) { msg ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    horizontalArrangement = if (msg.fromUser) Arrangement.End else Arrangement.Start
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(0.85f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (msg.fromUser) ZeeBlue else c.panel)
                            .border(1.dp, if (msg.fromUser) ZeeCyan else c.border, RoundedCornerShape(16.dp))
                            .padding(12.dp)
                    ) {
                        Column {
                            Text(
                                if (msg.fromUser) "Aap" else "ZEE",
                                color = if (msg.fromUser) Color(0xFFBAE6FD) else ZeeCyan,
                                fontSize = 11.sp, fontWeight = FontWeight.Bold
                            )
                            Text(msg.text, color = if (msg.fromUser) Color.White else c.text,
                                fontSize = 14.sp)
                        }
                    }
                }
            }
            if (showApps) {
                item {
                    VSpacer(8)
                    Text("Installed Apps — tap karke kholein", color = c.text,
                        fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    VSpacer(8)
                }
                items(apps) { app ->
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(c.panel)
                            .border(1.dp, c.border, RoundedCornerShape(12.dp))
                            .clickable {
                                if (!DeviceControl.launchPackage(context, app.pkg))
                                    ctrl.reply("${app.label} nahi khul saka.", speak = false)
                            }
                            .padding(12.dp)
                            .padding(bottom = 2.dp)
                    ) {
                        Text(app.label, color = c.text, fontSize = 14.sp)
                    }
                    VSpacer(6)
                }
            }
        }

        VSpacer(8)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // Mic button
            Box(
                Modifier.size(58.dp).clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(
                                if (ctrl.orbState == OrbState.LISTENING) Color(0xFFF87171) else ZeeCyan,
                                ZeeBlue
                            )
                        )
                    )
                    .border(2.dp, ZeeCyan, CircleShape)
                    .clickable {
                        if (ctrl.orbState == OrbState.LISTENING) {
                            ctrl.voice.stopListening()
                            ctrl.orbState = OrbState.IDLE
                        } else {
                            val granted = ContextCompat.checkSelfPermission(
                                context, Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) ctrl.startListening()
                            else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("🎙", fontSize = 24.sp)
            }
            HSpacer(8)
            Box(Modifier.weight(1f)) {
                ZeeField(c, ctrl.input, { ctrl.input = it }, "ZEE ko likhein...")
            }
            HSpacer(8)
            ZeeButton("Send", onClick = {
                val text = ctrl.input
                ctrl.input = ""
                ctrl.execute(text)
            })
        }
        VSpacer(8)
        Row(Modifier.fillMaxWidth()) {
            ZeeButton("■ Stop Bolna", onClick = { ctrl.voice.stopSpeaking() },
                modifier = Modifier.weight(1f), primary = false)
            HSpacer(8)
            ZeeButton(if (showApps) "Apps Chhupao" else "Saari Apps", onClick = {
                showApps = !showApps
                if (showApps && apps.isEmpty()) {
                    ctrl.scope.launch {
                        apps = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            DeviceControl.launchableApps(context)
                        }
                    }
                }
            }, modifier = Modifier.weight(1f), primary = false)
        }
        VSpacer(10)
    }
}
