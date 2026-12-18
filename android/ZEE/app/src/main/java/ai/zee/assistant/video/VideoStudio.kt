package ai.zee.assistant.video

/** ZEE AI Video Studio — plan/script/caption generation (pure, testable). */
object VideoStudio {
    val TEMPLATES = listOf(
        "Educational", "English Vocabulary", "English Grammar", "MCQ Quiz",
        "Kids Learning", "Documentary", "Animated Story", "YouTube Shorts",
        "Instagram Reels", "TikTok"
    )

    val ASPECTS = listOf(
        "9:16 Portrait (Shorts/Reels/TikTok) — 1080×1920",
        "16:9 Landscape (YouTube) — 1920×1080",
        "1:1 Square — 1080×1080",
        "4:5 Portrait (Feed) — 1080×1350"
    )

    fun editingPlan(topic: String, template: String, aspect: String): String {
        val t = topic.ifBlank { "Your Topic" }
        return """
ZEE EDITING PLAN — $t ($template)
Format: $aspect | Export: 1080p, 30fps, high bitrate

1. HOOK (0–3s): Sab se interesting line/sawal pehle. Bara bold text on screen.
2. INTRO (3–8s): Topic ka wada — viewer ko kya milega.
3. MAIN SCENES: Har point alag scene (5–8s), visual + voiceover + caption.
4. EXAMPLE/DEMO: Ek asaan misal lazmi.
5. RECAP: 3 bullet points tez raftaar se.
6. CTA (aakhri 3s): Follow/Subscribe + next video ka teaser.

Editing notes:
• Har 2–3 second mein visual change (zoom/cut/B-roll) retention ke liye.
• Captions: bold, center-bottom, ek line mein 3–5 alfaaz.
• Music: halki background, voice se 12–18dB neeche.
• CapCut mein: Auto Captions → style check → Export 1080p.
""".trimIndent()
    }

    fun scriptOutline(topic: String, template: String): String {
        val t = topic.ifBlank { "Your Topic" }
        return when (template) {
            "English Vocabulary" -> """
SCRIPT — $t (Vocabulary)
Hook: "Aaj ke 5 alfaaz aapki English badal dein ge!"
Har lafz ke liye: Word → Pronunciation → Urdu matlab → Ek jumla (example) → On-screen spelling.
Aakhir mein: saare 5 alfaaz ek saath recap + comment mein apna jumla likhne ki dawat.
""".trimIndent()
            "MCQ Quiz" -> """
SCRIPT — $t (MCQ)
Hook: "Sirf genius log saare jawab dein ge!"
Har sawal: Sawal (5s timer) → 4 options → Jawab + chhoti si wazahat.
Aakhir mein score batayein aur comment mein score likhne ko kahein.
""".trimIndent()
            "Documentary" -> """
SCRIPT — $t (Documentary)
Cold open: sab se hairan-kun fact.
Act 1: Pas-e-manzar (kab, kahan, kon).
Act 2: Asal waqia / turning point.
Act 3: Nateeja aur aaj ka asar.
Har act ke beech map/photo B-roll + halki suspense music.
""".trimIndent()
            else -> """
SCRIPT — $t ($template)
Hook (0–3s): "$t ke baare mein ye baat aapko hairan kar degi!"
Point 1: Bunyadi baat asaan alfaaz mein.
Point 2: Misal ke saath samjhayein.
Point 3: Aam galti jo log karte hain.
Recap + CTA: "Follow karein, kal agla part!"
""".trimIndent()
        }
    }

    fun captions(topic: String, template: String): String {
        val t = topic.ifBlank { "Your Topic" }
        return """
00:00 $t — shuru karte hain!
00:03 Aaj aap seekhein ge sab kuch asaan alfaaz mein
00:08 Point number 1
00:15 Ek asaan misal dekhte hain
00:25 Point number 2
00:35 Aam galti se bachein
00:45 Recap: teen ahem baatein
00:55 Follow karein — agla part kal!

(CapCut Auto Captions se asal voice ke mutabiq time adjust kar lein.)
""".trimIndent()
    }
}
