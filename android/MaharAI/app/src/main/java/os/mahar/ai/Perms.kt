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
            "SAHI TARTIB ye hai (order ulta karne se ⋮ nahi aata):\n\n" +
            "1) Pehle neeche \"Accessibility settings\" dabao > " +
            "Downloaded apps > \"Mahar AI — App Control\" par tap karo\n" +
            "   \"Restricted setting\" popup aayega — OK dabao. " +
            "Ye popup aana lazmi hai, isi se agla option khulta hai.\n\n" +
            "2) Foran wapas aa kar neeche \"App Info kholo\" dabao " +
            "(ya Mahar AI icon lamba dabao > App info)\n\n" +
            "3) Ab upar dayein kone par ⋮ (teen nuqte) aana chahiye > " +
            "\"Allow restricted settings\" chuno\n" +
            "   (⋮ sirf step 1 wala popup aane ke BAAD aata hai. " +
            "Nayi version install karne par ye dobara karna parta hai.)\n\n" +
            "4) Fingerprint ya PIN se confirm karo\n\n" +
            "5) Wapas Accessibility > Downloaded apps > " +
            "\"Mahar AI — App Control\" > switch ON > Allow\n\n" +
            "Infinix/Tecno/itel phones par itna aur kar lo, warna phone " +
            "service band kar deta hai:\n" +
            "• Phone Master > Auto-start management > Mahar AI ON\n" +
            "• App Info > Battery > Unrestricted (ya Don't optimize)\n\n" +
            "Bas, ye sirf pehli dafa karna hai. Us ke baad main tumhari " +
            "allowlist wali apps chala sakoon ga, aur bhejne se pehle " +
            "hamesha poochhoon ga.")
        try {
            AlertDialog.Builder(act)
                .setTitle("📱 App Control ON kaisay karoon?")
                .setMessage(msg.toString())
                .setPositiveButton("1) Accessibility settings") { _, _ ->
                    openAccessibilitySettings(act)
                }
                .setNeutralButton("2) App Info kholo") { _, _ -> openAppInfo(act) }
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
