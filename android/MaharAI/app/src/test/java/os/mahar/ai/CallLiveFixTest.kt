package os.mahar.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v2.8: call slow awaaz, repeat notification, live transcript,
 *  turn-taking/barge-in, Live Action screen execution. */
class CallLiveFixTest {

    // ---- 1) Call TTS speed: slow setting override ----
    @Test fun callRateNeverSlow() {
        assertEquals(1.05f, Voice.callSpeechRate(0.7f), 0.001f)
        assertEquals(1.05f, Voice.callSpeechRate(0.97f), 0.001f)
        assertEquals(1.1f, Voice.callSpeechRate(1.1f), 0.001f)
        assertEquals(1.15f, Voice.callSpeechRate(1.3f), 0.001f)
    }

    // ---- Turn-taking: 1-2 jumle max, taqreer band ----
    @Test fun shortenForCallCapsSentences() {
        val long = "Assalam-o-Alaikum. Main assistant hoon. " +
            "Rehan masroof hai. Paigham bata dein. Shukriya."
        val out = CallMode.shortenForCall(long)
        assertEquals("Assalam-o-Alaikum. Main assistant hoon.", out)
    }

    @Test fun shortenForCallCapsChars() {
        val out = CallMode.shortenForCall("a ".repeat(200))
        assertTrue(out.length <= 201)
    }

    @Test fun greetingIsOneShortSentence() {
        // Default greeting ka asal text code me hai; yahan turn rule:
        // shorten ke baad bhi aik hi jumla rehna chahiye
        val g = CallMode.shortenForCall(
            "Assalam-o-Alaikum, main Rehan ka assistant hoon.")
        assertEquals(1, g.count { it == '.' })
    }

    @Test fun conversationPromptHasTurnTaking() {
        val p = CallMode.conversationPrompt("Rehan", "", "", "caller")
        assertTrue(p.contains("TURN-TAKING"))
        assertTrue(p.contains("1-2 jumle"))
    }

    // ---- 2) Notification: aik, stable ID, cooldown dedupe ----
    @Test fun notificationIdsStablePerType() {
        assertEquals(CallMode.notificationId("report"),
            CallMode.notificationId("report"))
        assertTrue(CallMode.notificationId("report") !=
            CallMode.notificationId("urgent"))
        assertTrue(CallMode.notificationId("missed") !=
            CallMode.notificationId("whatsapp"))
    }

    @Test fun notifyDedupeCooldown() {
        val now = 1_000_000L
        // Same body cooldown ke andar: dobara nahi
        assertFalse(CallMode.shouldNotify(now - 1000, 42, 42, now,
            CallMode.cooldownMs("report")))
        // Nayi body: replace kar ke dikhao
        assertTrue(CallMode.shouldNotify(now - 1000, 42, 43, now,
            CallMode.cooldownMs("report")))
        // Cooldown guzar gaya: phir dikha sakte ho
        assertTrue(CallMode.shouldNotify(
            now - CallMode.cooldownMs("report") - 1, 42, 42, now,
            CallMode.cooldownMs("report")))
    }

    // ---- 3) Live transcript format ----
    @Test fun transcriptBothSides() {
        val t = CallMode.formatTranscript(listOf(
            "assistant" to "Assalam-o-Alaikum, main Rehan ka assistant hoon.",
            "caller" to "Rehan se baat karni hai",
            "assistant" to "Jee, paigham bata dein."))
        assertTrue(t.contains("Mahar AI: Assalam-o-Alaikum"))
        assertTrue(t.contains("Caller: Rehan se baat karni hai"))
        assertEquals(3, t.lines().size)
    }

    // ---- 4) Live Action: direct parse ----
    private val elements = listOf(
        PhoneHarness.Element(1, "Search", 100, 100, true),
        PhoneHarness.Element(2, "Send", 200, 200, false),
        PhoneHarness.Element(3, "Settings", 300, 300, false),
        PhoneHarness.Element(4, "Delete account", 400, 400, false))

    @Test fun directTapByLabel() {
        val a = LiveAction.parseDirect("Settings dabao", elements)
        assertTrue(a is LiveAction.Action.TapNumber)
        assertEquals(3, (a as LiveAction.Action.TapNumber).number)
    }

    @Test fun directTapByNumber() {
        val a = LiveAction.parseDirect("[2] dabao", elements)
        assertEquals(2, (a as LiveAction.Action.TapNumber).number)
        val b = LiveAction.parseDirect("number 3 wala dabao", elements)
        assertEquals(3, (b as LiveAction.Action.TapNumber).number)
    }

    @Test fun directTypeEdit() {
        val a = LiveAction.parseDirect("salaam dost likho", elements)
        assertTrue(a is LiveAction.Action.Type)
        assertEquals("salaam dost", (a as LiveAction.Action.Type).text)
        assertFalse(a.append)
        val b = LiveAction.parseDirect(
            "likho: kal meeting hai", elements)
        assertEquals("kal meeting hai",
            (b as LiveAction.Action.Type).text)
        val c = LiveAction.parseDirect(
            "\"mera naam Rehan hai\" likh do", elements)
        assertEquals("mera naam Rehan hai",
            (c as LiveAction.Action.Type).text)
    }

    @Test fun directScrollBackHomeSend() {
        assertEquals(LiveAction.Action.Scroll(true),
            LiveAction.parseDirect("neeche scroll karo", elements))
        assertEquals(LiveAction.Action.Scroll(false),
            LiveAction.parseDirect("upar scroll karo", elements))
        assertEquals(LiveAction.Action.Press("back"),
            LiveAction.parseDirect("back jao", elements))
        val send = LiveAction.parseDirect("bhej do", elements)
        assertEquals(2, (send as LiveAction.Action.TapNumber).number)
    }

    @Test fun directOpenAppAndClear() {
        val a = LiveAction.parseDirect("WhatsApp kholo", elements)
        assertTrue(a is LiveAction.Action.OpenApp)
        assertEquals(LiveAction.Action.ClearText,
            LiveAction.parseDirect("text mita do", elements))
    }

    @Test fun compoundTypeThenSend() {
        val actions = LiveAction.parseCompound(
            "salaam likho aur bhej do", elements)
        assertEquals(2, actions.size)
        assertTrue(actions[0] is LiveAction.Action.Type)
        assertTrue(actions[1] is LiveAction.Action.TapNumber)
    }

    @Test fun questionIsNotDirectAction() {
        assertNull(LiveAction.parseDirect(
            "aaj mausam kaisa hai", elements))
        assertFalse(LiveAction.looksLikeAction("aaj mausam kaisa hai"))
        assertTrue(LiveAction.looksLikeAction("Send dabao"))
    }

    // ---- Model JSON parse ----
    @Test fun modelJsonActions() {
        val tap = LiveAction.parseModel(
            "{\"tool\":\"tap_number\",\"number\":2,\"label\":\"Send\"}")
        assertEquals(2, (tap as LiveAction.Action.TapNumber).number)
        val type = LiveAction.parseModel(
            "theek hai {\"tool\":\"type_text\",\"text\":\"salaam\"}")
        assertEquals("salaam", (type as LiveAction.Action.Type).text)
        val done = LiveAction.parseModel(
            "{\"tool\":\"done\",\"message\":\"ho gaya\"}")
        assertTrue(done is LiveAction.Action.Done)
        assertNull(LiveAction.parseModel("sirf baat, koi tool nahi"))
    }

    // ---- Risk confirmation ----
    @Test fun riskyTapNeedsConfirmation() {
        val del = LiveAction.Action.TapNumber(4, "Delete account")
        assertTrue(LiveAction.needsConfirmation(del, "wo wala dabao"))
        // User ne khud delete kaha ho to wahi ijazat
        assertFalse(LiveAction.needsConfirmation(del,
            "delete account dabao"))
        val send = LiveAction.Action.TapNumber(2, "Send")
        assertFalse(LiveAction.needsConfirmation(send, "bhej do"))
        assertTrue(LiveAction.needsConfirmation(send, "wo dabao"))
        val safe = LiveAction.Action.TapNumber(3, "Settings")
        assertFalse(LiveAction.needsConfirmation(safe, "settings dabao"))
    }

    // ---- Screen change verify ----
    @Test fun screenChangeVerify() {
        val a = LiveAction.screenSignature("com.x", "hello",
            listOf("Send"))
        val b = LiveAction.screenSignature("com.x", "hello",
            listOf("Send"))
        val c = LiveAction.screenSignature("com.y", "hello",
            listOf("Send"))
        assertFalse(LiveAction.verifyChanged(a, b))
        assertTrue(LiveAction.verifyChanged(a, c))
    }

    // ---- Pill action line ----
    @Test fun pillShowsActionLine() {
        val pill = LiveSession.pillText(LiveState.WORKING, 540_000,
            actionLine = "👆 [2] Send dab raha hoon…")
        assertTrue(pill.contains("Send dab raha"))
        assertTrue(pill.contains("9:00"))
    }

    // ---- Wake word phrases (v2.9) ----
    @Test fun wakePhrases() {
        val n = WakeWord.Sensitivity.NORMAL
        assertTrue(WakeWord.isWake("hello mahar", n))
        assertTrue(WakeWord.isWake("Hello Mahar!", n))
        assertTrue(WakeWord.isWake("mahar", n))
        assertTrue(WakeWord.isWake("suno mahar", n))
        assertTrue(WakeWord.isWake("mahar suno", n))
        assertTrue(WakeWord.isWake("hellomahar", n))
        assertTrue(WakeWord.isWake("hello maher", n))
        assertTrue(WakeWord.isWake("ہیلو مہار", n))
        assertTrue(WakeWord.isWake("hello mahar app kholo", n))
        assertFalse(WakeWord.isWake("hello dost", n))
        assertFalse(WakeWord.isWake("aaj mausam kaisa hai", n))
        // LOW par sirf saaf mahar
        assertTrue(WakeWord.isWake("hello mahar",
            WakeWord.Sensitivity.LOW))
        assertFalse(WakeWord.isWake("maher",
            WakeWord.Sensitivity.LOW))
    }

    // ---- Training 44 lessons ----
    @Test fun seedLessons44Unique() {
        assertEquals(44, Lessons.PC_SEED_LESSONS.size)
        assertEquals(44, Lessons.PC_SEED_LESSONS.toSet().size)
        assertTrue(Lessons.PC_SEED_LESSONS.any {
            it.contains("SAFETY") })
        assertTrue(Lessons.PC_SEED_LESSONS.any {
            it.contains("Live Session") })
    }
}
