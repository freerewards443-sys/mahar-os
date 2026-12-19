package os.mahar.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v2.6: 10-item list + urgent voice flow — har fix area ka test. */
class ReliabilityTest {

    // 1) Wake word sensitivity + restart backoff
    @Test fun wakeSensitivity() {
        assertTrue(WakeWord.isWake("mahar", WakeWord.Sensitivity.LOW))
        assertTrue(WakeWord.isWake("suno mahar video kholo",
            WakeWord.Sensitivity.NORMAL))
        assertFalse(WakeWord.isWake("maher", WakeWord.Sensitivity.LOW))
        assertTrue(WakeWord.isWake("maher", WakeWord.Sensitivity.HIGH))
        assertFalse(WakeWord.isWake("aaj mausam acha hai",
            WakeWord.Sensitivity.HIGH))
        assertFalse(WakeWord.isWake("", WakeWord.Sensitivity.HIGH))
    }

    @Test fun wakeRestartBackoff() {
        assertEquals(-1L, WakeWord.restartDelayMs(9, 0)) // permission: ruk jao
        assertEquals(350L, WakeWord.restartDelayMs(7, 0)) // khamoshi: foran
        assertTrue(WakeWord.restartDelayMs(1, 5) >
            WakeWord.restartDelayMs(1, 0)) // network backoff barhta hai
        assertTrue(WakeWord.restartDelayMs(8, 20) <= 8000L)
    }

    // 2) Net debounce / state guard
    @Test fun netGuardOnlyTransitionAndDebounce() {
        val g = NetGuard(4000)
        assertTrue(g.onState(true, 10_000))          // pehli dafa online
        assertFalse(g.onState(true, 11_000))         // wahi state: loop nahi
        assertFalse(g.onState(true, 20_000))
        assertFalse(g.onState(false, 11_500))        // offline: action nahi
        assertFalse(g.onState(true, 12_000))         // debounce waqfa
        assertFalse(g.onState(false, 13_000))
        assertTrue(g.onState(true, 30_000))          // asal tabdeeli
    }

    // 3) Garbled Roman Urdu cleanup + alternatives
    @Test fun speechCleanupGarbled() {
        assertEquals("youtube kholo", SpeechCleanup.clean("yutub kolo"))
        assertEquals("whatsapp par message bhejo",
            SpeechCleanup.clean("wats app par mesg bheju"))
        assertEquals("video upload karo",
            SpeechCleanup.clean("vedio apload karoo"))
        assertEquals("torch jalao", SpeechCleanup.clean("flash light jalao"))
        assertEquals("mahar suno", SpeechCleanup.clean("mahr sunoo"))
    }

    @Test fun pickBestAlternativeCleansAndScores() {
        val best = SpeechCleanup.pickBest(
            listOf("kuch aur hi", "yutub kholo"),
            floatArrayOf(0.9f, 0.4f))
        assertEquals("youtube kholo", best)
    }

    // Urgent voice flow: mic -> partial box -> auto-send / Enter
    @Test fun voiceFlowMicTapSemantics() {
        assertEquals(VoiceFlow.Action.START_LISTEN,
            VoiceFlow.onMicTap(VoiceFlow.State.IDLE, "").action)
        val send = VoiceFlow.onMicTap(VoiceFlow.State.LISTENING,
            "youtube kholo")
        assertEquals(VoiceFlow.Action.SEND_NOW, send.action)
        assertEquals("youtube kholo", send.text)
        assertEquals(VoiceFlow.Action.STOP_LISTEN,
            VoiceFlow.onMicTap(VoiceFlow.State.LISTENING, "").action)
    }

    @Test fun voiceFlowTimeoutKeepsHeardCommand() {
        val r = VoiceFlow.onTimeoutOrError("video upload karo",
            busy = false, errorMessage = "timeout")
        assertEquals(VoiceFlow.Action.SEND_NOW, r.action)
        assertEquals("video upload karo", r.text)
        val e = VoiceFlow.onTimeoutOrError("", false, "Nahi suna")
        assertEquals(VoiceFlow.Action.SHOW_ERROR, e.action)
    }

    @Test fun voiceFlowBusyKeepsInBoxAndEnterSends() {
        val r = VoiceFlow.onFinal("youtube kholo", busy = true)
        assertEquals(VoiceFlow.Action.KEEP_IN_BOX, r.action)
        val enter = VoiceFlow.onEnter("youtube kholo", busy = false,
            shiftPressed = false)
        assertEquals(VoiceFlow.Action.SEND_NOW, enter.action)
        assertEquals(VoiceFlow.Action.NOTHING,
            VoiceFlow.onEnter("youtube kholo", false, true).action)
        assertEquals(VoiceFlow.Action.KEEP_IN_BOX,
            VoiceFlow.onEnter("youtube kholo", true, false).action)
        assertEquals(VoiceFlow.Action.NOTHING,
            VoiceFlow.onEnter("  ", false, false).action)
    }

    // 4) AgentState single source + dedupe + snapshot
    @Test fun agentStateSync() {
        AgentState.end()
        val seen = mutableListOf<String>()
        val l: (AgentState.Snapshot) -> Unit = { seen.add(it.status) }
        AgentState.addListener(l)
        AgentState.begin()
        AgentState.updateStatus("kaam chal raha")
        AgentState.updateStatus("kaam chal raha") // duplicate: churn nahi
        val snap = AgentState.snapshot()
        assertTrue(snap.running)
        assertEquals("kaam chal raha", snap.status)
        AgentState.removeListener(l)
        AgentState.end()
        assertFalse(AgentState.snapshot().running)
        assertEquals(1, seen.count { it == "kaam chal raha" })
    }

    // 5) Tool timeout / watchdog
    @Test fun toolGuardTimeoutsAndStale() {
        assertTrue(ToolGuard.timeoutMs("browser_open") >= 45_000)
        assertTrue(ToolGuard.timeoutMs("tap_text") in 10_000..60_000)
        assertTrue(ToolGuard.isStale(0, 0, 100_000, 60_000))
        assertFalse(ToolGuard.isStale(0, 55_000, 59_000, 60_000))
        assertTrue(ToolGuard.progressNote("tap_text", 9000)
            .contains("9s"))
    }

    // 6) Tap verify
    @Test fun tapVerifyMatchAndMoved() {
        assertEquals(TapVerify.Match.EXACT,
            TapVerify.matchOf("Post", listOf("Post", "Share")))
        assertEquals(TapVerify.Match.AMBIGUOUS,
            TapVerify.matchOf("Post", listOf("Post", "Post")))
        assertEquals(TapVerify.Match.NONE,
            TapVerify.matchOf("Post", listOf("Share", "Like")))
        assertTrue(TapVerify.moved(100, 100, 100, 400))
        assertFalse(TapVerify.moved(100, 100, 110, 105))
        assertTrue(TapVerify.looksLoading("Uploading 45%"))
        assertTrue(TapVerify.isSettled(listOf("a", "b", "b")))
        assertFalse(TapVerify.isSettled(listOf("a", "b")))
    }

    // 7) Duplicate guard all platforms
    @Test fun publishGuardAllPlatforms() {
        assertEquals("instagram",
            PublishGuard.platformOf("com.instagram.android"))
        assertEquals("youtube",
            PublishGuard.platformOf("com.google.android.youtube"))
        assertEquals("tiktok",
            PublishGuard.platformOf("com.zhiliaoapp.musically"))
        assertTrue(PublishGuard.isPublishTap(
            "com.instagram.android", "Share"))
        assertTrue(PublishGuard.isPublishTap(
            "com.google.android.youtube", "Upload"))
        assertFalse(PublishGuard.isPublishTap(
            "com.instagram.android", "Like"))
        val h1 = PublishGuard.contentHash("instagram", "Meri Video ",
            "v.mp4:100:1")
        val h2 = PublishGuard.contentHash("instagram", "meri video",
            "v.mp4:100:1")
        assertEquals(h1, h2)
        assertFalse(h1 == PublishGuard.contentHash("youtube",
            "meri video", "v.mp4:100:1"))
        val now = 1_000_000_000L
        assertTrue(PublishGuard.isDuplicateAt(now - 3600_000, now))
        assertFalse(PublishGuard.isDuplicateAt(
            now - PublishGuard.WINDOW_MS - 1, now))
    }

    // 8) Login live-check: cache/purana = UNKNOWN, daawa nahi
    @Test fun loginStateNeverFromCache() {
        val now = 100_000L
        assertEquals(LoginState.Verdict.UNKNOWN,
            LoginState.assess(null, 0, now))
        assertEquals(LoginState.Verdict.UNKNOWN,
            LoginState.assess("Log in Forgot password", now - 60_000, now))
        assertEquals(LoginState.Verdict.LOGGED_OUT,
            LoginState.assess("Log in Forgot password Create new account",
                now, now))
        assertEquals(LoginState.Verdict.LOGGED_IN,
            LoginState.assess("What's on your mind Stories Reels Menu",
                now, now))
        assertTrue(LoginState.claimUrdu(LoginState.Verdict.UNKNOWN)
            .contains("andaze se"))
    }

    // 9) Memory overwrite: naya rule purane conflicting ko badle
    @Test fun memoryNewestWinsConflict() {
        var list = MemoryRules.upsert(emptyList(),
            "hamesha subah message bhejo")
        list = MemoryRules.upsert(list, "kabhi mat subah message bhejo")
        assertEquals(1, list.size)
        assertTrue(list.first().contains("kabhi mat"))
        var list2 = MemoryRules.upsert(emptyList(),
            "hamesha video public rakho")
        list2 = MemoryRules.upsert(list2, "video private rakho")
        assertEquals(1, list2.size)
        // Alag topic wali baat nahi udti
        val list3 = MemoryRules.upsert(list, "mera sheher Karachi hai")
        assertEquals(2, list3.size)
    }

    // Popup typing IME math: jump/glitch guard
    @Test fun imeMath() {
        assertEquals(22, ImeMath.targetY(22, 0, 120))
        assertEquals(822, ImeMath.targetY(22, 800, 120))
        assertFalse(ImeMath.shouldMove(800, 810, 24))
        assertTrue(ImeMath.shouldMove(22, 822, 24))
        assertTrue(ImeMath.keyboardVisible(800, 120))
        assertFalse(ImeMath.keyboardVisible(0, 120))
    }

    // Mic-off decouple: hukum cancel kabhi nahi
    @Test fun micOffNeverCancels() {
        val off = ExecutionGuard.onMicOff("youtube kholo", running = true)
        assertFalse(off.cancelRunning)
        assertEquals("youtube kholo", off.dispatchHeard)
        val off2 = ExecutionGuard.onMicOff("", running = true)
        assertFalse(off2.cancelRunning)
        assertEquals(null, off2.dispatchHeard)
    }

    // Multi-task parse + partial failure continues
    @Test fun multiTaskSplitExample() {
        val parts = MultiTask.split(
            "screenshot nikalo, camera kholo pic nikalo, " +
                "YouTube kholo screenshot nikalo, 2 ghante ka alarm lagao")
        assertEquals(4, parts.size)
        assertTrue(parts[3].contains("alarm"))
        // Aam comma wala sawal nahi tootta
        assertEquals(1, MultiTask.split(
            "batao, aaj mausam kaisa hai").size)
    }

    @Test fun multiTaskPartialFailureContinues() {
        val results = MultiTask.runSequence(
            listOf("screenshot nikalo", "ajeeb kaam karo",
                "alarm lagao")) { task ->
            when {
                task.contains("screenshot") -> "ho gaya"
                task.contains("alarm") -> "lag gaya"
                else -> null
            }
        }
        assertEquals(3, results.size)
        assertTrue(results[0].ok)
        assertFalse(results[1].ok)
        assertTrue(results[2].ok)
        val report = MultiTask.report(results)
        assertTrue(report.contains("❌"))
        assertTrue(report.lines().size == 3)
    }

    @Test fun relativeAlarmParse() {
        assertEquals(120, RelativeAlarm.parseMinutes("2 ghante ka alarm lagao"))
        assertEquals(30, RelativeAlarm.parseMinutes("30 minute baad alarm"))
        assertEquals(90, RelativeAlarm.parseMinutes(
            "1 ghanta 30 minute ka alarm"))
        assertEquals(120, RelativeAlarm.parseMinutes("do ghante ka alarm"))
        assertEquals(null, RelativeAlarm.parseMinutes("2 ghante baad uthna hai"))
        assertEquals(14 to 30, RelativeAlarm.targetHourMinute(12, 30, 120))
        assertEquals(1 to 0, RelativeAlarm.targetHourMinute(23, 0, 120))
    }

    // 10) Settings categories + search
    @Test fun settingsCatalogSearch() {
        assertTrue(SettingsCatalog.CATEGORIES.size >= 10)
        assertEquals(listOf("voice"),
            SettingsCatalog.search("wake").map { it.id })
        assertTrue(SettingsCatalog.search("call")
            .any { it.id == "call" })
        assertTrue(SettingsCatalog.search("apps")
            .any { it.id == "apps" })
        assertTrue(SettingsCatalog.search("xyzqq").isEmpty())
        assertEquals(SettingsCatalog.CATEGORIES.size,
            SettingsCatalog.search("").size)
    }
}
