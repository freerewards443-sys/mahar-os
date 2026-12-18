package ai.zee.assistant.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ai.zee.assistant.ai.CommandKind
import ai.zee.assistant.ai.CommandRouter
import ai.zee.assistant.ai.OnlineAi
import ai.zee.assistant.data.ChatMessage
import ai.zee.assistant.data.Store
import ai.zee.assistant.data.ZeeTask
import ai.zee.assistant.device.DeviceControl
import ai.zee.assistant.tasks.ReminderReceiver
import ai.zee.assistant.voice.OrbState
import ai.zee.assistant.voice.VoiceEngine
import ai.zee.assistant.voice.WakeService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class Screen { HOME, GAMING, STUDIO, SOCIAL, TASKS, FILES, SETTINGS }

/** Central ZEE state + command execution (semi-automatic: approval for sensitive actions). */
class ZeeController(val context: Context) {
    val store = Store(context)
    val scope = CoroutineScope(Dispatchers.Main)

    var screen by mutableStateOf(Screen.HOME)
    var orbState by mutableStateOf(OrbState.IDLE)
    var amplitude by mutableStateOf(0f)
    var input by mutableStateOf("")
    var partialText by mutableStateOf("")
    var showOnboarding by mutableStateOf(!store.onboardingDone && !OnlineAi.hasAnyKey(context))
    var statusLine by mutableStateOf("Assalam-o-Alaikum! Main ZEE hoon — bolain ya likhain.")
    var gamingMode by mutableStateOf(false)
    var darkTheme by mutableStateOf(store.darkTheme)

    val messages = mutableStateListOf<ChatMessage>().apply { addAll(store.loadHistory()) }
    val tasks = mutableStateListOf<ZeeTask>().apply { addAll(store.loadTasks()) }
    val memoryItems = mutableStateListOf<String>().apply { addAll(store.loadMemory()) }

    // Approval dialog (publish/share/delete type actions)
    var approvalLabel by mutableStateOf<String?>(null)
    private var approvalAction: (() -> Unit)? = null

    // Shared selected video (Studio -> Social)
    var videoUri by mutableStateOf<Uri?>(null)
    var videoName by mutableStateOf("")
    var videoInfo by mutableStateOf("")

    val voice: VoiceEngine = VoiceEngine(
        context,
        onState = { orbState = it },
        onAmplitude = { amplitude = it }
    ).apply {
        speed = store.voiceSpeed; pitch = store.voicePitch
        female = store.femaleVoice; urdu = store.urduLanguage
    }

    fun askApproval(label: String, action: () -> Unit) {
        approvalLabel = label
        approvalAction = action
    }

    fun approve() {
        val action = approvalAction
        approvalLabel = null; approvalAction = null
        action?.invoke()
    }

    fun denyApproval() {
        approvalLabel = null; approvalAction = null
        reply("Theek hai, cancel kar diya.", speak = false)
    }

    fun reply(text: String, speak: Boolean = true) {
        messages.add(ChatMessage(false, text))
        store.saveHistory(messages)
        statusLine = text.lineSequence().firstOrNull() ?: text
        if (speak) voice.speak(text)
    }

    fun userSaid(text: String) {
        messages.add(ChatMessage(true, text))
        store.saveHistory(messages)
        if (store.memoryOn && text.lowercase().startsWith("yaad rakho")) {
            val fact = text.substringAfter("yaad rakho").trim().trimStart(':', ' ')
            if (fact.isNotEmpty()) {
                memoryItems.add(fact); store.saveMemory(memoryItems)
            }
        }
    }

    fun execute(rawText: String, speakReply: Boolean = true) {
        val text = rawText.trim()
        if (text.isEmpty()) return
        userSaid(text)
        val cmd = CommandRouter.parse(text)
        when (cmd.kind) {
            CommandKind.OPEN_APP -> reply(DeviceControl.openApp(context, cmd.arg), speakReply)
            CommandKind.VOLUME_UP -> reply(DeviceControl.adjustVolume(context, 1), speakReply)
            CommandKind.VOLUME_DOWN -> reply(DeviceControl.adjustVolume(context, -1), speakReply)
            CommandKind.VOLUME_MUTE -> reply(DeviceControl.adjustVolume(context, 0), speakReply)
            CommandKind.TORCH_ON -> reply(DeviceControl.setTorch(context, true), speakReply)
            CommandKind.TORCH_OFF -> reply(DeviceControl.setTorch(context, false), speakReply)
            CommandKind.BATTERY -> {
                val pct = DeviceControl.batteryPercent(context)
                val charging = if (DeviceControl.isCharging(context)) " Charging ho rahi hai." else ""
                reply(if (pct >= 0) "Battery $pct% hai.$charging" else "Battery maloom nahi ho saki.", speakReply)
            }
            CommandKind.STORAGE -> {
                val (free, total) = DeviceControl.storageInfo()
                reply("Storage: ${DeviceControl.formatBytes(free)} free hai, kul ${DeviceControl.formatBytes(total)} mein se.", speakReply)
            }
            CommandKind.TIME -> reply(
                "Abhi " + SimpleDateFormat("h:mm a", Locale.US).format(Date()) + " baje hain.", speakReply
            )
            CommandKind.DATE -> reply(
                "Aaj " + SimpleDateFormat("EEEE, d MMMM yyyy", Locale.US).format(Date()) + " hai.", speakReply
            )
            CommandKind.REMINDER -> {
                val task = ZeeTask(System.currentTimeMillis(), cmd.arg,
                    System.currentTimeMillis() + 60 * 60 * 1000)
                tasks.add(0, task); store.saveTasks(tasks)
                ReminderReceiver.schedule(context, task)
                reply("Reminder laga diya: \"${cmd.arg}\" — 1 ghante baad yaad dilaungi. Tasks tab mein time badal sakte hain.", speakReply)
            }
            CommandKind.NAVIGATE -> {
                screen = when (cmd.arg) {
                    "gaming" -> Screen.GAMING; "studio" -> Screen.STUDIO
                    "social" -> Screen.SOCIAL; "tasks" -> Screen.TASKS
                    "files" -> Screen.FILES; "settings" -> Screen.SETTINGS
                    else -> Screen.HOME
                }
                reply("${cmd.arg.replaceFirstChar { it.uppercase() }} section khol diya.", speakReply)
            }
            CommandKind.GAMING_ON -> {
                gamingMode = true
                if (store.gamingSessionStart == 0L) store.gamingSessionStart = System.currentTimeMillis()
                screen = Screen.GAMING
                val pct = DeviceControl.batteryPercent(context)
                reply("Gaming Mode ON. Battery $pct%, ${DeviceControl.networkInfo(context)}. PUBG launch karne ke liye Gaming tab mein button hai. DND ke liye bolain \"DND kholo\".", speakReply)
            }
            CommandKind.GAMING_OFF -> {
                gamingMode = false
                val mins = if (store.gamingSessionStart > 0)
                    (System.currentTimeMillis() - store.gamingSessionStart) / 60000 else 0
                store.gamingSessionStart = 0
                reply("Gaming Mode OFF. Session taqreeban $mins minute raha.", speakReply)
            }
            CommandKind.DND_SETTINGS -> reply(DeviceControl.openDndSettings(context), speakReply)
            CommandKind.WEB_SEARCH -> reply(DeviceControl.webSearch(context, cmd.arg), speakReply)
            CommandKind.RECENT_VIDEOS -> {
                screen = Screen.FILES
                reply("Files tab khol diya — wahan recent videos/images milenge (permission chahiye hogi).", speakReply)
            }
            CommandKind.DOWNLOADS -> reply(DeviceControl.openDownloads(context), speakReply)
            CommandKind.HELP -> reply(CommandRouter.HELP_TEXT, speak = false)
            CommandKind.GREETING -> reply("Wa-Alaikum-Assalam! Main ZEE hoon, aapki AI assistant. Kya karoon aaj?", speakReply)
            CommandKind.WHO_ARE_YOU -> reply(
                "Main ZEE hoon — aapke Android phone ki premium AI assistant. Apps kholna, gaming madad, video studio, social media aur reminders — sab mere kaam hain.", speakReply
            )
            CommandKind.THANKS -> reply("Khushi hui madad karke! Aur kuch?", speakReply)
            CommandKind.STOP_SPEAKING -> { voice.stopSpeaking(); statusLine = "Bolna band kar diya." }
            CommandKind.UNKNOWN -> onlineOrFallback(text, speakReply)
        }
    }

    private fun onlineOrFallback(text: String, speakReply: Boolean) {
        if (!OnlineAi.hasAnyKey(context)) {
            reply(
                "Ye command offline samajh nahi aaya. \"Help\" bolain to main apni commands bata dungi. " +
                "Online AI chat ke liye Settings mein apni Gemini/Groq/OpenRouter API key lagayein (Mahar AI ki tarah) — phir main har sawal ka jawab dungi.",
                speakReply
            )
            return
        }
        orbState = OrbState.THINKING
        statusLine = "Soch rahi hoon..."
        val history = messages.takeLast(12).map { it.fromUser to it.text }
        scope.launch {
            try {
                val answer = withContext(Dispatchers.IO) {
                    OnlineAi.chat(context, store, text, history)
                }
                orbState = OrbState.IDLE
                reply(answer, speakReply)
            } catch (e: Exception) {
                orbState = OrbState.IDLE
                reply(
                    "Online AI se jawab nahi mila: ${e.message?.take(180) ?: "network error"}. " +
                    "Key/model Settings mein check karein, ya offline command try karein (\"help\").",
                    speakReply
                )
            }
        }
    }

    /** Push-to-talk listening. */
    fun startListening() {
        voice.stopSpeaking()
        partialText = ""
        voice.listen(
            onPartial = { partialText = it },
            onResult = { text ->
                partialText = ""
                if (store.wakeMode) handleWakeText(text) else execute(text)
            },
            onError = { err ->
                partialText = ""
                statusLine = err
                if (store.wakeMode) restartWakeListening()
            }
        )
    }

    private fun handleWakeText(text: String) {
        val lower = text.lowercase()
        when {
            lower.contains("hey zee") || lower.contains("zee") -> {
                val after = lower.substringAfter("zee").trim().trimStart(',', ' ')
                if (after.length > 2) execute(after)
                else {
                    reply("Ji, sun rahi hoon — bolain?")
                    restartWakeListening()
                }
            }
            else -> restartWakeListening()
        }
    }

    private fun restartWakeListening() {
        if (!store.wakeMode) return
        scope.launch {
            kotlinx.coroutines.delay(600)
            if (store.wakeMode && orbState != OrbState.SPEAKING) startListening()
        }
    }

    fun setWakeMode(on: Boolean) {
        store.wakeMode = on
        if (on) {
            try {
                val intent = Intent(context, WakeService::class.java)
                if (android.os.Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent)
                else context.startService(intent)
            } catch (e: Exception) { /* notification service optional */ }
            reply(
                "Listening mode ON. ZEE screen open rakh kar \"Hey ZEE\" bolain, phir command. " +
                "Note: Android unrestricted background listening ki ijazat nahi deta — screen band ho to push-to-talk use karein.",
                speak = false
            )
            startListening()
        } else {
            try { context.stopService(Intent(context, WakeService::class.java)) } catch (e: Exception) {}
            voice.stopListening()
            orbState = OrbState.IDLE
            reply("Listening mode OFF.", speak = false)
        }
    }
}
