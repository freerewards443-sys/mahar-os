package os.mahar.ai

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions

/**
 * PRESENCE (v2.4) — front camera se waqfay par sirf "chehra hai ya
 * nahi" check. Photo SAVE nahi hoti, kahin bheji nahi jati, face
 * pehchan (recognition) nahi — sirf maujoodgi. Rehan na ho to Call
 * Mode auto ON + mic band; wapas aye to salaam + report.
 * Limit: andhera / phone ulta / camera dhaka ho to pata nahi chalta.
 * Battery: zyada — is liye default OFF, waqfa 90 second.
 */
object Presence {
    const val INTERVAL_MS = 90_000L
    @Volatile var present: Boolean? = null
    @Volatile var lastCheckMs = 0L
    @Volatile var lastError = ""

    private fun sp(ctx: Context) =
        ctx.getSharedPreferences("mahar_presence", Context.MODE_PRIVATE)
    fun enabled(ctx: Context): Boolean = sp(ctx).getBoolean("on", false)

    fun setEnabled(ctx: Context, on: Boolean): String {
        if (on && ContextCompat.checkSelfPermission(ctx,
                Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            return "📷 Presence ke liye camera ki ijazat chahiye — " +
                "Settings > Apps > Mahar AI > Permissions > Camera ON karo, " +
                "phir 'presence on karo' kaho. Photo save nahi hogi."
        }
        sp(ctx).edit().putBoolean("on", on).apply()
        FeatureToggles.setOn(ctx, "presence", on)
        return if (on) {
            try {
                val i = Intent(ctx, PresenceService::class.java)
                if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i)
                else ctx.startService(i)
            } catch (e: Exception) {
                return "Presence shuru nahi hui (${e.javaClass.simpleName})."
            }
            "📷 Presence ON — har 90 second me front camera se sirf " +
            "chehra hai/na-hai check hoga, photo save nahi hogi. " +
            "Tum na ho to Call Mode khud ON, wapas aao to salaam + report. " +
            "Battery zyada lagegi."
        } else {
            try { ctx.stopService(Intent(ctx, PresenceService::class.java)) }
            catch (e: Exception) { }
            present = null
            "📷 Presence band kar di. Camera ab check nahi karega."
        }
    }

    /** Halat badli to amal. Pure-ish — state machine test hoti hai. */
    fun transition(was: Boolean?, now: Boolean): String = when {
        was == true && !now -> "left"
        was == false && now -> "returned"
        was == null && now -> "first_present"
        was == null && !now -> "first_absent"
        else -> "same"
    }

    fun onResult(ctx: Context, faceSeen: Boolean) {
        val was = present
        present = faceSeen
        lastCheckMs = System.currentTimeMillis()
        when (transition(was, faceSeen)) {
            "left", "first_absent" -> {
                if (!CallMode.enabled(ctx)) CallMode.setEnabled(ctx, true)
                Prefs.setMicEnabled(ctx, false)
                CallMode.notify(ctx, "📷 Presence: Rehan maujood nahi",
                    "Call Mode khud ON kar diya, mic band. Call aye to " +
                    "Mahar AI attend karega.", key = "presence")
                CallDiag.log(ctx, "PRESENCE",
                    "Chehra nahi mila — Call Mode auto ON, mic band.")
            }
            "returned" -> {
                val name = Prefs.userName(ctx).ifBlank { "Rehan" }
                Voice.speak(ctx, "Assalam-o-Alaikum $name, wapas aa gaye. " +
                    "Peeche Call Mode ON tha, report Call Mode screen par hai.",
                    force = true)
                CallMode.notify(ctx, "📷 Presence: $name wapas aa gaye",
                    "Salaam kar diya. Call reports Call Mode screen par dekho.", key = "presence")
                CallDiag.log(ctx, "PRESENCE", "Chehra mila — wapas aane ki report di.")
            }
        }
    }
}

class PresenceService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var thread: HandlerThread? = null
    private var bg: Handler? = null
    @Volatile private var checking = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        thread = HandlerThread("mahar-presence").apply { start() }
        bg = Handler(thread!!.looper)
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(
                "mahar_presence", "Presence check",
                NotificationManager.IMPORTANCE_LOW))
        }
        val notif = NotificationCompat.Builder(this, "mahar_presence")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("📷 Presence ON")
            .setContentText("Waqfay se chehra check — photo save nahi hoti")
            .setOngoing(true).build()
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(4711, notif,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA)
            } else startForeground(4711, notif)
        } catch (e: Exception) { stopSelf(); return }
        schedule(3_000L)
    }

    private fun schedule(delay: Long) {
        main.postDelayed({
            if (!Presence.enabled(this)) { stopSelf(); return@postDelayed }
            checkOnce()
            schedule(Presence.INTERVAL_MS)
        }, delay)
    }

    private fun checkOnce() {
        if (checking) return
        checking = true
        val ctx = applicationContext
        try {
            val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val frontId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(
                    CameraCharacteristics.LENS_FACING) ==
                    CameraCharacteristics.LENS_FACING_FRONT
            } ?: run { checking = false; Presence.lastError = "front camera nahi"; return }
            val reader = ImageReader.newInstance(640, 480,
                ImageFormat.YUV_420_888, 2)
            var done = false
            fun finish(face: Boolean?) {
                if (done) return; done = true; checking = false
                try { reader.close() } catch (e: Exception) { }
                if (face != null) Presence.onResult(ctx, face)
            }
            reader.setOnImageAvailableListener({ r ->
                val image = try { r.acquireLatestImage() } catch (e: Exception) { null }
                if (image == null) { finish(null); return@setOnImageAvailableListener }
                try {
                    val input = InputImage.fromMediaImage(image, 270)
                    val detector = FaceDetection.getClient(
                        FaceDetectorOptions.Builder()
                            .setPerformanceMode(
                                FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                            .build())
                    detector.process(input)
                        .addOnSuccessListener { faces ->
                            try { image.close() } catch (e: Exception) { }
                            detector.close()
                            finish(faces.isNotEmpty())
                        }
                        .addOnFailureListener { e ->
                            Presence.lastError = e.javaClass.simpleName
                            try { image.close() } catch (e2: Exception) { }
                            detector.close()
                            finish(null)
                        }
                } catch (e: Exception) {
                    Presence.lastError = e.javaClass.simpleName
                    try { image.close() } catch (e2: Exception) { }
                    finish(null)
                }
            }, bg)
            cm.openCamera(frontId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    try {
                        camera.createCaptureSession(listOf(reader.surface),
                            object : CameraCaptureSession.StateCallback() {
                                override fun onConfigured(
                                    session: CameraCaptureSession) {
                                    try {
                                        val req = camera.createCaptureRequest(
                                            CameraDevice.TEMPLATE_PREVIEW)
                                        req.addTarget(reader.surface)
                                        session.capture(req.build(), null, bg)
                                        main.postDelayed({
                                            try { session.close() } catch (e: Exception) { }
                                            try { camera.close() } catch (e: Exception) { }
                                            if (!done) finish(null)
                                        }, 6_000L)
                                    } catch (e: Exception) {
                                        try { camera.close() } catch (e2: Exception) { }
                                        finish(null)
                                    }
                                }
                                override fun onConfigureFailed(
                                    session: CameraCaptureSession) {
                                    try { camera.close() } catch (e: Exception) { }
                                    finish(null)
                                }
                            }, bg)
                    } catch (e: Exception) {
                        try { camera.close() } catch (e2: Exception) { }
                        finish(null)
                    }
                }
                override fun onDisconnected(camera: CameraDevice) {
                    try { camera.close() } catch (e: Exception) { }
                    finish(null)
                }
                override fun onError(camera: CameraDevice, error: Int) {
                    Presence.lastError = "camera error $error"
                    try { camera.close() } catch (e: Exception) { }
                    finish(null)
                }
            }, bg)
        } catch (e: Exception) {
            Presence.lastError = e.javaClass.simpleName
            checking = false
        }
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        try { thread?.quitSafely() } catch (e: Exception) { }
        super.onDestroy()
    }
}
