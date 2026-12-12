package os.mahar.ai

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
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

    fun openAppInfo(ctx: Context) {
        try {
            ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + ctx.packageName)))
        } catch (e: Exception) {
            try { ctx.startActivity(Intent(Settings.ACTION_SETTINGS)) }
            catch (e2: Exception) { }
        }
    }

    /**
     * Android 13+ par APK se install ki hui app ke liye Accessibility on
     * karne par "Restricted setting" dialog aata hai. Pehle Roman-Urdu
     * steps dikhao taake user khud allow kar sake, phir direct buttons.
     */
    fun showAccessibilityGuide(act: Activity) {
        val alreadyOn = accessibilityOn()
        val msg = StringBuilder()
        if (alreadyOn) {
            msg.append("App Control pehle se ON hai ✅\n\n")
        } else {
            msg.append("Agar \"Restricted setting\" wala message aye to ghabrana nahi — " +
                "ye Android ki security hai kyun ke app APK se install hui hai. " +
                "Sirf aik dafa ye steps karne hain:\n\n")
        }
        msg.append(
            "1) Neeche \"App Info kholo\" dabao\n" +
            "   (ya khud jao: Settings > Apps > Mahar AI)\n\n" +
            "2) Upar dayein kone par ⋮ (teen nuqte) dabao > " +
            "\"Allow restricted settings\" chuno\n\n" +
            "3) Fingerprint ya PIN se confirm karo\n\n" +
            "4) Phir wapas aao aur neeche \"Accessibility settings\" dabao > " +
            "Downloaded apps > Mahar AI > ON kar do\n\n" +
            "Agar Settings se na ho raha ho to ye bhi try karo:\n" +
            "• Home screen par Mahar AI icon ko lamba dabao (long-press) > " +
            "App info > ⋮ > Allow restricted settings\n" +
            "• ⋮ wala option aksar tabhi aata hai jab pehle aik dafa " +
            "Accessibility ON karne ki koshish kar chuke ho — pehle wahan " +
            "ja kar Mahar AI dabao, \"Restricted setting\" aye to wapas " +
            "App Info me ⋮ dekho\n" +
            "• Kuch phones par ye option App Info ke upar dayein kone me ya " +
            "\"Advanced\" ke andar hota hai\n\n" +
            "Bas, ye sirf pehli dafa karna hai. Us ke baad main tumhari " +
            "allowlist wali apps chala sakoon ga, aur bhejne se pehle hamesha poochhoon ga.")
        try {
            AlertDialog.Builder(act)
                .setTitle("📱 App Control ON kaisay karoon?")
                .setMessage(msg.toString())
                .setPositiveButton("App Info kholo") { _, _ -> openAppInfo(act) }
                .setNeutralButton("Accessibility settings") { _, _ ->
                    openAccessibilitySettings(act)
                }
                .setNegativeButton("Band karo", null)
                .show()
        } catch (e: Exception) {
            openAccessibilitySettings(act)
        }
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
