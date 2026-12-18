package ai.zee.assistant.social

/** ZEE Social Media Manager — metadata generation (pure, testable). */
object Social {
    val PLATFORMS = listOf("YouTube", "Facebook", "Instagram", "TikTok", "Pinterest", "Threads")

    /** platform -> app package for share intent targeting */
    val PLATFORM_PACKAGES = mapOf(
        "YouTube" to "com.google.android.youtube",
        "Facebook" to "com.facebook.katana",
        "Instagram" to "com.instagram.android",
        "TikTok" to "com.zhiliaoapp.musically",
        "Pinterest" to "com.pinterest",
        "Threads" to "com.instagram.barcelona"
    )

    fun hashtags(topic: String): String {
        val words = topic.lowercase().replace(Regex("[^a-z0-9\\s]"), "")
            .split(" ").filter { it.length > 2 }.take(4)
        val tags = words.map { "#$it" } +
            listOf("#viral", "#trending", "#learnontiktok", "#shorts", "#reels", "#pakistan")
        return tags.distinct().joinToString(" ")
    }

    fun metadata(topic: String, platform: String): String {
        val t = topic.ifBlank { "My New Video" }
        val tags = hashtags(t)
        return when (platform) {
            "YouTube" -> """
TITLE: $t | Asaan Alfaaz Mein Samjhein
DESCRIPTION:
$t — is video mein sab kuch step by step, asaan alfaaz mein.
Agar video pasand aaye to Like + Subscribe karein, bell icon lazmi dabayein!
Comment mein apna sawal likhein, jawab milega.
TAGS: ${tags.replace("#", "").replace(" ", ", ")}
""".trimIndent()
            "TikTok" -> "$t 👀 Aakhir tak dekhein! $tags #fyp"
            "Instagram" -> "$t ✨\nSave karein taake baad mein kaam aaye.\n$tags"
            "Facebook" -> "$t\nPoori video dekhein aur doston ke saath share karein!\n$tags"
            "Pinterest" -> "$t — complete guide. Pin save karein! $tags"
            "Threads" -> "$t — thread shuru karte hain 🧵 $tags"
            else -> "$t\n$tags"
        }
    }

    val CHECKLIST = listOf(
        "Video preview dekha — awaz aur captions theek hain",
        "Title/description/hashtags check kiye",
        "Thumbnail/cover choose kiya (jahan applicable)",
        "Privacy setting check ki (Public/Unlisted)",
        "Publish se pehle final approval diya"
    )
}
