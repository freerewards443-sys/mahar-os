package os.mahar.ai

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject

/**
 * DATA BACHAO mode: ON ho to mobile data mehfooz —
 * online (Edge/Azure) awaaz band, sirf offline awaaz chalti hai,
 * aur bari downloads (app update / voice packs) sirf Wi-Fi par hoti hain.
 * Default OFF hai; user Settings se ON karta hai.
 */
object DataBachao {

    const val BLOCKED_MSG =
        "Data Bachao ON hai — bari download sirf Wi-Fi par hogi. " +
            "Wi-Fi se connect kar ke dobara try karo, ya Settings me " +
            "Data Bachao OFF kar do."

    fun isOn(ctx: Context): Boolean = Prefs.dataBachao(ctx)

    /** Abhi Wi-Fi par hain ya nahi. Ghalti ho to false (data bacha rahe). */
    fun isWifi(ctx: Context): Boolean = try {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE)
            as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    } catch (e: Exception) { false }

    /** Pure rule: Data Bachao OFF ho, ya Wi-Fi ho — tab download chalegi. */
    fun canBigDownload(on: Boolean, wifi: Boolean): Boolean = !on || wifi

    fun canBigDownload(ctx: Context): Boolean =
        canBigDownload(isOn(ctx), isWifi(ctx))
}

/**
 * OFFLINE QUEUE: internet na ho to hukum yahan mehfooz ho jata hai,
 * taake baad me (internet/Wi-Fi ane par) chalaya ja sake.
 * Storage: SharedPreferences "mahar_queue" me JSON array —
 * app update par bhi rehta hai (uninstall par hi jata hai).
 * Zyada se zyada 50 hukum; us se zyada hon to sab se purana nikal jata hai.
 * Risky hukum (paisa/delete/password...) par nishan lagta hai —
 * wo chalane se pehle user ki ijazat lazmi hai.
 */
object OfflineQueue {

    private const val PREFS = "mahar_queue"
    private const val KEY = "items"
    private const val MAX_ITEMS = 50
    private const val CHANNEL = "mahar_queue"

    data class Item(val id: Long, val text: String, val at: Long,
                    val risky: Boolean)

    /**
     * Risky hukum pehchano: paisa/payment, delete, message bhejna,
     * password/OTP, order — ye baghair ijazat kabhi khud nahi chalne.
     * Pure logic, unit test hoti hai.
     */
    fun isRisky(text: String): Boolean {
        val t = text.lowercase()
        return listOf(
            "paisa", "paisay", "paise", "pay", "payment", "delete",
            "bhejo", "bhej do", "send message", "password", "otp",
            "order karo", "place order"
        ).any { t.contains(it) }
    }

    @Synchronized
    fun enqueue(ctx: Context, text: String): Item {
        val clean = text.trim()
        val now = System.currentTimeMillis()
        val items = list(ctx).toMutableList()
        // Id hamesha unique: waqt hi id hai, takrao ho to aik aage
        var id = now
        while (items.any { it.id == id }) id++
        val item = Item(id, clean, now, isRisky(clean))
        items.add(item)
        // Cap 50: sab se purane nikaal do
        save(ctx, items.takeLast(MAX_ITEMS))
        return item
    }

    @Synchronized
    fun list(ctx: Context): List<Item> {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, "[]") ?: "[]"
        val out = mutableListOf<Item>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(Item(o.optLong("id"), o.optString("text"),
                    o.optLong("at"), o.optBoolean("risky")))
            }
        } catch (e: Exception) { }
        return out.sortedBy { it.at }
    }

    @Synchronized
    fun remove(ctx: Context, id: Long) {
        save(ctx, list(ctx).filter { it.id != id })
    }

    @Synchronized
    fun clear(ctx: Context) {
        save(ctx, emptyList())
    }

    private fun save(ctx: Context, items: List<Item>) {
        val arr = JSONArray()
        for (item in items) {
            val o = JSONObject()
            o.put("id", item.id); o.put("text", item.text)
            o.put("at", item.at); o.put("risky", item.risky)
            arr.put(o)
        }
        // commit(): app band/kill ho jaye to bhi queue mehfooz rahe
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, arr.toString()).commit()
    }

    /** Roman Urdu me pending hukumon ki list — chat/screen par dikhane ke liye. */
    fun summary(ctx: Context): String {
        val items = list(ctx)
        if (items.isEmpty())
            return "Offline queue khaali hai — koi hukum pending nahi hai ✅"
        val sb = StringBuilder(
            "📥 Offline queue me ${items.size} hukum pending hain:\n")
        items.forEachIndexed { i, item ->
            sb.append("${i + 1}. ${item.text}")
            if (item.risky)
                sb.append("  ⚠️ risky hai — chalane se pehle tumhari " +
                    "ijazat chahiye gi")
            if (i < items.size - 1) sb.append("\n")
        }
        return sb.toString()
    }

    /**
     * Notification dikhao (masalan internet wapas ane par).
     * Tap karne se app khulta hai. POST_NOTIFICATIONS permission na ho
     * to khamoshi se kuch nahi hota — crash kabhi nahi.
     */
    fun notify(ctx: Context, title: String, body: String) {
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE)
                as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(NotificationChannel(
                    CHANNEL, "Mahar AI Offline Queue",
                    NotificationManager.IMPORTANCE_DEFAULT))
            }
            val intent = Intent(ctx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pi = PendingIntent.getActivity(ctx, 91, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE)
            val notif = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            nm.notify(9100, notif)
        } catch (e: Exception) { }
    }
}
