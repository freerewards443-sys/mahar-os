package os.mahar.ai

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Base64
import androidx.core.content.ContextCompat

/**
 * Gallery ka "Mahar AI" folder (Movies/Mahar AI).
 * User apni videos is folder me daalta hai, Mahar AI wahan se utha kar
 * upload karta hai — gallery me har dafa dhoondna nahi parta.
 * Scoped storage: folder MediaStore se banta hai (welcome video ke saath),
 * user ki daali videos parhne ke liye READ_MEDIA_VIDEO permission chahiye
 * (sirf video parhna, aur kuch nahi — wajah app me saaf likhi hai).
 */
object GalleryFolder {

    const val RELATIVE_PATH = "Movies/Mahar AI"
    const val WELCOME_NAME = "Mahar AI - apni video is folder me daalo.mp4"

    data class Video(val uri: Uri, val name: String, val size: Long,
                     val dateAdded: Long, val durationMs: Long)

    fun neededPermission(): String? = when {
        Build.VERSION.SDK_INT >= 33 -> Manifest.permission.READ_MEDIA_VIDEO
        Build.VERSION.SDK_INT >= 23 -> Manifest.permission.READ_EXTERNAL_STORAGE
        else -> null
    }

    fun hasPermission(ctx: Context): Boolean {
        val perm = neededPermission() ?: return true
        return ContextCompat.checkSelfPermission(ctx, perm) ==
            PackageManager.PERMISSION_GRANTED
    }

    /**
     * Folder banao: MediaStore me welcome video daal kar Movies/Mahar AI
     * album gallery me nazar ane lagta hai. Pehle se ho to dobara nahi.
     */
    fun ensureFolder(ctx: Context): Boolean {
        if (listVideos(ctx).any { it.name == WELCOME_NAME }) return true
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, WELCOME_NAME)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= 29) {
                    put(MediaStore.Video.Media.RELATIVE_PATH, RELATIVE_PATH)
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
            }
            val uri = ctx.contentResolver.insert(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            ctx.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(Base64.decode(WELCOME_MP4_B64, Base64.DEFAULT))
            }
            if (Build.VERSION.SDK_INT >= 29) {
                val done = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                ctx.contentResolver.update(uri, done, null, null)
            }
            true
        } catch (e: Exception) { false }
    }

    /** Folder ki videos, sab se nayi pehle. Welcome video shamil nahi. */
    fun listVideos(ctx: Context, includeWelcome: Boolean = false): List<Video> {
        val out = mutableListOf<Video>()
        try {
            val projection = arrayOf(
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.SIZE,
                MediaStore.Video.Media.DATE_ADDED,
                MediaStore.Video.Media.DURATION
            )
            val (selection, args) = if (Build.VERSION.SDK_INT >= 29) {
                "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?" to
                    arrayOf("$RELATIVE_PATH%")
            } else {
                @Suppress("DEPRECATION")
                "${MediaStore.Video.Media.DATA} LIKE ?" to
                    arrayOf("%/Movies/Mahar AI/%")
            }
            ctx.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI, projection,
                selection, args,
                "${MediaStore.Video.Media.DATE_ADDED} DESC"
            )?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(1) ?: continue
                    if (!includeWelcome && name == WELCOME_NAME) continue
                    val id = c.getLong(0)
                    out.add(Video(
                        Uri.withAppendedPath(
                            MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id.toString()),
                        name, c.getLong(2), c.getLong(3), c.getLong(4)))
                }
            }
        } catch (e: Exception) { }
        return out
    }

    fun latestVideo(ctx: Context): Video? = listVideos(ctx).firstOrNull()

    /** Prompt ke liye folder ki halat. */
    fun promptContext(ctx: Context): String {
        val videos = listVideos(ctx)
        if (videos.isEmpty()) {
            return "MAHAR AI FOLDER: gallery ke \"Mahar AI\" folder " +
                "(Movies/Mahar AI) me abhi koi video nahi hai. Upload ka hukum " +
                "aye to user ko batao: video is folder me daalo, main wahan se " +
                "utha kar upload kar doon ga. Ya gallery se chunne ka poochho " +
                "(aik hi sawal me).\n"
        }
        val list = videos.take(5).joinToString("\n") {
            "- ${it.name} (${it.size / 1048576.0} MB)"
        }
        return "MAHAR AI FOLDER: gallery ke \"Mahar AI\" folder me ye videos hain " +
            "(sab se nayi pehle):\n$list\n" +
            "Upload ka hukum aye aur user ne video na batayi ho to SAB SE NAYI " +
            "video (${videos.first().name}) hi upload karo — poochho mat. " +
            "share_latest_video tool se video seedha target app me bhejo, " +
            "phir title/SEO khud likh kar upload mukammal karo.\n"
    }

    // 1 second ki teal welcome video (1.7 KB) — folder banane ke liye
    private const val WELCOME_MP4_B64 =
        "AAAAIGZ0eXBpc29tAAACAGlzb21pc28yYXZjMW1wNDEAAAN3bW9vdgAAAGxtdmhkAAAAAAAAAAAAAAAAAAAD6AAAA+gAAQAAAQAAAAAAAAAAAAAAAAEAAAAAAAAAAAAAAAAAAAABAAAAAAAAAAAAAAAAAABAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAgAAAqF0cmFrAAAAXHRraGQAAAADAAAAAAAAAAAAAAABAAAAAAAAA+gAAAAAAAAAAAAAAAAAAAAAAAEAAAAAAAAAAAAAAAAAAAABAAAAAAAAAAAAAAAAAABAAAAAAKAAAABaAAAAAAAkZWR0cwAAABxlbHN0AAAAAAAAAAEAAAPoAAAQAAABAAAAAAIZbWRpYQAAACBtZGhkAAAAAAAAAAAAAAAAAAAoAAAAKABVxAAAAAAALWhkbHIAAAAAAAAAAHZpZGUAAAAAAAAAAAAAAABWaWRlb0hhbmRsZXIAAAABxG1pbmYAAAAUdm1oZAAAAAEAAAAAAAAAAAAAACRkaW5mAAAAHGRyZWYAAAAAAAAAAQAAAAx1cmwgAAAAAQAAAYRzdGJsAAAAwHN0c2QAAAAAAAAAAQAAALBhdmMxAAAAAAAAAAEAAAAAAAAAAAAAAAAAAAAAAKAAWgBIAAAASAAAAAAAAAABFUxhdmM2Mi4yOC4xMDIgbGlieDI2NAAAAAAAAAAAAAAAGP//AAAANmF2Y0MBZAAK/+EAGWdkAAqs2UKN+TARAAADAAEAAAMACg8SJZYBAAZo6+BNLIv9+PgAAAAAEHBhc3AAAAABAAAAAQAAABRidHJ0AAAAAAAAGIAAAAAAAAAAGHN0dHMAAAAAAAAAAQAAAAUAAAgAAAAAFHN0c3MAAAAAAAAAAQAAAAEAAAA4Y3R0cwAAAAAAAAAFAAAAAQAAEAAAAAABAAAoAAAAAAEAABAAAAAAAQAAAAAAAAABAAAIAAAAABxzdHNjAAAAAAAAAAEAAAABAAAABQAAAAEAAAAoc3RzegAAAAAAAAAAAAAABQAAAt8AAAANAAAADAAAAAwAAAAMAAAAFHN0Y28AAAAAAAAAAQAAA6cAAABidWR0YQAAAFptZXRhAAAAAAAAACFoZGxyAAAAAAAAAABtZGlyYXBwbAAAAAAAAAAAAAAAAC1pbHN0AAAAJal0b28AAAAdZGF0YQAAAAEAAAAATGF2ZjYyLjEyLjEwMgAAAAhmcmVlAAADGG1kYXQAAAKtBgX//6ncRem95tlIt5Ys2CDZI+7veDI2NCAtIGNvcmUgMTY0IHIzMTA4IDMxZTE5ZjkgLSBILjI2NC9NUEVHLTQgQVZDIGNvZGVjIC0gQ29weWxlZnQgMjAwMy0yMDIzIC0gaHR0cDovL3d3dy52aWRlb2xhbi5vcmcveDI2NC5odG1sIC0gb3B0aW9uczogY2FiYWM9MSByZWY9MyBkZWJsb2NrPTE6MDowIGFuYWx5c2U9MHgzOjB4MTEzIG1lPWhleCBzdWJtZT03IHBzeT0xIHBzeV9yZD0xLjAwOjAuMDAgbWl4ZWRfcmVmPTEgbWVfcmFuZ2U9MTYgY2hyb21hX21lPTEgdHJlbGxpcz0xIDh4OGRjdD0xIGNxbT0wIGRlYWR6b25lPTIxLDExIGZhc3RfcHNraXA9MSBjaHJvbWFfcXBfb2Zmc2V0PS0yIHRocmVhZHM9MyBsb29rYWhlYWRfdGhyZWFkcz0xIHNsaWNlZF90aHJlYWRzPTAgbnI9MCBkZWNpbWF0ZT0xIGludGVybGFjZWQ9MCBibHVyYXlfY29tcGF0PTAgY29uc3RyYWluZWRfaW50cmE9MCBiZnJhbWVzPTMgYl9weXJhbWlkPTIgYl9hZGFwdD0xIGJfYmlhcz0wIGRpcmVjdD0xIHdlaWdodGI9MSBvcGVuX2dvcD0wIHdlaWdodHA9MiBrZXlpbnQ9MjUwIGtleWludF9taW49NSBzY2VuZWN1dD00MCBpbnRyYV9yZWZyZXNoPTAgcmNfbG9va2FoZWFkPTQwIHJjPWNyZiBtYnRyZWU9MSBjcmY9NDUuMCBxY29tcD0wLjYwIHFwbWluPTAgcXBtYXg9NjkgcXBzdGVwPTQgaXBfcmF0aW89MS40MCBhcT0xOjEuMDAAgAAAACpliIQAEv/9Qk3vVo3+s6/d16uL+mavaEBn09j829PLI1lwswBDgAxIyHsAAAAJQZokbEP/ALaAAAAACEGeQniCHxZRAAAACAGeYXRD/xdwAAAACAGeY2pD/xdx"
}
