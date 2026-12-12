package os.mahar.ai

import android.app.Application
import android.content.Intent
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import kotlin.system.exitProcess

/**
 * Global crash handler: app khamoshi se marne ke bajaye stack trace
 * file me save kar ke dostana Roman-Urdu error screen dikhata hai,
 * taake masla phone se hi diagnose ho sake.
 */
class MaharApp : Application() {
    override fun onCreate() {
        super.onCreate()
        try { CallWatchService.sync(this) } catch (e: Exception) { }
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val sw = StringWriter()
                error.printStackTrace(PrintWriter(sw))
                val trace = sw.toString()
                try {
                    File(filesDir, "last_crash.txt").writeText(
                        "Thread: ${thread.name}\n$trace")
                } catch (e: Exception) { }
                val intent = Intent(this, CrashActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    putExtra("trace", trace.take(6000))
                }
                startActivity(intent)
            } catch (e: Exception) {
                previous?.uncaughtException(thread, error)
            } finally {
                try { Thread.sleep(300) } catch (e: Exception) { }
                exitProcess(1)
            }
        }
    }
}
