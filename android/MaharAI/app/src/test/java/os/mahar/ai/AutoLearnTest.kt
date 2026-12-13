package os.mahar.ai

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Auto-learning (v2.3): jo kaam aik dafa kamyab ho, khud seekh lo —
 * "seekho" bole baghair. Dusri dafa milta-julta hukum bhi wahi
 * tareeqa replay kare, LLM call ke baghair.
 */
class AutoLearnTest {

    private val uploadSteps = listOf(
        """{"tool":"open_app","name":"YouTube"}""",
        """{"tool":"tap_text","text":"Create"}""",
        """{"tool":"tap_text","text":"Upload a video"}""",
        """{"tool":"type_text","text":"Meri nayi video"}""",
        """{"tool":"tap_text","text":"Next"}""",
        """{"tool":"tap_text","text":"Upload"}"""
    )

    @Test fun youtubeUploadTwiceSecondIsReplayNoLlm() {
        // Pehli dafa: LLM plan chala, kamyab steps auto-record
        var llmCalls = 1
        val (list, outcome) = Lessons.recordInto(
            emptyList(), "YouTube par video upload karo", uploadSteps,
            durationMs = 42000, verify = "Upload ho gaya\nScreen: ...",
            now = 1000L)
        assertEquals(Lessons.RecordOutcome.NEW, outcome)
        assertEquals(1, list.size)
        val learned = list[0]
        assertEquals(1, learned.version)
        assertEquals(1, learned.runs)
        assertEquals(1, learned.successes)
        assertEquals(0, learned.failures)
        assertEquals(42000L, learned.durationMs)
        assertEquals("YouTube", learned.app)
        assertTrue(learned.labels.contains("Upload a video"))
        assertEquals("Upload ho gaya", learned.verify)

        // Dusri dafa: milta-julta hukum — replay path, LLM call nahi
        val hit = Lessons.findSimilarIn(
            list, "YouTube par dusri video upload karo")
        assertNotNull("dusri video wala hukum seekhe tareeqe se match ho",
            hit)
        if (hit == null) llmCalls++ // replay na mile to hi LLM
        assertEquals("dusri dafa LLM call nahi honi chahiye", 1, llmCalls)
        assertEquals(learned.key, hit!!.key)

        // Replay kamyab: counts barhte hain, version wahi
        val after = Lessons.noteReplayIn(list, hit.key, ok = true,
            durationMs = 9000)
        assertEquals(2, after[0].runs)
        assertEquals(2, after[0].successes)
        assertEquals(9000L, after[0].durationMs)
        assertEquals(1, after[0].version)
    }

    @Test fun similarGuardsWrongAppAndWrongVerb() {
        val (list, _) = Lessons.recordInto(emptyList(),
            "YouTube par video upload karo", uploadSteps, now = 1L)
        // Alag app, wahi verb — replay nahi
        assertNull(Lessons.findSimilarIn(list,
            "Facebook par video upload karo"))
        // Wahi app, ulta verb — replay nahi
        assertNull(Lessons.findSimilarIn(list,
            "YouTube se video download karo"))
        // Bilkul alag kaam
        assertNull(Lessons.findSimilarIn(list,
            "WhatsApp par message bhejo"))
        assertEquals(0.0, Lessons.similarity(
            "YouTube se video download karo", list[0].key), 0.001)
        assertTrue(Lessons.similarity(
            "YouTube par dusri video upload karo", list[0].key) >= 0.6)
    }

    @Test fun onlySuccessfulStepsRecorded() {
        val pairs = listOf(
            uploadSteps[0] to "YouTube khul gayi. Screen: ...",
            uploadSteps[1] to "\"Create\" screen par nahi mila.",
            uploadSteps[2] to "Daba diya. Nayi screen: ...",
            uploadSteps[3] to "⛔ SECURITY: password field hai",
            uploadSteps[4] to "Daba diya. Nayi screen: ...")
        val ok = Lessons.onlySuccessful(pairs)
        assertEquals(listOf(uploadSteps[0], uploadSteps[2],
            uploadSteps[4]), ok)
        assertTrue(Lessons.isFailureResult("User ne ijazat nahi di"))
        assertFalse(Lessons.isFailureResult("Daba diya. Nayi screen:"))
    }

    @Test fun secretsNeverRecorded() {
        val dirty = listOf(
            """{"tool":"open_app","name":"YouTube"}""",
            """{"tool":"type_text","text":"password: hunter2secret"}""",
            """{"tool":"type_text","text":"482913"}""",
            """{"tool":"type_text","text":"otp 9911 hai"}""",
            """{"tool":"type_text","text":"sk-abcdefgh12345678"}""",
            """{"tool":"tap_text","text":"Password"}""",
            """{"tool":"type_text","text":"api key yahan likho"}""",
            """{"tool":"type_text","text":"Meri video ka title"}""",
            """{"tool":"tap_text","text":"Next"}""")
        val clean = Lessons.cleanSteps(dirty)
        val joined = clean.joinToString(" ")
        assertFalse(joined.contains("hunter2secret"))
        assertFalse(joined.contains("482913"))
        assertFalse(joined.contains("9911"))
        assertFalse(joined.contains("sk-abcdefgh"))
        assertFalse(joined.lowercase().contains("password"))
        assertTrue(joined.contains("Meri video ka title"))
        assertEquals(3, clean.size) // open_app + title + Next

        // Secret steps girne ke baad 2 se kam bachen to record hi nahi
        val (_, outcome) = Lessons.recordInto(emptyList(),
            "YouTube par video upload karo",
            listOf(uploadSteps[0],
                """{"tool":"type_text","text":"123456"}"""), now = 1L)
        assertEquals(Lessons.RecordOutcome.NOT_RECORDED, outcome)

        // Hukum me secret ho to command bhi scrub ho kar save hota hai
        val (list, _) = Lessons.recordInto(emptyList(),
            "YouTube par video upload karo password: hunter2secret",
            uploadSteps, now = 1L)
        assertFalse(list[0].command.contains("hunter2secret"))
    }

    @Test fun failureIncrementsAndVersionBumpOnNewSteps() {
        val (list, _) = Lessons.recordInto(emptyList(),
            "YouTube par video upload karo", uploadSteps, now = 1L)
        // Replay fail (screen badal gayi): failure gina jaye
        val failed = Lessons.noteReplayIn(list, list[0].key, ok = false)
        assertEquals(1, failed[0].failures)
        assertEquals(2, failed[0].runs)
        assertEquals(1, failed[0].version)

        // LLM naya tareeqa le aya (aik extra scroll) — version+1
        val newSteps = uploadSteps + """{"tool":"scroll","direction":"down"}"""
        val (v2, outcome) = Lessons.recordInto(failed,
            "YouTube par dusri video upload karo", newSteps, now = 2L)
        assertEquals(Lessons.RecordOutcome.VERSION_BUMP, outcome)
        assertEquals(1, v2.size) // wahi kaam, dusri entry nahi bani
        assertEquals(2, v2[0].version)
        assertEquals(1, v2[0].failures) // purani gintee mehfooz

        // Wahi steps dobara — version nahi badhta, status bhi nahi
        val (same, outcome2) = Lessons.recordInto(v2,
            "YouTube par video upload karo", newSteps, now = 3L)
        assertEquals(Lessons.RecordOutcome.SAME, outcome2)
        assertEquals(2, same[0].version)
        assertEquals(v2[0].successes + 1, same[0].successes)
    }

    @Test fun mergeKeepsNewFieldsAndOldJsonStillWorks() {
        // Purana backup JSON: sirf k/c/s/ts
        val old = Lessons.learnedFromJson(JSONObject(
            """{"k":"upload video youtube","c":"upload karo",""" +
                """"s":"[1,2]","ts":5}"""))
        assertEquals(1, old.version)
        assertEquals(0, old.runs)
        assertEquals("", old.app)

        val newer = old.copy(stepsJson = "[9]", ts = 9L, version = 3,
            runs = 7, successes = 6, failures = 1, durationMs = 8000,
            app = "YouTube", labels = "Create, Next",
            verify = "Upload ho gaya")
        // Backup purana ho to naya version nahi girta, counts max
        val merged = Lessons.mergeLearned(listOf(newer), listOf(old))
        assertEquals(1, merged.size)
        assertEquals(3, merged[0].version)
        assertEquals("[9]", merged[0].stepsJson)
        assertEquals(7, merged[0].runs)
        assertEquals(6, merged[0].successes)
        // Wahi backup dobara import: gintee nahi phoolti
        val again = Lessons.mergeLearned(merged, listOf(newer))
        assertEquals(7, again[0].runs)

        // Export/import roundtrip: naye fields mehfooz
        val back = Lessons.learnedFromJson(Lessons.learnedToJson(newer))
        assertEquals(newer, back)
    }
}
