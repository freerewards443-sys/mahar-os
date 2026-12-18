package ai.zee.assistant

import ai.zee.assistant.ai.CommandKind
import ai.zee.assistant.ai.CommandRouter
import ai.zee.assistant.social.Social
import ai.zee.assistant.video.VideoStudio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandRouterTest {

    @Test fun openAppsEnglishAndRomanUrdu() {
        assertEquals(CommandKind.OPEN_APP, CommandRouter.parse("Open YouTube").kind)
        assertEquals("youtube", CommandRouter.parse("YouTube kholo").arg)
        assertEquals("capcut", CommandRouter.parse("ZEE, CapCut open karo").arg)
        assertEquals("pubg", CommandRouter.parse("Hey ZEE launch PUBG").arg)
        assertEquals("pubg", CommandRouter.parse("PUBG Mobile chalao").arg)
        assertEquals("whatsapp", CommandRouter.parse("WhatsApp kholo").arg)
        assertEquals("settings", CommandRouter.parse("Settings kholo").arg)
    }

    @Test fun volumeTorchBattery() {
        assertEquals(CommandKind.VOLUME_UP, CommandRouter.parse("awaz barhao").kind)
        assertEquals(CommandKind.VOLUME_DOWN, CommandRouter.parse("volume down karo").kind)
        assertEquals(CommandKind.VOLUME_MUTE, CommandRouter.parse("mute karo").kind)
        assertEquals(CommandKind.TORCH_ON, CommandRouter.parse("torch jalao").kind)
        assertEquals(CommandKind.TORCH_OFF, CommandRouter.parse("torch bujao").kind)
        assertEquals(CommandKind.BATTERY, CommandRouter.parse("battery kitni hai").kind)
        assertEquals(CommandKind.STORAGE, CommandRouter.parse("storage kitni free hai").kind)
        assertEquals(CommandKind.TIME, CommandRouter.parse("time kya hai").kind)
    }

    @Test fun gamingAndNavigation() {
        assertEquals(CommandKind.GAMING_ON, CommandRouter.parse("gaming mode on karo").kind)
        assertEquals(CommandKind.GAMING_OFF, CommandRouter.parse("stop gaming mode").kind)
        val nav = CommandRouter.parse("video studio kholo")
        assertEquals(CommandKind.NAVIGATE, nav.kind)
        assertEquals("studio", nav.arg)
        assertEquals("social", CommandRouter.parse("social media manager kholo").arg)
        assertEquals(CommandKind.DND_SETTINGS, CommandRouter.parse("do not disturb kholo").kind)
    }

    @Test fun reminderAndSearch() {
        val r = CommandRouter.parse("yaad dilao video upload karna hai")
        assertEquals(CommandKind.REMINDER, r.kind)
        assertTrue(r.arg.contains("video upload"))
        val s = CommandRouter.parse("search karo PUBG sensitivity")
        assertEquals(CommandKind.WEB_SEARCH, s.kind)
        assertTrue(s.arg.contains("pubg"))
    }

    @Test fun socialAndHelp() {
        assertEquals(CommandKind.GREETING, CommandRouter.parse("Assalam o Alaikum").kind)
        assertEquals(CommandKind.HELP, CommandRouter.parse("help, kya kar sakti ho").kind)
        assertEquals(CommandKind.WHO_ARE_YOU, CommandRouter.parse("tum kon ho").kind)
        assertEquals(CommandKind.THANKS, CommandRouter.parse("shukriya ZEE").kind)
        assertEquals(CommandKind.UNKNOWN, CommandRouter.parse("quantum physics samjhao").kind)
    }

    @Test fun generatorsProduceRealContent() {
        val plan = VideoStudio.editingPlan("English words", "English Vocabulary", "9:16")
        assertTrue(plan.contains("HOOK"))
        assertTrue(VideoStudio.scriptOutline("x", "MCQ Quiz").contains("MCQ"))
        assertTrue(VideoStudio.captions("x", "YouTube Shorts").contains("00:00"))
        val meta = Social.metadata("English words daily", "YouTube")
        assertTrue(meta.contains("TITLE"))
        assertTrue(Social.hashtags("pubg tips").contains("#pubg"))
        assertTrue(Social.metadata("test", "TikTok").contains("#"))
    }
}
