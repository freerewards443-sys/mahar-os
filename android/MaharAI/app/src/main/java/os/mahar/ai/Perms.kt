package os.mahar.ai

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

object Perms {
    fun accessibilityOn(): Boolean = MaharAccessibilityService.isOn()
    fun overlayOn(ctx: Context): Boolean = OverlayService.canShow(ctx)
    fun micOn(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    fun notifOn(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED

    fun openAccessibilitySettings(ctx: Context) {
        try { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        catch (e: Exception) { }
    }

    fun openOverlaySettings(ctx: Context) {
        try {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + ctx.packageName)))
        } catch (e: Exception) {
            try { ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)) }
            catch (e2: Exception) { }
        }
    }

    fun requestMic(act: Activity) {
        ActivityCompat.requestPermissions(act,
            arrayOf(Manifest.permission.RECORD_AUDIO), 41)
    }

    fun requestNotif(act: Activity) {
        if (Build.VERSION.SDK_INT >= 33) {
            ActivityCompat.requestPermissions(act,
                arrayOf(Manifest.permission.POST_NOTIFICATIONS), 42)
        }
    }
}
