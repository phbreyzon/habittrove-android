package dev.mrf.habittrove.service

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/**
 * Packages that must never be blocked. Blocking system UI or the Settings app
 * could otherwise make it impossible to turn the accessibility service off.
 */
object AppBlockingPolicy {
    private val criticalPackages = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.google.android.settings",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.incallui",
        "com.google.android.dialer",
        "com.android.dialer",
    )

    fun isCriticalPackage(packageName: String): Boolean =
        packageName in criticalPackages || packageName.startsWith("com.android.systemui")

    fun homePackages(context: Context): Set<String> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return runCatching {
            context.packageManager
                .queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
                .map { it.activityInfo.packageName }
                .toSet()
        }.getOrDefault(emptySet())
    }

    fun isBlockable(context: Context, packageName: String): Boolean {
        if (packageName == context.packageName) return false
        if (isCriticalPackage(packageName)) return false
        if (packageName in homePackages(context)) return false
        return true
    }

    fun inputMethodPackages(context: Context): Set<String> {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE)
            as? android.view.inputmethod.InputMethodManager ?: return emptySet()
        return runCatching {
            imm.enabledInputMethodList.map { it.packageName }.toSet()
        }.getOrDefault(emptySet())
    }
}
