package dev.mrf.habittrove.data.local

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import dev.mrf.habittrove.service.AppBlockingPolicy

data class InstalledApp(
    val packageName: String,
    val label: String,
)

object InstalledAppsLoader {
    fun load(context: Context): List<InstalledApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val launcherPackages = runCatching {
            pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
                .map { it.activityInfo.applicationInfo }
        }.getOrDefault(emptyList())

        return launcherPackages
            .asSequence()
            .filter { it.packageName != context.packageName }
            .filterNot { AppBlockingPolicy.isCriticalPackage(it.packageName) }
            .distinctBy { it.packageName }
            .map { info ->
                InstalledApp(
                    packageName = info.packageName,
                    label = runCatching { pm.getApplicationLabel(info).toString() }
                        .getOrDefault(info.packageName),
                )
            }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
            .toList()
    }
}
