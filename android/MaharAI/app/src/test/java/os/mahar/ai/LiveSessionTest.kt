package os.mahar.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveSessionTest {

    @Test fun stateMachine() {
        var s = LiveState.IDLE
        s = LiveSession.transition(s, LiveSession.Event.START)
        assertEquals(LiveState.LISTENING, s)
        s = LiveSession.transition(s, LiveSession.Event.COMMAND_SENT)
        assertEquals(LiveState.WORKING, s)
        s = LiveSession.transition(s, LiveSession.Event.WORK_DONE)
        assertEquals(LiveState.LISTENING, s)
        s = LiveSession.transition(s, LiveSession.Event.SENSITIVE_ON)
        assertEquals(LiveState.PAUSED_SENSITIVE, s)
        // Pause me hukum nahi jata
        assertEquals(LiveState.PAUSED_SENSITIVE,
            LiveSession.transition(s, LiveSession.Event.COMMAND_SENT))
        s = LiveSession.transition(s, LiveSession.Event.SENSITIVE_OFF)
        assertEquals(LiveState.LISTENING, s)
        s = LiveSession.transition(s, LiveSession.Event.END)
        assertEquals(LiveState.ENDED, s)
        // Dobara shuru ho sakta hai
        assertEquals(LiveState.LISTENING,
            LiveSession.transition(s, LiveSession.Event.START))
        // IDLE par END = IDLE hi
        assertEquals(LiveState.IDLE, LiveSession.transition(
            LiveState.IDLE, LiveSession.Event.END))
        assertTrue(LiveSession.isActive(LiveState.PAUSED_SENSITIVE))
        assertFalse(LiveSession.isActive(LiveState.ENDED))
    }

    @Test fun timerAndAutoStop() {
        val start = 1_000_000L
        assertEquals(10 * 60_000L,
            LiveSession.remainingMs(start, 10, start))
        assertEquals(0L, LiveSession.remainingMs(
            start, 10, start + 11 * 60_000L))
        assertEquals("10:00", LiveSession.formatClock(600_000))
        assertEquals("0:09", LiveSession.formatClock(8_500))
        assertEquals("0:00", LiveSession.formatClock(-5))
        assertFalse(LiveSession.shouldAutoStop(
            start, 10, start + 9 * 60_000L, autoStopOn = true))
        assertTrue(LiveSession.shouldAutoStop(
            start, 10, start + 10 * 60_000L, autoStopOn = true))
        // Auto-stop OFF ho to waqt poora hone par bhi nahi rukta
        assertFalse(LiveSession.shouldAutoStop(
            start, 10, start + 30 * 60_000L, autoStopOn = false))
    }

    @Test fun durationParseAndNormalize() {
        assertEquals(10, LiveSession.DEFAULT_DURATION_MIN)
        assertEquals(listOf(5, 10, 20, 30), LiveSession.DURATIONS_MIN)
        assertEquals(5, LiveSession.normalizeDuration(3))
        assertEquals(10, LiveSession.normalizeDuration(12))
        assertEquals(30, LiveSession.normalizeDuration(90))
        assertEquals(20, LiveSession.parseDuration(
            "live session 20 minute shuru karo"))
        assertEquals(30, LiveSession.parseDuration("aadha ghanta chalao"))
        assertEquals(30, LiveSession.parseDuration("1 ghanta live chalao"))
        assertNull(LiveSession.parseDuration("live session shuru karo"))
    }

    @Test fun sensitivePauseDecision() {
        assertTrue(LiveSession.shouldPause(
            "Enter PIN code", true, "com.bank.app", "os.mahar.ai"))
        assertTrue(LiveSession.shouldPause(
            "OTP likho", true, "com.whatsapp", "os.mahar.ai"))
        assertFalse(LiveSession.shouldPause(
            "YouTube home", true, "com.google.android.youtube",
            "os.mahar.ai"))
        // Setting OFF ho to pause nahi
        assertFalse(LiveSession.shouldPause(
            "Enter PIN code", false, "com.bank.app", "os.mahar.ai"))
        // Apni app ki screen (settings me lafz password) par pause nahi
        assertFalse(LiveSession.shouldPause(
            "password screen par ruk jao", true, "os.mahar.ai",
            "os.mahar.ai"))
    }

    @Test fun generationGuard() {
        val g = LiveSession.GenerationGuard()
        g.reset(LiveSession.screenSignature("com.whatsapp", "Chats"))
        val stamp = g.stamp()
        // Wahi screen dobara: generation nahi badli, hukum qabool
        assertFalse(g.observe(
            LiveSession.screenSignature("com.whatsapp", "Chats list")))
        assertTrue(g.accept(stamp))
        // App badal gayi: generation++, purana hukum reject
        assertTrue(g.observe(
            LiveSession.screenSignature("com.bank.app", "Balance")))
        assertFalse(g.accept(stamp))
        assertTrue(g.accept(g.stamp()))
        // Sensitive screen aana bhi generation badalta hai
        val stamp2 = g.stamp()
        assertTrue(g.observe(LiveSession.screenSignature(
            "com.bank.app", "Enter PIN code")))
        assertFalse(g.accept(stamp2))
    }

    @Test fun startStopCommands() {
        assertTrue(LiveSession.isStartCommand("live session shuru karo"))
        assertTrue(LiveSession.isStartCommand("live chalao"))
        assertFalse(LiveSession.isStartCommand("video chalao"))
        assertFalse(LiveSession.isStartCommand("youtube kholo"))
        assertTrue(LiveSession.isStopCommand("session band karo"))
        assertTrue(LiveSession.isStopCommand("live band"))
        assertTrue(LiveSession.isStopCommand("live session khatam karo"))
        assertFalse(LiveSession.isStopCommand("video band karo"))
        assertFalse(LiveSession.isStopCommand("music band karo"))
    }

    @Test fun endReasonAndSummary() {
        assertTrue(LiveSession.endReasonText(LiveEndReason.AUTO_TIMEOUT)
            .contains("waqt poora"))
        assertTrue(LiveSession.endReasonText(LiveEndReason.SCREEN_OFF)
            .contains("screen band"))
        val sum = LiveSession.summary(4, 605_000, LiveEndReason.USER_VOICE)
        assertTrue(sum.contains("4 hukum"))
        assertTrue(sum.contains("10:05"))
        assertTrue(sum.contains("tumhare kehne par"))
    }

    @Test fun pillTextStates() {
        assertEquals("🔴 LIVE 9:59 ⏹",
            LiveSession.pillText(LiveState.LISTENING, 599_000))
        assertTrue(LiveSession.pillText(
            LiveState.PAUSED_SENSITIVE, 599_000).contains("sensitive"))
        assertTrue(LiveSession.pillText(
            LiveState.LISTENING, 599_000, "youtube kholo")
            .contains("youtube kholo"))
    }

    @Test fun statusSingleSource() {
        LiveSessionStatus.publish(LiveSessionStatus.Snapshot(
            state = LiveState.LISTENING, remainingMs = 60_000))
        assertTrue(LiveSessionStatus.isActive())
        assertEquals(60_000L, LiveSessionStatus.snapshot().remainingMs)
        LiveSessionStatus.publish(LiveSessionStatus.Snapshot(
            state = LiveState.ENDED, endSummary = "khatam"))
        assertFalse(LiveSessionStatus.isActive())
        LiveSessionStatus.publish(LiveSessionStatus.Snapshot())
    }

    @Test fun settingsCatalogHasLive() {
        val found = SettingsCatalog.search("live session")
        assertTrue(found.any { it.id == "live" })
        assertTrue(SettingsCatalog.search("joyride")
            .any { it.id == "live" })
    }
}
