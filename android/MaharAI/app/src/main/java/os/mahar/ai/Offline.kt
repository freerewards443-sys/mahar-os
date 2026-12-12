package os.mahar.ai

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Offline mode — internet/API key na ho tab bhi Mahar AI kaam kare:
 * app kholna, time/date, torch, volume, battery, joke/fact, games.
 * Online hote hi sab online features khud wapas.
 */
object Offline {

    fun isOnline(ctx: Context): Boolean {
        return try {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE)
                as ConnectivityManager
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (e: Exception) { true }
    }

    sealed class Cmd {
        object TorchOn : Cmd()
        object TorchOff : Cmd()
        object VolumeUp : Cmd()
        object VolumeDown : Cmd()
        object VolumeMute : Cmd()
        object Battery : Cmd()
        object DateToday : Cmd()
        object Joke : Cmd()
        object Fact : Cmd()
        object Games : Cmd()
        object Help : Cmd()
    }

    fun parse(raw: String): Cmd? {
        val t = AppMastery.normalize(raw)
        return when {
            t.contains("torch") && (t.contains("band") || t.contains("off")) -> Cmd.TorchOff
            t.contains("torch") || t.contains("flash light") ||
                t.contains("flashlight") -> Cmd.TorchOn
            (t.contains("awaz") || t.contains("volume") || t.contains("sound")) &&
                (t.contains("barhao") || t.contains("tez") || t.contains("up") ||
                    t.contains("zyada")) -> Cmd.VolumeUp
            (t.contains("awaz") || t.contains("volume") || t.contains("sound")) &&
                (t.contains("kam") || t.contains("down") || t.contains("halki")) ->
                Cmd.VolumeDown
            t.contains("mute") || t.contains("awaz band") -> Cmd.VolumeMute
            t.contains("battery") -> Cmd.Battery
            t.contains("tariq") || t.contains("date") ||
                (t.contains("aaj") && t.contains("din")) -> Cmd.DateToday
            t.contains("joke") || t.contains("latifa") || t.contains("hasao") -> Cmd.Joke
            t.contains("fact") || t.contains("maloomat batao") -> Cmd.Fact
            t.contains("game") || t.contains("khel") -> Cmd.Games
            t.contains("offline") && (t.contains("kya") || t.contains("help")) -> Cmd.Help
            else -> null
        }
    }

    private val JOKES = listOf(
        "Teacher: Homework kyun nahi kiya? Student: Sir, bijli chali gayi thi. " +
            "Teacher: To mombatti jala lete. Student: Sir, maachis mandir me thi. " +
            "Teacher: To le aate. Student: Sir, nahaya nahi tha. Teacher: Kyun? " +
            "Student: Sir, paani nahi tha — motor bijli se chalti hai! 😄",
        "Doctor: Aap ko araam ki sakht zaroorat hai, neend ki goli de raha hoon. " +
            "Mareez: Kab khaani hai? Doctor: Ye aap ke liye nahi, aap ki biwi ke liye hai! 😄",
        "Pappu: Ammi, aaj school me sab ne mujhe genius kaha. Ammi: Kyun beta? " +
            "Pappu: Teacher ne poochha 2+2 kitne, main ne kaha 5 — sab hansne lage, " +
            "matlab jawab itna acha tha ke khushi se hans pade! 😄",
        "Biwi: Suno, doctor ne kaha hai mujhe Switzerland ya France jana chahiye " +
            "hawa badalne. Shohar: Theek hai, dusre doctor se bhi poochh lete hain, " +
            "shayad wo ghar hi rehne ka keh de! 😄",
        "Student: Sir, main ne apna homework kha liya. Teacher: Kyun?! " +
            "Student: Aap ne kaha tha ke ilm ko hazam karna chahiye! 😄"
    )

    private val FACTS = listOf(
        "Shehad kabhi kharab nahi hota — Misr ki 3000 saal purani qabron me mila " +
            "shehad aaj bhi khaane ke qabil tha. 🍯",
        "Octopus ke teen dil hote hain aur us ka khoon neela hota hai. 🐙",
        "Pakistan ka K2 duniya ki dusri sab se unchi choti hai, lekin Everest se " +
            "zyada mushkil mani jati hai. 🏔️",
        "Insaan ka dimaag itni bijli banata hai ke aik chhota bulb jala sakta hai. 🧠",
        "Chaand har saal Zameen se lagbhag 3.8 cm door ho raha hai. 🌙"
    )

    /** Offline hukum chalao. Return jawab text; Games par null (activity khulegi). */
    fun execute(ctx: Context, cmd: Cmd): String? {
        return try {
            when (cmd) {
                is Cmd.TorchOn -> setTorch(ctx, true)
                is Cmd.TorchOff -> setTorch(ctx, false)
                is Cmd.VolumeUp -> volume(ctx, AudioManager.ADJUST_RAISE)
                is Cmd.VolumeDown -> volume(ctx, AudioManager.ADJUST_LOWER)
                is Cmd.VolumeMute -> volume(ctx, AudioManager.ADJUST_MUTE)
                is Cmd.Battery -> {
                    val i = ctx.registerReceiver(null,
                        IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                    val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
                    val pct = if (level >= 0) level * 100 / scale else -1
                    if (pct >= 0) "Battery $pct% hai 🔋" else "Battery ka pata nahi chal saka."
                }
                is Cmd.DateToday -> "Aaj " + SimpleDateFormat(
                    "EEEE, d MMMM yyyy", Locale.ENGLISH).format(Date()) + " hai."
                is Cmd.Joke -> JOKES.random()
                is Cmd.Fact -> FACTS.random()
                is Cmd.Help -> offlineHelp()
                is Cmd.Games -> null
            }
        } catch (e: Exception) {
            "Ye offline kaam is phone par nahi ho saka (${e.javaClass.simpleName})."
        }
    }

    fun offlineHelp(): String =
        "📴 Offline mode me main ye kar sakta hoon, internet ke baghair:\n" +
            "• App kholo — \"YouTube kholo\", \"WhatsApp kholo\"\n" +
            "• Time/date — \"time batao\", \"aaj ki tariq\"\n" +
            "• Torch — \"torch jalao\" / \"torch band karo\"\n" +
            "• Awaz — \"awaz barhao\" / \"awaz kam karo\" / \"mute\"\n" +
            "• Battery — \"battery kitni hai\"\n" +
            "• Joke/fact — \"joke sunao\"\n" +
            "• Games — \"game khelo\" (Mahar Jump + Snake, bilkul offline)\n" +
            "Internet aate hi research aur online jawab khud wapas aa jayenge."

    private fun setTorch(ctx: Context, on: Boolean): String {
        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = cm.cameraIdList.firstOrNull { camId ->
            cm.getCameraCharacteristics(camId)
                .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return "Is phone me torch (flash) nahi mili."
        cm.setTorchMode(id, on)
        return if (on) "Torch jala di 🔦" else "Torch band kar di."
    }

    private fun volume(ctx: Context, direction: Int): String {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction,
            AudioManager.FLAG_SHOW_UI)
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        return "Awaz ab $cur/$max hai 🔊"
    }

    fun openGames(ctx: Context) {
        val i = Intent(ctx, GamesActivity::class.java)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
    }
}
