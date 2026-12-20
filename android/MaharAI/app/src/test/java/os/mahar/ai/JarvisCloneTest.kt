package os.mahar.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JarvisCloneTest {

    @Test fun multiCommandSplit() {
        val parts = JarvisClone.splitCommands(
            "torch on karo aur 7 baje alarm lagao")
        assertEquals(2, parts.size)
        assertEquals(1, JarvisClone.splitCommands("youtube kholo").size)
    }

    @Test fun contactTypoAndAmbiguous() {
        val names = listOf("Ahmed Raza", "Ahmed Khan", "Bilal")
        val (best, amb) = JarvisClone.matchContact("bilaal", names)
        assertEquals("Bilal", best); assertTrue(amb.isEmpty())
        val (none, ties) = JarvisClone.matchContact("ahmed", names)
        assertNull(none); assertEquals(2, ties.size)
    }

    @Test fun sensitiveScreenGate() {
        assertTrue(JarvisClone.isSensitiveScreen("Enter PIN code"))
        assertTrue(JarvisClone.isSensitiveScreen("OTP likho"))
        assertFalse(JarvisClone.isSensitiveScreen("YouTube home"))
    }

    @Test fun plannerLimits() {
        assertNotNull(JarvisClone.plannerStopReason(15, 0, 0, 1000))
        assertNotNull(JarvisClone.plannerStopReason(3, 3, 0, 1000))
        assertNotNull(JarvisClone.plannerStopReason(3, 0, 0, 200_000))
        assertNull(JarvisClone.plannerStopReason(3, 0, 1000, 2000))
    }

    @Test fun presenceTransitions() {
        assertEquals("left", JarvisClone.let { Presence.transition(true, false) })
        assertEquals("returned", Presence.transition(false, true))
        assertEquals("same", Presence.transition(true, true))
    }

    @Test fun specialistRouting() {
        assertEquals("Phone", JarvisClone.specialistFor("whatsapp kholo"))
        assertEquals("Scheduler", JarvisClone.specialistFor("alarm lagao"))
        assertEquals("Research", JarvisClone.specialistFor("aaj ka rate batao"))
    }

    @Test fun seedLessons33() {
        assertEquals(44, Lessons.PC_SEED_LESSONS.size)
    }
}
