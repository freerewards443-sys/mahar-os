package os.mahar.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreLogicTest {

    @Test fun toolJson_plain() {
        val t = ToolProtocol.parse("""{"tool":"browser_search","query":"aaj ki khabar"}""")
        assertNotNull(t); assertEquals("browser_search", t!!.optString("tool"))
    }

    @Test fun toolJson_fencedAndPrefixed() {
        assertNotNull(ToolProtocol.parse("```json\n{\"tool\":\"screen_read\"}\n```"))
        assertNotNull(ToolProtocol.parse("Theek hai, ye lo: {\"tool\":\"tap_text\",\"text\":\"Send\"} bas"))
    }

    @Test fun toolJson_rejectsUnknownAndPlainText() {
        assertNull(ToolProtocol.parse("""{"tool":"delete_everything"}"""))
        assertNull(ToolProtocol.parse("Assalam-o-Alaikum, kya haal hai?"))
        assertNull(ToolProtocol.parse("""{"tool":"browser_search","query":"""))
    }

    @Test fun dangerTap() {
        assertTrue(ToolProtocol.isDangerousTap("Send"))
        assertTrue(ToolProtocol.isDangerousTap("Place order"))
        assertFalse(ToolProtocol.isDangerousTap("Chats"))
        assertFalse(ToolProtocol.isDangerousTap("Search"))
    }

    @Test fun historyAlternatesAndEndsWithUser() {
        val h = AiEngine.normalizeHistory(listOf(
            AiEngine.Turn("assistant", "salam"),
            AiEngine.Turn("user", "a"), AiEngine.Turn("user", "b"),
            AiEngine.Turn("assistant", "jawab")))
        assertEquals("user", h.first().role)
        assertEquals("user", h.last().role)
        for (i in 1 until h.size) assertTrue(h[i].role != h[i - 1].role)
    }

    @Test fun geminiBodyShape() {
        val body = AiEngine.buildGeminiBody("system",
            listOf(AiEngine.Turn("user", "hi")), 32)
        assertEquals("user", body.getJSONArray("contents")
            .getJSONObject(0).getString("role"))
        assertEquals(32, body.getJSONObject("generationConfig")
            .getInt("maxOutputTokens"))
    }

    @Test fun onboardingOnlyWhenNoKeySaved() {
        // Key save hai to app band kar ke kholne par dobara key nahi mangni
        assertFalse(Prefs.shouldShowOnboarding(hasAnyKey = true))
        assertTrue(Prefs.shouldShowOnboarding(hasAnyKey = false))
    }

    @Test fun bubbleSnapAndCloseTarget() {
        // Bayein kinara: halka half-hide; dayein kinara: waisa hi
        assertEquals(-18, OverlayService.snapX(100, 1080, 92, 18))
        assertEquals(1080 - 92 + 18, OverlayService.snapX(900, 1080, 92, 18))
        // Neeche beech = X target; upar = nahi
        assertTrue(OverlayService.isOverClose(540f, 2280f, 1080, 2400, 64))
        assertFalse(OverlayService.isOverClose(540f, 400f, 1080, 2400, 64))
        assertFalse(OverlayService.isOverClose(80f, 2280f, 1080, 2400, 64))
    }

    @Test fun researchTriggerCurrentInfo() {
        assertTrue(Research.needsResearch("abhi kya time hai"))
        assertTrue(Research.needsResearch("aaj ki khabar batao"))
        assertTrue(Research.needsResearch("dollar ka rate kya hai"))
        assertTrue(Research.needsResearch("Pakistan ka match score"))
        assertTrue(Research.needsResearch("weather kaisa hai"))
        assertFalse(Research.needsResearch("mujhe aik kahani sunao"))
        assertFalse(Research.needsResearch("WhatsApp kholo"))
    }

    @Test fun voiceYesNoAndMicOff() {
        assertEquals(true, Voice.parseYesNo("haan bhejo"))
        assertEquals(false, Voice.parseYesNo("nahi roko"))
        assertNull(Voice.parseYesNo("shayad"))
        assertTrue(Voice.isMicOffCommand("khamosh ho jao"))
        assertFalse(Voice.isMicOffCommand("WhatsApp kholo"))
    }
}
