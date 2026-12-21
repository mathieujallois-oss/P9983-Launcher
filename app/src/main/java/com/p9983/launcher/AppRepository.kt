package com.p9983.launcher

import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherApps
import android.os.Process
import android.os.UserManager

object AppRepository {

    fun loadAllApps(context: Context): List<AppItem> {
        val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
        val userManager = context.getSystemService(Context.USER_SERVICE) as UserManager
        val pm = context.packageManager
        val myUser = Process.myUserHandle()
        val result = mutableListOf<AppItem>()

        for (profile in userManager.userProfiles) {
            val isWork = profile != myUser
            val serial = userManager.getSerialNumberForUser(profile)
            val activities = try {
                launcherApps.getActivityList(null, profile)
            } catch (_: Exception) {
                emptyList()
            }
            for (info in activities) {
                if (info.applicationInfo.packageName == context.packageName) continue
                val badgedIcon = try {
                    info.getBadgedIcon(0)
                } catch (_: Exception) {
                    pm.getUserBadgedIcon(info.getIcon(0), profile)
                }
                result.add(
                    AppItem(
                        label = info.label?.toString() ?: info.applicationInfo.packageName,
                        packageName = info.applicationInfo.packageName,
                        componentName = info.componentName,
                        userHandle = profile,
                        userSerial = serial,
                        isWorkProfile = isWork,
                        icon = badgedIcon
                    )
                )
            }
        }
        return result.sortedBy { it.label.lowercase() }
    }

    fun launchApp(context: Context, app: AppItem): Boolean {
        return try {
            val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
            launcherApps.startMainActivity(app.componentName, app.userHandle, null, null)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun launchByUniqueKey(context: Context, key: String): Boolean {
        val parts = key.split("|")
        if (parts.size != 3) return false
        val pkg = parts[0]
        val cls = parts[1]
        val serial = parts[2].toLongOrNull() ?: return false
        return try {
            val userManager = context.getSystemService(Context.USER_SERVICE) as UserManager
            val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
            val userHandle = userManager.getUserForSerialNumber(serial) ?: return false
            launcherApps.startMainActivity(ComponentName(pkg, cls), userHandle, null, null)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun getRecentApps(context: Context, allApps: List<AppItem>, limit: Int = 8): List<AppItem> {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return allApps.take(limit)
        val end = System.currentTimeMillis()
        val start = end - 1000L * 60L * 60L * 24L
        val stats = try {
            usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end)
        } catch (_: Exception) {
            emptyList()
        }
        if (stats.isNullOrEmpty()) {
            return allApps.take(limit)
        }
        val byPkg = allApps.groupBy { it.packageName }
        val sortedPkgs = stats
            .filter { it.lastTimeUsed > 0 && it.packageName != context.packageName }
            .sortedByDescending { it.lastTimeUsed }
            .map { it.packageName }
            .distinct()

        val recent = mutableListOf<AppItem>()
        for (pkg in sortedPkgs) {
            val matches = byPkg[pkg] ?: continue
            for (item in matches) {
                recent.add(item)
                if (recent.size >= limit) return recent
            }
        }
        if (recent.isEmpty()) return allApps.take(limit)
        return recent
    }
}
