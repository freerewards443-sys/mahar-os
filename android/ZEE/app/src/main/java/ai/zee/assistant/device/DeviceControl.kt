package ai.zee.assistant.device

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.provider.Settings

/** Android-supported device actions only — no unrestricted OS control claims. */
object DeviceControl {

    /** canonical app key -> candidate packages (first installed wins) */
    val APP_PACKAGES: Map<String, List<String>> = mapOf(
        "youtube" to listOf("com.google.android.youtube"),
        "capcut" to listOf("com.lemon.lvoverseas"),
        "pubg" to listOf("com.tencent.ig", "com.pubg.krmobile", "com.rekoo.pubgm", "com.vng.pubgmobile"),
        "whatsapp" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "facebook" to listOf("com.facebook.katana", "com.facebook.lite"),
        "instagram" to listOf("com.instagram.android"),
        "tiktok" to listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"),
        "pinterest" to listOf("com.pinterest"),
        "threads" to listOf("com.instagram.barcelona"),
        "telegram" to listOf("org.telegram.messenger"),
        "gmail" to listOf("com.google.android.gm"),
        "chrome" to listOf("com.android.chrome"),
        "playstore" to listOf("com.android.vending"),
        "vn" to listOf("com.frontrow.vlog"),
        "kinemaster" to listOf("com.nexstreaming.app.kinemasterfree"),
        "maps" to listOf("com.google.android.apps.maps"),
        "calculator" to listOf("com.google.android.calculator", "com.android.calculator2"),
        "clock" to listOf("com.google.android.deskclock", "com.android.deskclock")
    )

    fun isInstalled(context: Context, pkg: String): Boolean = try {
        context.packageManager.getPackageInfo(pkg, 0); true
    } catch (e: Exception) { false }

    fun launchPackage(context: Context, pkg: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try { context.startActivity(intent); true } catch (e: Exception) { false }
    }

    /** Returns display result; honest when app is not installed. */
    fun openApp(context: Context, key: String): String {
        when (key) {
            "settings" -> {
                context.startActivity(Intent(Settings.ACTION_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return "Settings khol di."
            }
            "camera" -> {
                return try {
                    context.startActivity(Intent(MediaStore.ACTION_IMAGE_CAPTURE)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); "Camera khol diya."
                } catch (e: Exception) { "Camera app nahi mila." }
            }
            "gallery" -> {
                return try {
                    context.startActivity(Intent(Intent.ACTION_VIEW)
                        .setType("image/*").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    "Gallery khol di."
                } catch (e: Exception) { "Gallery app nahi mila." }
            }
            "downloads" -> return openDownloads(context)
            "files" -> {
                return try {
                    context.startActivity(Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .setType("*/*").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    "Files khol diye — file choose karein."
                } catch (e: Exception) { "File manager nahi mila." }
            }
        }
        val candidates = APP_PACKAGES[key] ?: return "Ye app mujhe nahi pata: $key"
        for (pkg in candidates) if (launchPackage(context, pkg)) {
            return "${key.replaceFirstChar { it.uppercase() }} khol diya."
        }
        return "${key.replaceFirstChar { it.uppercase() }} is phone par installed nahi hai."
    }

    fun openDownloads(context: Context): String = try {
        context.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        "Downloads folder khol diya."
    } catch (e: Exception) { "Downloads nahi khul saka." }

    fun openDndSettings(context: Context): String = try {
        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        "Do Not Disturb settings khol di — wahan se on/off karein. (Android ZEE ko khud DND toggle karne ki ijazat nahi deta jab tak access na dein.)"
    } catch (e: Exception) { "DND settings nahi khuli." }

    fun batteryPercent(context: Context): Int {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        return if (level >= 0 && scale > 0) (level * 100 / scale) else -1
    }

    fun isCharging(context: Context): Boolean {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        return status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
    }

    fun storageInfo(): Pair<Long, Long> { // free, total bytes
        val stat = StatFs(Environment.getDataDirectory().path)
        return stat.availableBytes to stat.totalBytes
    }

    fun networkInfo(context: Context): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "Offline"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi connected"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data connected"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet connected"
            else -> "Connected"
        }
    }

    fun adjustVolume(context: Context, direction: Int): String {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (direction == 0) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
            return "Awaz mute kar di."
        }
        am.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            if (direction > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
            AudioManager.FLAG_SHOW_UI
        )
        val pct = am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 /
            am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return "Volume ab $pct% hai."
    }

    private var torchOn = false
    fun setTorch(context: Context, on: Boolean): String {
        return try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it)
                    .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return "Is phone par torch nahi mili."
            cm.setTorchMode(id, on)
            torchOn = on
            if (on) "Torch jala di." else "Torch buja di."
        } catch (e: Exception) {
            "Torch nahi chali: ${e.message ?: "error"}"
        }
    }

    fun webSearch(context: Context, query: String): String {
        val uri = Uri.parse("https://www.google.com/search?q=" + Uri.encode(query))
        return try {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "\"$query\" search khol di."
        } catch (e: Exception) { "Browser nahi mila." }
    }

    data class InstalledApp(val label: String, val pkg: String)

    fun launchableApps(context: Context): List<InstalledApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .map { InstalledApp(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
            .distinctBy { it.pkg }
            .filter { it.pkg != context.packageName }
            .sortedBy { it.label.lowercase() }
    }

    data class MediaItem(val name: String, val uri: Uri, val size: Long, val kind: String, val dateAdded: Long)

    /** Recent media via MediaStore; caller must hold the right permission. */
    fun recentMedia(context: Context, kind: String, limit: Int = 60): List<MediaItem> {
        val collection = when (kind) {
            "video" -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            "audio" -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            "doc" -> MediaStore.Files.getContentUri("external")
            else -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_ADDED
        )
        val selection = if (kind == "doc")
            "${MediaStore.Files.FileColumns.MEDIA_TYPE} = ${MediaStore.Files.FileColumns.MEDIA_TYPE_DOCUMENT}"
        else null
        val out = mutableListOf<MediaItem>()
        try {
            context.contentResolver.query(
                collection, projection, selection, null,
                "${MediaStore.MediaColumns.DATE_ADDED} DESC"
            )?.use { c ->
                val idI = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameI = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeI = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val dateI = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                while (c.moveToNext() && out.size < limit) {
                    out.add(
                        MediaItem(
                            c.getString(nameI) ?: "(no name)",
                            Uri.withAppendedPath(collection, c.getLong(idI).toString()),
                            c.getLong(sizeI), kind, c.getLong(dateI)
                        )
                    )
                }
            }
        } catch (e: Exception) { /* permission missing -> empty, UI explains */ }
        return out
    }

    fun formatBytes(bytes: Long): String = when {
        bytes >= 1_073_741_824 -> String.format("%.1f GB", bytes / 1_073_741_824.0)
        bytes >= 1_048_576 -> String.format("%.1f MB", bytes / 1_048_576.0)
        bytes >= 1024 -> String.format("%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}
